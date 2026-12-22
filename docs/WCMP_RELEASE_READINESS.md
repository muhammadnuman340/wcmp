# WCMP (Who Checked My Phone) - Release Readiness

## 1. Application Identity
- **Application ID**: `com.numan.wcmp`
- **Version**: `1.0.0-rc1` (Version Code: 1)
- **Min SDK**: 29
- **Target SDK**: 36

## 2. Build Environment
- **Compile SDK**: 36
- **Kotlin**: 2.1.0
- **AGP**: 8.13.2
- **Java**: 11
- **Shrinker**: R8 (Enabled for release)

## 3. Architecture Summary
- Clean Architecture (Core, Data, Domain, Feature layers).
- Jetpack Compose M3 UI.
- Local Storage: Room Database v5 & DataStore Preferences.
- Coroutines / StateFlow for reactive UI and background IO processing.

## 4. Security Summary
- **Storage**: All evidence is AES-GCM encrypted and stored in `filesDir/evidence`.
- **Key Management**: Keys are generated and stored inside the Android KeyStore.
- **Biometrics**: Locked apps and WCMP itself ask for BiometricPrompt or the device credential.
- **Tamper Detection**: A photo that was changed, is missing or lost its key is shown as unreadable, never as a partial picture.

## 5. Privacy Summary
- **Network**: Completely offline. No HTTP networking dependencies exist.
- **Analytics**: Zero telemetry, tracking, or crash reporting SDKs.
- **Screenshots**: Blocked via `FLAG_SECURE` on sensitive activities and every screen of WCMP itself.
- **Backups**: Explicitly disabled (`android:allowBackup="false"`).
- **Logging**: Production source has been scrubbed of all `Log.d` and stack trace leakage.

## 6. Automated Test Results
- **JVM Unit Tests**: 90 passed. They cover encryption, the lock and the ways around it, the app list, the activity log, the real screens, and a picture of every screen.

## 7. Build Results
- **Debug**: `assembleDebug` builds successfully.
- **Release**: `assembleRelease` builds successfully (minified).

## 8. Release Artifact Information
- The release signing configuration is bound to environment variables. Without them, `./gradlew assembleRelease` safely produces an unsigned `app-release-unsigned.apk`.

## 9. Hardware Verification Status
- **Physical Device**: NOT VERIFIED
- **Emulator**: NOT VERIFIED

## 10. Known Limitations
- **Room Migrations**: Due to missing historical `.json` schema exports for versions 1, 2, 3, and 4, automated SQLite SQLite migration assertions using `MigrationTestHelper` cannot be fully executed.
- **Hardware Abstractions**: CameraX, MediaRecorder, FusedLocationProvider, and AccessibilityService transition reliability require physical device testing.

## 11. Manual QA Checklist
Automated tests cover the lock logic and draw every screen, but not real fingerprint, camera or accessibility hardware. Do these on a real phone before release.

### First run
- [ ] WCMP asks for your fingerprint or PIN before showing anything.
- [ ] Allow access shows the explanation first, and No thanks does not open settings.
- [ ] After turning access on, Home changes to the next step by itself.

### App Lock
- [ ] A locked app shows the lock screen before its content can be read.
- [ ] The right fingerprint opens it, and it does not ask again while it stays open.
- [ ] Back, Home and the back gesture never reveal the app.
- [ ] Open a locked app, go to recent apps, switch back: still locked.
- [ ] Unlock an app, turn the screen off and on: locked again.
- [ ] With Settings locked, opening Android settings asks first.
- [ ] Restart the phone and open a locked app straight away: it asks.

### Photos
- [ ] Take a test photo in Settings. It appears in Activity, the right way up.
- [ ] Fail an unlock twice: a photo appears with the right app and time.
- [ ] Open a locked app and go back: a photo appears.
- [ ] Delete one entry, then delete all.

### Comfort
- [ ] Light and dark, and the largest text size in Android settings.
- [ ] TalkBack reads the lock screen, the app switches and the activity list sensibly.
- [ ] An Android 10 phone or emulator can unlock with a PIN.

## 12. Final Release Criteria
- **REQUIRES MANUAL QA** on a physical device, then WCMP is ready for Google Play submission.
