# FastLens 🔍

![Version](https://img.shields.io/badge/version-1.1-blue)
![Platform](https://img.shields.io/badge/platform-Android-green)
![Min SDK](https://img.shields.io/badge/min%20SDK-24-orange)
![Internet](https://img.shields.io/badge/internet-required-important)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

> A camera app for rapid visual search. Point the phone at anything, press a volume button, and Google Lens results appear over the live camera — no API key, no shutter wait, no switching apps.

Normal visual search is slow: open a browser, upload a photo, wait, come back. FastLens was built for the opposite problem: **see something, search it in one press, and keep the camera running the whole time.**

## ✨ Features

### ⚡ One press, instant capture
- **Volume up or volume down** (or the on-screen search button) captures the current camera frame and searches it
- There is **no shutter** — the app always keeps the latest camera frame ready in memory, so capture is instant
- The volume press is consumed by the app, so the system volume UI never pops up over your search
- Every press is a fresh search: an in-flight upload is **cancelled, never queued**, so the newest press always wins

### 🔍 Real visual search, no API key
- The captured frame is uploaded to **Google Lens** (`lens.google.com/upload`), with Google's `searchbyimage` endpoint as an automatic fallback
- Results load in a panel over the camera — you see exactly what Lens sees
- **No API key, no account, no sign-in** — it works out of the box
- The exact photo being uploaded is shown as a thumbnail with an **"Uploading image…"** status the moment you press

### 📷 The camera never stops
- The live preview keeps running underneath the results panel — a search never pauses or restarts the camera
- Dismiss results with the drag handle, the ✕ button, or Back, and you're already looking at the live view again
- The screen is kept awake while the app is open, so the viewfinder is always ready

### ⚠️ Failures are shown, never hidden
- If an upload fails, the panel says **why** (e.g. `Lens didn't respond (HTTP 403, no results link…)`) instead of spinning forever
- **Retry** re-uploads the *same* captured photo — no need to aim and capture again
- No internet? The app says so plainly, with the captured thumbnail still visible
- Pressed before the camera warmed up? You get "Camera warming up — press again in a second", never a dead button

### 🪶 Tiny and focused
- **3.5 MB APK**, one screen, one job: capture → upload → results
- No object detection, no on-device labels, no OCR — the search itself is done by Lens, so the app stays small and fast

### 🔒 Privacy
- Camera frames live **in memory only** — nothing is saved to storage, ever
- The only thing that leaves the device is the single captured frame you choose to search, sent to Google Lens over HTTPS
- No accounts, no analytics, no ads

## 📸 Screenshots

> Walkthrough frames recreated in the app's v1.1 style (not photographs of a real phone screen). Real device captures will replace them when available.

| | |
|---|---|
| <img src="assets/screenshots/01-title.png" width="270"><br>Title | <img src="assets/screenshots/02-live-camera.png" width="270"><br>Live camera |
| <img src="assets/screenshots/03-volume-press.png" width="270"><br>Volume press capture | <img src="assets/screenshots/04-uploading.png" width="270"><br>Uploading image… |
| <img src="assets/screenshots/05-lens-results.png" width="270"><br>Lens results over the camera | <img src="assets/screenshots/06-failure-retry.png" width="270"><br>Failure reason + Retry |
| <img src="assets/screenshots/07-camera-never-stopped.png" width="270"><br>The camera never stopped | <img src="assets/screenshots/08-end.png" width="270"><br>End card |

## 🎬 Demo video

https://github.com/user-attachments/assets/045acd9a-21c2-4810-99d6-8483804e4d26

Live camera, volume-press capture, upload, Lens results over the still-running camera, and the failure + Retry path. The video is a recreated walkthrough, not a phone screen recording. Also attached to the [v1.1 release](../../releases/tag/v1.1) if you want to download it.

## 📥 Installation

1. Go to [**Releases**](../../releases) and download the latest APK (`FastLens.apk`)
2. Open it on your phone and allow "Install unknown apps" if asked
3. Grant the camera permission when prompted — the camera is the whole app

**Requirements:** Android 7.0+ (API 24+), a camera, and an internet connection for searches.

> ⚠️ Installing an **older** APK over a newer installed version fails — Android blocks downgrades and the installer reports "package invalid". Always use the latest release.

## 🚀 Usage

1. Open the app and point the camera at whatever you want to identify
2. Press **volume up** or **volume down** (or tap the search button)
3. The captured photo appears with **"Uploading image…"** — Lens results load in the panel below
4. Swipe the panel down, tap **✕**, or press Back to dismiss it — the camera kept running underneath
5. If an upload fails, read the reason and tap **Retry upload** to resend the same photo

## 🔐 Permissions — why each one

| Permission | Why |
|---|---|
| `CAMERA` | The live preview and the frames that get searched |
| `INTERNET` | Upload the captured frame to Google Lens and load the results |

That's all — two permissions, nothing else.

## 🛠️ Building from source

A Kotlin + Gradle project (Android Gradle Plugin 8.2.2, Kotlin 1.9.22, CameraX 1.3.4, OkHttp 4.12.0).

**Requirements:** JDK 17, Android SDK 34.

```sh
git clone <this-repo>
cd FastLens
gradle assembleDebug
```

The Gradle wrapper jar is not included in this repo, so use a locally installed Gradle or open the project in Android Studio.

**Signing a release build:** the release signing config reads its values from Gradle properties — `FASTLENS_STORE_FILE`, `FASTLENS_STORE_PASSWORD`, `FASTLENS_KEY_ALIAS`, `FASTLENS_KEY_PASSWORD` — normally supplied via a `gradle.properties` file that is **not in this repo** (it holds passwords and is gitignored). To build a signed release, create your own keystore:

```sh
keytool -genkeypair -v -keystore fast-lens.keystore -alias myalias -keyalg RSA -keysize 2048 -validity 10000
```

Then create `gradle.properties` in the project root (**never committed**):

```
FASTLENS_STORE_FILE=fast-lens.keystore
FASTLENS_STORE_PASSWORD=<your store password>
FASTLENS_KEY_ALIAS=myalias
FASTLENS_KEY_PASSWORD=<your key password>
```

`gradle assembleRelease` then produces a signed APK you can install. Note: an APK signed with your key will not install over a release signed with a different key — uninstall the other one first. Debug builds need none of this.

## 📜 Version history

| Version | Highlights |
|---|---|
| **1.1** | Pure upload-and-search: volume-press capture, Google Lens upload with searchbyimage fallback, results over the live camera, visible failure reasons + Retry, 3.5 MB |
| **1.0** | First build used ML Kit on-device object labels (85 MB) — superseded; on-device labels were not what this app is for |

Full details in [CHANGELOG.md](CHANGELOG.md). The latest release carries the APK — **download the latest release**.

## ❓ FAQ

**Do I need an API key or a Google account?**
No. FastLens uploads through the same public Lens endpoints a browser uses — no key, no sign-in.

**Why doesn't the volume button change the volume in the app?**
Because both volume keys are the search trigger. The app consumes the press so the volume UI never covers your results. Volume works normally in every other app.

**Does it save my photos?**
No. Frames are kept in memory only and never written to storage. Only the one frame you press to search is uploaded, and it's gone from the app when you close it.

**Does it work offline?**
The camera works, but searching needs internet — Lens does the searching on Google's side. Offline, the app tells you plainly instead of failing silently.

**Known issue:** on the test phone, tapping the **on-screen search button** was reported to send the app to the home screen (2026-10-30, cause unconfirmed). The **volume-press path is the primary one** and is unaffected. If you hit this, use the volume buttons.

**Why did v1.0 disappear?**
v1.0 tried ML Kit on-device object labels. It made the APK 85 MB and answered a different question ("what is this called?") instead of doing a real visual search. v1.1 dropped it entirely: 3.5 MB, capture → Lens → results.

## 🤝 Contributing

Issues and pull requests are welcome. Two ground rules: keep the app **tiny and single-purpose** (no ML models, no API keys) and keep failures **visible** (nothing silently swallowed).

## 📄 License

MIT — see [LICENSE](LICENSE). Copyright © 2026 Saladi Vishnu Vardhan (Crazyboss).
