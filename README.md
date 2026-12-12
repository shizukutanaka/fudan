# ふだん (Fudan)

あなたの「ふだん」を覚えて、そこからの違いを教えてくれる健康管理アプリ。
健康データは、スマホの外に一歩も出ません。

A private health companion that learns your usual — your baseline — and
quietly points out how today differs. Your health data never leaves your
phone.

## 漏らさない仕組み (Why it cannot leak)

- **サーバーがありません。** アカウント登録もありません。作成者がデータを受け取る仕組み自体が存在しません。
- **通信権限を持ちません。** AndroidManifest に `INTERNET` 権限がありません。アプリは技術的に送信できません。権限一覧で誰でも確認できます。
- **入口は端末内だけ。** 健康データは Health Connect から読み取るだけです（歩数・睡眠・安静時心拍・運動時間、種別ごとに最小の権限）。
- **AIは端末内だけ。** 「あなたの普段」との違いの検出も、理由つきの助言も、すべてスマホの中で完結します。外部のAIサービスは使いません。
- **広告・解析SDKなし。** 書き出しは、あなたが明示的に操作したときだけ、あなたが選んだ先へ出ます。

No server. No account. No `INTERNET` permission in the manifest — the app
cannot send anything anywhere, and anyone can verify that from the
permission list. Data comes in only through Health Connect (read-only,
per-type permissions), and all analysis runs on the device.

## すること (What it does)

- 歩数・睡眠・安静時心拍・運動時間について、あなた自身の普段（ベースライン）を端末内で積み上げます。
- 睡眠負債の蓄積、安静時心拍の数日にわたる上昇、活動量の落ち込みなどを検出し、**根拠の数値つき**で助言します。
- 週に1度の振り返りで、変化の要約と小さな目標を1つ出します。

## しないこと (What it does not do)

- 診断・治療の助言はしません。数値は日々の振り返りのための参考情報です。
- 活動量計との直接ペアリング、クラウド同期、SNS共有、ランキング、広告は持ちません。

## 開発 (Development)

- Android (Kotlin), minSdk 28 / targetSdk 35. No Gradle required for
  verification: `tools/fetch-deps.sh` downloads the Health Connect client
  library and coroutines jars, and `tools/verify.sh` runs the pure-Kotlin
  logic tests on the JVM, compiles the whole app against android.jar, and
  packages a debug-signed APK.

## ライセンス (License)

MIT. Author: Shizuku Tanaka.
