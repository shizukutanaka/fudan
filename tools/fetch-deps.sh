#!/usr/bin/env bash
# Downloads the three binary dependencies the build needs (Health Connect
# client, androidx.activity contracts, kotlinx-coroutines) into tools/deps/.
# They are build inputs only and are not committed to the repository.
set -euo pipefail
cd "$(dirname "$0")/deps"
curl -sL -o connect-client.aar "https://dl.google.com/dl/android/maven2/androidx/health/connect/connect-client/1.1.0/connect-client-1.1.0.aar"
curl -sL -o activity.aar "https://dl.google.com/dl/android/maven2/androidx/activity/activity/1.9.3/activity-1.9.3.aar"
curl -sL -o coroutines-android.jar "https://repo1.maven.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-android/1.8.1/kotlinx-coroutines-android-1.8.1.jar"
curl -sL -o coroutines-core.jar "https://repo1.maven.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.8.1/kotlinx-coroutines-core-jvm-1.8.1.jar"
# Standalone R8 for dexing: build-tools 34's d8 cannot read the Health
# Connect client jar (NullPointerException on androidx.health.platform
# classes); R8 8.7.18 handles it.
curl -sL -o r8.jar "https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.7.18/r8-8.7.18.jar"
mkdir -p hc activity
(cd hc && unzip -o -q ../connect-client.aar classes.jar)
(cd activity && unzip -o -q ../activity.aar classes.jar)
echo "deps ready"
