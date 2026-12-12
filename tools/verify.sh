#!/usr/bin/env bash
# Fudan verification: pure-logic tests on the JVM, full compile against
# android.jar, and a packaged debug APK whose permission list is checked
# against the product's promise (no INTERNET permission, ever).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME=/home/hatch/tools/jdk21
export PATH="$JAVA_HOME/bin:$PATH"
KOTLINC=/home/hatch/tools/kotlinc/bin/kotlinc
ANDROID_JAR=/home/hatch/tools/android-sdk/platforms/android-35/android.jar
BT=/home/hatch/tools/android-sdk/build-tools/34.0.0
DEPS="$ROOT/tools/deps"
HC_JAR="$DEPS/hc/classes.jar"
ACTIVITY_JAR="$DEPS/activity/classes.jar"
COROUTINES="$DEPS/coroutines-core.jar:$DEPS/coroutines-android.jar"
V="$ROOT/build/verify"
rm -rf "$V"
mkdir -p "$V/android-classes" "$V/r-classes" "$V/compiled-res" "$V/r-java" "$V/dex"

for f in "$HC_JAR" "$ACTIVITY_JAR" "$DEPS/coroutines-core.jar" "$DEPS/coroutines-android.jar" "$DEPS/r8.jar"; do
  if [ ! -f "$f" ]; then echo "missing dependency: $f (run tools/fetch-deps.sh)"; exit 1; fi
done

# --- 0. The promise, at source level -------------------------------------
if grep -Eq '<uses-permission[^>]*android\.permission\.INTERNET' "$ROOT/app/src/main/AndroidManifest.xml"; then
  echo "FAIL: INTERNET permission present in manifest"; exit 1
fi
echo "SOURCE MANIFEST: NO INTERNET PERMISSION"

# --- 1. Resources ---------------------------------------------------------
python3 - "$ROOT" <<'PYGEN'
import pathlib, re, sys
root = pathlib.Path(sys.argv[1])
manifest = (root / "app/src/main/AndroidManifest.xml").read_text()
manifest = manifest.replace(
    "<manifest ",
    '<manifest package="dev.fudan" android:versionCode="1" android:versionName="0.1.0" ',
    1,
)
manifest = re.sub(
    r"(<manifest\b[^>]*>)",
    r'\1\n    <uses-sdk android:minSdkVersion="28" android:targetSdkVersion="35" />',
    manifest,
    count=1,
)
out = root / "build/verify/AndroidManifest.xml"
out.write_text(manifest)
PYGEN
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$V/compiled-res"
"$BT/aapt2" link \
  -o "$V/resources.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$V/AndroidManifest.xml" \
  --java "$V/r-java" \
  "$V"/compiled-res/*.flat
while IFS= read -r file; do R_FILES+=("$file"); done < <(find "$V/r-java" -name '*.java' | sort)
javac --release 8 -Xlint:-options -cp "$ANDROID_JAR" -d "$V/r-classes" "${R_FILES[@]}"
(cd "$V/r-classes" && jar cf "$V/r.jar" .)

# String resources must have identical keys in English and Japanese.
python3 - "$ROOT" <<'PYCHECK'
import pathlib, sys
import xml.etree.ElementTree as ET
root = pathlib.Path(sys.argv[1])
base = ET.parse(root / "app/src/main/res/values/strings.xml").getroot()
ja = ET.parse(root / "app/src/main/res/values-ja/strings.xml").getroot()
bk = {x.attrib["name"] for x in base if x.tag == "string"}
jk = {x.attrib["name"] for x in ja if x.tag == "string"}
if bk != jk:
    raise SystemExit(f"string resource mismatch: missing={sorted(bk - jk)} extra={sorted(jk - bk)}")
print("RESOURCE XML AND TRANSLATION KEYS VALID")
PYCHECK

# --- 2. Pure core tests on the JVM ----------------------------------------
CORE_FILES=("$ROOT"/app/src/main/java/dev/fudan/core/*.kt)
"$KOTLINC" "${CORE_FILES[@]}" "$ROOT/app/src/test/kotlin/dev/fudan/CoreTests.kt" \
  -Xmetadata-version=1.9 -include-runtime -d "$V/fudan-tests.jar"
java -jar "$V/fudan-tests.jar"

# --- 3. Full app compile ----------------------------------------------------
while IFS= read -r file; do MAIN_FILES+=("$file"); done < <(find "$ROOT/app/src/main/java" -name '*.kt' | sort)
"$KOTLINC" "${MAIN_FILES[@]}" -Xmetadata-version=1.9 \
  -classpath "$ANDROID_JAR:$V/r.jar:$HC_JAR:$ACTIVITY_JAR:$COROUTINES" \
  -include-runtime -d "$V/app.jar"
echo "ANDROID SOURCES COMPILE AGAINST android.jar + HEALTH CONNECT"

# --- 4. Package the APK and check its permissions ---------------------------
java -cp "$DEPS/r8.jar" com.android.tools.r8.D8 --min-api 28 --output "$V/dex" \
  "$V/app.jar" "$HC_JAR" "$ACTIVITY_JAR" \
  "$DEPS/coroutines-core.jar" "$DEPS/coroutines-android.jar" "$V/r.jar"
cp "$V/resources.apk" "$V/fudan-unsigned.apk"
(cd "$V/dex" && zip -q "$V/fudan-unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$V/fudan-unsigned.apk" "$V/fudan-aligned.apk"
KEYSTORE="$ROOT/build/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$ROOT/build/fudan.apk" "$V/fudan-aligned.apk"
"$BT/apksigner" verify "$ROOT/build/fudan.apk"
PERMS="$("$BT/aapt2" dump permissions "$ROOT/build/fudan.apk")"
echo "$PERMS"
if echo "$PERMS" | grep -q "android.permission.INTERNET"; then
  echo "FAIL: packaged APK declares INTERNET permission"; exit 1
fi
echo "APK PERMISSIONS: NO INTERNET PERMISSION"
ls -la "$ROOT/build/fudan.apk"
echo "VERIFY OK"
