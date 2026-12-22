# Who Checked My Phone (WCMP) 🛡️

[![Android](https://img.shields.io/badge/Platform-Android%2010%2B-green.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-blue.svg)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-blueviolet.svg)](https://developer.android.com/jetpack/compose)
[![Encryption](https://img.shields.io/badge/Encryption-AES--256--GCM-red.svg)](https://developer.android.com/reference/javax/crypto/Cipher)
[![License](https://img.shields.io/badge/License-Proprietary-lightgrey.svg)]()

**Who Checked My Phone (WCMP)** locks the apps you choose behind your phone's fingerprint, face or PIN, and shows you who tried to open them. Everything stays on the phone.

---

## Features

* **App Lock:** choose any app, and it asks before it opens. It locks again as soon as you leave it, or after 1 or 5 minutes if you prefer. The screen turning off always locks.
* **Watch my phone:** turn it on when you leave the phone somewhere. You get a report of each unlock, which apps were opened and for how long. Off unless you start it, from Home or a quick settings button.
* **Failed unlock photos:** a front camera photo when someone fails to unlock an app or goes back without unlocking. Optional. The lock screen says so while the photo is taken, and each try without a photo says why.
* **Activity:** every failed try with its photo, app and time, a photo gallery and all reports. Old activity can delete itself after 30 or 90 days.
* **Gaps in protection:** if someone switches WCMP off, Activity shows from when until when, and why.
* **Notifications:** for new tries and for protection that stopped. Both off until you switch them on.
* **WCMP is locked too:** nobody can open it to turn protection off or delete photos of themselves.
* **Encrypted photos:** AES-256-GCM with a key held by Android Keystore. Photos are decrypted in memory only.
* **Offline:** no internet permission, account, ads or analytics.

## How it is built

* Kotlin, Jetpack Compose (Material 3), Coroutines and StateFlow
* Room and DataStore for storage, CameraX for photos, WorkManager to refresh the app list
* An accessibility service that reads the name of the app on screen, and nothing else. `domain/watch` writes it down only while Watch my phone is on
* Look: `ui/theme` (black and neon green, Archivo and Inter). Shield, wordmark and circuits: `ui/art`. Shared parts: `ui/components`

### Looking at the screens without a phone

`./gradlew testDebugUnitTest` draws every screen to `app/build/screens`, in light, dark, large text, tablet and sideways.

---

## 🚀 Building & Running

### Prerequisites
* Android Studio Hedgehog or newer
* Android SDK 34 / 35
* JDK 17 or Android Studio Embedded JBR

### Build from Terminal
```bash
# Clone the repository
git clone https://github.com/muhammadnuman340/wcmp.git
cd wcmp

# Build debug APK
./gradlew assembleDebug

# Install directly to a connected device
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
```

---

## 📄 Documentation

Comprehensive architecture plans, security audits, and phase implementation notes are located in the [`docs/`](docs/) directory:
* [Phase Architecture & Design Notes](docs/)
* Security Hardening & Android Keystore integration guidelines

---

## Permissions

* **Accessibility:** to know when a locked app opens
* **Camera:** for a photo when unlocking fails or is cancelled. Optional
* **Notifications:** only asked for when you switch one on
* **Hide overlay windows:** keeps other apps from drawing over WCMP's buttons
