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
- Local Storage: Room Database v8 & DataStore Preferences.
- Coroutines / StateFlow for reactive UI and background IO processing.

## 4. Security Summary
- **Storage**: All evidence is AES-GCM encrypted and stored in `filesDir/evidence`.
- **Key Management**: Keys are generated and stored inside the Android KeyStore. They are numbered, each photo says which one it needs, and a number that a saved photo needs is never given to a new key. A key store error stops the new photo from being saved, and never touches older ones.
- **Photos**: Taken by the WCMP screen that is showing. There is no background camera service.
- **Gaps in protection**: Each time locked apps stop being locked is recorded, with cause, start and end. After a force stop WCMP can only say when it was last seen working. The phone being off is not counted.
- **Errors**: Kept on the phone, at most 50, and shown in Settings when there are any.
- **Order**: A failed try is saved first, with its own time. Its photo, or the reason there is none, is added after.
- **Biometrics**: Locked apps and WCMP itself ask for BiometricPrompt or the device credential.
- **Tamper Detection**: A photo that was changed or is missing is shown as unreadable, never as a partial picture. A photo whose key the phone does not give is reported as that, not as damaged.

## 5. Privacy Summary
- **Network**: Completely offline. No HTTP networking dependencies exist.
- **Analytics**: Zero telemetry, tracking, or crash reporting SDKs.
- **Screenshots**: Blocked via `FLAG_SECURE` on sensitive activities and every screen of WCMP itself.
- **Backups**: Explicitly disabled (`android:allowBackup="false"`).
- **Logging**: Production source has been scrubbed of all `Log.d` and stack trace leakage.

## 6. Automated Test Results
- **JVM Unit Tests**: 207 passed. They cover encryption, the photo key when the key store fails, gaps in protection, notifications, the lock and the ways around it, Watch my phone, the database upgrade from version 6, the app list, the activity log, the real screens, and a picture of every screen.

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
- **Hardware Abstractions**: CameraX and AccessibilityService transition reliability require physical device testing.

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

- [ ] Set Lock again to 1 minute. Coming back within a minute does not ask, coming back later does, and turning the screen off always does.

### Watch my phone
- [ ] Turn it on, turn the screen off, unlock the phone, open two apps, then open WCMP. The report shows the unlock and both apps with sensible times.
- [ ] Open a locked app without unlocking it. The report says it stayed locked.
- [ ] Restart the phone while watching. It still says it is watching, and notes what comes after.
- [ ] Turn Accessibility access off while watching. Home says watching is paused.
- [ ] Add the quick settings button in Settings and start watching with it.
- [ ] Leave it on overnight and check the battery use in Android settings.

### Gaps in protection
- [ ] Lock an app, turn WCMP's access off in Android settings and on again: Activity shows "Your apps weren't locked" with both times.
- [ ] Force stop WCMP in Android settings, then open it: Activity shows the gap from when it was last seen working. Check that Android really took the access away.
- [ ] Restart the phone and wait two minutes: no gap is recorded.
- [ ] Install a newer version over this one: no gap is recorded.
- [ ] Leave the phone alone overnight, then look for "Android wasn't running it".

### Notifications
- [ ] Switch both on. Android asks for permission once.
- [ ] Say no: Settings shows "Android is blocking these", and tapping it asks again or opens Android settings.
- [ ] Fail an unlock: a silent notification appears. Tapping it asks to unlock WCMP, then opens Activity, and it is gone.
- [ ] Turn WCMP's access off: "Your apps aren't locked" appears, and goes when the access is back.

### Problems
- [ ] After all tests, look in Settings under About. If Problems is there, open it, copy the text and send it.

### Photos
- [ ] Save a copy of a photo. It appears in the gallery, in the WCMP folder.
- [ ] Take a test photo in Settings. It appears in Activity, the right way up.
- [ ] Fail an unlock twice: a photo appears with the right app and time.
- [ ] Open a locked app and go back: the lock screen says "Taking a photo", the phone goes to its home screen, and the photo is in Activity.
- [ ] Open a locked app, go back, and press Home straight away: the entry is in Activity with a photo or a reason, and the app stays locked.
- [ ] Open the camera app in split screen or use a video call, then fail an unlock: the entry says why there is no photo, if there is none.
- [ ] Delete one entry, then delete all.

### Comfort
- [ ] Light and dark, and the largest text size in Android settings.
- [ ] TalkBack reads the lock screen, the app switches and the activity list sensibly.
- [ ] An Android 10 phone or emulator can unlock with a PIN.

## 12. Final Release Criteria
- **REQUIRES MANUAL QA** on a physical device, then WCMP is ready for Google Play submission.
