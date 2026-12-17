<p align="center"><img src="docs/icon.svg" width="96" alt="icon"></p>

# Nothing Key & Shutter

**日本語** | [English](README.en.md)

![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)
![Version](https://img.shields.io/badge/version-1.2-brightgreen)
![Made with](https://img.shields.io/badge/Jetpack%20Compose-Kotlin-7F52FF?logo=kotlin&logoColor=white)

**Nothing Phone の Essential Key・Glyph Matrix ボタン・音量キーに好きな操作を割り当てて、日本版で強制されるシャッター音も消す Android アプリです。**

> 非公式のアプリです。Nothing Technology Limited とは関係ありません。

---

## できること

### ボタンの割り当て変更
- Essential Key・Glyph Matrix ボタン（背面）・音量キーなどの物理ボタンを、押して登録できます。
- **シングルタップ・ダブルタップ・長押し** にそれぞれ別の操作を割り当てられます。
- 割り当てられる操作:
  - **アプリの起動**（インストール済みのどのアプリでも）
  - **写真を撮る**（カメラを起動して約2秒後にシャッター。開いていればすぐ撮影）
  - **動画を撮影**（開始 / 停止）
  - スクリーンショット、ライトのオン／オフ、画面をロック、マナーモード切替
  - 音楽の再生／一時停止、次の曲、前の曲
  - ホーム、戻る、最近使ったアプリ、通知パネル、クイック設定

### Essential Key の元の機能を完全に無効化
Essential Key に操作を割り当てている間は、本来の機能（スクリーンショットの保存、Essential Space、Essential レコーダー、音声操作）が動かないようにします。

- 割り当てを削除する / オフにする / 操作をすべて「未設定」にすると、**自動で元の状態に戻ります**。
- 変更前の設定値はアプリ内に保存しているので、復元時にその値へ戻します。
- 操作が1つも設定されていないボタンは、元の動作のまま素通しにします。

### Glyph Matrix ボタンの元の機能も無効化
Glyph Matrix ボタン（スキャンコード `251`）に操作を割り当てている間は、Glyph トイ（マトリクスの表示切替）とボタンを押したときの振動を止めます。Essential Key と同じく、割り当てを削除する / オフにすると元に戻します。

### シャッター音の強制ミュート
日本向けの端末では、ミュートやマナーモードでもシャッター音が鳴ります。このアプリは、その **強制シャッター音（`AUDIO_STREAM_ENFORCED_AUDIBLE`）だけ** を消します。

- 着信音・メディア・アラームなど、ほかの音量は変えません。
- 録画の開始音・停止音も一緒に消えます。
- マナーモードの切り替えやイヤホンの抜き差しで解除されるので、そのたびに自動でかけ直します。

---

## 必要なもの

- **Nothing Phone (3)** で動作確認しています。ほかの機種は未確認です（Essential Key は `250`、Glyph Matrix ボタンは `251` のスキャンコードを使っています）。
- Android 10 以上
- **ユーザー補助サービス**（ボタン入力の検出に使います）
- **[Shizuku](https://shizuku.rikka.app/)**（Essential Key の元の機能の無効化、シャッター消音、撮影・マナーモード切替に使います）

アプリの起動、スクリーンショット、ライト、音楽操作、ホーム／戻るなどは Shizuku なしでも動きます。

---

## 使い方

1. [Shizuku](https://shizuku.rikka.app/) をインストールして起動します（ワイヤレスデバッグで起動できます）。
2. このアプリを開き、**ユーザー補助** を有効にします。
3. **Shizuku** の項目で「許可する」を押します。
4. 右下の **＋** を押して、割り当てたいボタンを1回押して登録します。
5. シングルタップ / ダブルタップ / 長押しの行をタップして、操作を選びます。
6. シャッター音を消したいときは、「シャッター音 強制ミュート」をオンにします。

### ⚠️ 注意
- **スマホを再起動したら、Shizuku を起動し直してください。** 起動するまで、シャッター消音は効きません（Essential Key の無効化は再起動後も残ります）。
- **アプリを削除する前に、Essential Key / Glyph Matrix の割り当てとシャッター消音をオフにしてください。** 先に削除すると、元の機能が無効のまま残ります。
- Essential Key の割り当て中は、Essential Space アプリ自体も使えなくなります。
- 画面オフ中・ロック画面中のキー入力や撮影には対応していません。
- イヤホンや Bluetooth 接続中のシャッター消音は未確認です。
- Glyph Matrix ボタンの元の機能の無効化は、システムの設定値（`led_effect_glyph_toys_enable`）を切り替える方式です。Nothing Phone (3) で動作確認しています。
- 使用は自己責任でお願いします。

---

## 仕組み

| 機能 | 方法 |
|---|---|
| ボタン検出・割り当て | ユーザー補助サービスの `onKeyEvent`（`FLAG_REQUEST_FILTER_KEY_EVENTS`）。Essential Key はキーコードを持たないため、スキャンコードで判別します |
| Essential Key の元の機能の無効化 | Shizuku 経由で `pm disable-user`（`com.nothing.ntessentialspace` / `com.nothing.ntessentialrecorder`）と、音声操作の設定値（`nt_essential_voice_action_*`）を 0 に。解除時に `pm enable` と設定値の復元 |
| Glyph Matrix の元の機能の無効化 | Shizuku 経由で `settings put system led_effect_glyph_toys_enable 0`。解除時は保存しておいた値に戻します（未設定だった場合は削除） |
| シャッター消音 | Shizuku 経由で `cmd audio adj-group-volume <強制音の音量グループ> UNMUTE → MUTE`。通常の `setStreamVolume` はカメラ音の強制設定（`config_camera_sound_forced`）に上書きされるため効きません |
| 撮影 | `am start`（`STILL_IMAGE_CAMERA` / `VIDEO_CAMERA`、タスクをクリアして開き直す）と `input keyevent KEYCODE_CAMERA` |

---

## ビルド

```bash
./gradlew :app:assembleDebug
```

JDK 17 と Android SDK（compileSdk 35）が必要です。`local.properties` に `sdk.dir=...` を書いてください。
APK は `app/build/outputs/apk/debug/` に出力されます。

パッケージ名は `com.connectan.nothingkeymapper` です。
