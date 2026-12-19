<div align="center">

<img src="docs/logo.png" width="112" alt="QR Reader icon">

# QR Reader

**A simple, free and private QR code reader for Android.**<br>
No ads. No tracking. Not even Internet permission.

[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](#tech-stack)
[![No Internet permission](https://img.shields.io/badge/Internet%20permission-none-0F7B5F)](#privacy)
[![No ads](https://img.shields.io/badge/ads-none-0F7B5F)](#what-it-does-not-do)
[![Languages](https://img.shields.io/badge/languages-7-0F7B5F)](#languages)
[![License: MIT](https://img.shields.io/badge/license-MIT-0F7B5F)](LICENSE)

**English** · [Español](README.es.md)

</div>

---

<table>
  <tr>
    <td align="center"><img src="docs/screenshot-scanner.png" width="200" alt="Live camera with the scanning frame"><br><sub><b>Scan</b></sub></td>
    <td align="center"><img src="docs/screenshot-result.png" width="200" alt="Result card after reading a code"><br><sub><b>Result</b></sub></td>
    <td align="center"><img src="docs/screenshot-history.png" width="200" alt="History grouped by day"><br><sub><b>History</b></sub></td>
    <td align="center"><img src="docs/screenshot-settings.png" width="200" alt="Settings screen"><br><sub><b>Settings</b></sub></td>
  </tr>
</table>

## Why QR Reader

Most QR apps ask for network access, show ads or collect usage data — just to
read a few characters from a picture. QR Reader does the job and nothing else:

- 🔒 **Private by design** — the app has no Internet permission, so nothing can leave your phone.
- 🪶 **Light** — a few megabytes, runs on Android 7.0 (2016) and modest or older phones.
- 🛡️ **Safe links** — every link is checked before you open it.
- 🌍 **Open source** — MIT licensed, the whole code is here.

## What it does

- Opens the camera and reads QR codes, processed entirely on the device
- Shows the result in large, easy-to-read text
- **Copy**, **open link** (with a safety warning) and **share**
- Understands Wi-Fi networks, contacts, phone numbers, emails, text messages
  and locations, and offers the right action: save the network, add the
  contact, call, write or open the map — always in the system app, where you
  confirm. Links without `https://` (such as `www.example.com`) work too
- Pinch to zoom, tap to focus and a flashlight button for dark places
- Vibrates and beeps on detection (both can be turned off in Settings)
- Keeps a local **history** of the last 50 scans, grouped by day
- Settings: vibration, sound, privacy policy and "about"

### Link safety

A QR code can hide a link crafted so that the domain you see is not the one
your browser opens. QR Reader always shows the real domain in plain ASCII
(punycode), so it can't be faked with look-alike letters from other alphabets,
and it only offers **Open** for unambiguous links — no backslashes, invisible
or right-to-left characters, `user@` tricks or malformed addresses.

## What it does NOT do

- ❌ No ads, in-app purchases or "rate this app" prompts
- ❌ No Internet permission
- ❌ No data collection, analytics or telemetry
- ❌ No cloud backup of your history (it may contain sensitive data)

## Privacy

Without Internet permission and without data collection, everything happens
on your phone. The camera is used only to read codes, and the history stays in
the app's local storage.

Read the full [privacy policy](https://ziracode.github.io/qrreader/privacy.html).

## Requirements

Android **7.0 (API 24)** or later, with a camera.

## Languages

The app follows your phone's language automatically:

**English** (default) · **Español** · **Deutsch** · **Français** · **Italiano** · **日本語** · **中文**

On Android 13 or later you can pick a different language just for this app in
the system settings.

## Download

Coming soon to Google Play. In the meantime you can build it from source.

## Build

You need **JDK 17** and the **Android SDK (platform 36)** — Android Studio
includes both.

```bash
git clone https://github.com/ziracode/qrreader.git
cd qrreader

./gradlew assembleDebug        # macOS / Linux
gradlew.bat assembleDebug      # Windows
```

The debug APK ends up in `app/build/outputs/apk/debug/app-debug.apk`.
Install it on a connected phone with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Run the unit tests (link safety, decoding and content types) with `./gradlew test`.

<details>
<summary>Signed release build</summary>

`./gradlew bundleRelease` builds the Play bundle with R8 and resource
shrinking. The signing data is read from environment variables
(`LECTOR_STORE_FILE`, `LECTOR_STORE_PASSWORD`, `LECTOR_KEY_ALIAS`,
`LECTOR_KEY_PASSWORD`) or, if missing, from a `keystore.properties` file in the
project root (ignored by git). Without them the release is built unsigned.

</details>

## Tech stack

| | |
|---|---|
| Language | Kotlin 2.2 |
| UI | Android Views + ViewBinding, Material 3 (DayNight) |
| Camera | [CameraX](https://developer.android.com/media/camera/camerax) 1.6 (Apache-2.0) |
| Decoding | [ZXing core](https://github.com/zxing/zxing) 3.5 (Apache-2.0) |
| Target | minSdk 24 · targetSdk 36 · Java 17 |

No Jetpack Compose and no extra libraries: the classic View toolkit keeps the
app small and fast on older devices.

## Development

QR Reader was built by a small human–AI team:

| Role | Who |
|---|---|
| Project lead | [ZiraCode](https://ziracode.github.io) |
| Senior developer | **GLM-5.3** via OpenCode |
| Junior developer | **Claude Opus**, design and review |

ZiraCode and GLM-5.3 planned the project together, and **100% of the code was
written by GLM-5.3**. Claude Opus took part as a junior developer, contributing
design work and reviewing the code along the way.

## License

Released under the [MIT License](LICENSE).
The main dependencies, CameraX and ZXing, are licensed under Apache-2.0.

---

<div align="center">
<sub>Made by <a href="https://ziracode.github.io">ZiraCode</a></sub>
</div>
