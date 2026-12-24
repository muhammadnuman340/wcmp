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
- **Photos**: Taken by the WCMP screen that is showing. There is no background camera service. Until a photo is encrypted it is only in the folder `readable` in the cache, with the copies that the camera library makes. That folder is emptied after every photo and whenever WCMP starts.
- **Gaps in protection**: Each time locked apps stop being locked is recorded, with cause, start and end. After a force stop WCMP can only say when it was last seen working. The phone being off is not counted.
- **Errors**: Kept on the phone, at most 50, and shown in Settings when there are any.
- **Order**: A failed try is saved first, with its own time. Its photo, or the reason there is none, is added after.
- **Biometrics**: Locked apps and WCMP itself ask for BiometricPrompt or the device credential. Android is asked directly, only while the phone is unlocked and in use, and the question is closed when the phone is put away.
- **WCMP's own lock**: Locks at once when the screen turns off, wherever WCMP is by then, and half a minute after WCMP was left.
- **Locked apps**: Only the app in front can be unlocked. One that is unlocked while something else is already on the screen asks the next time. Android 10 and 11 hold the lock screen back for up to five seconds after Home was pressed. Until it opens, WCMP covers the app itself, never over the phone's own lock screen. Without a lock screen after six seconds it goes to the home screen and notes that under Problems.
- **Pause**: The owner can pause locking until the screen turns off, for 15 minutes or for an hour, behind WCMP's own lock. It ends by itself, by a clock that nobody can turn back, and when WCMP is stopped. Each pause is in Activity as a gap.
- **Wrong tries at the phone's own lock**: Off until the owner makes WCMP a device admin app on Android's page. It asks for `watch-login` only. A single slip that is followed by an unlock within a minute isn't kept. After two wrong tries, or as many as the owner chooses, a screen that says so covers the lock for a moment and takes a photo.
- **Before the first unlock after a restart**: Android still keeps WCMP's files locked then, and runs only the two parts marked `directBootAware`: the one that hears about wrong tries and the screen that takes the photo. What they note goes to a small database in device-protected storage, and the photo is encrypted as always. At the first unlock both move to the rest and nothing stays behind (`BeforeUnlock`, `EarlyTries`).
- **Tamper Detection**: A photo that was changed or is missing is shown as unreadable, never as a partial picture. A photo whose key the phone does not give is reported as that, not as damaged.

## 5. Privacy Summary
- **Network**: Completely offline. No HTTP networking dependencies exist.
- **Analytics**: Zero telemetry, tracking, or crash reporting SDKs.
- **Screenshots**: Blocked via `FLAG_SECURE` on sensitive activities and every screen of WCMP itself.
- **Backups**: Explicitly disabled (`android:allowBackup="false"`).
- **Logging**: Production source has been scrubbed of all `Log.d` and stack trace leakage.
- **Health check**: Reads settings when the owner opens it. None needs a permission that Android would ask the owner about. The readings are shown and never saved. It gives no score, and says what WCMP can't see.
- **Seeing other apps**: The manifest asks to see home screens, apps with an accessibility service, apps that read notifications and device admin apps, to name them. This needs no permission.
- **Search**: Works on the phone, over what Activity and Watch my phone already hold. A saved search keeps only what was filled in and when it was last opened.

## 6. Automated Test Results
- **JVM Unit Tests**: 381 passed, on Android 15 and, where it behaves differently, on Android 10. They cover search and saved searches, wrong tries at the phone's own lock, also before the first unlock after a restart, and after how many a photo is taken, weeks with more tries than usual, pausing, the offer to lock new apps, the question for the PIN and everything that can come between, the health check, encryption, the photo key when the key store fails, gaps in protection, notifications, the lock, its cover and the ways around it, Watch my phone, the database upgrade from version 6, the app list, the activity log, the real screens, and a picture of every screen.

- **Virtual phones**: `.github/workflows/virtual-phone.yml` installs the release build on Android 10, 14 and 16 and uses it like a person would: 60 checks on each. They cover first use, locking and unlocking with the PIN, wrong PINs, Back, Home, switching apps, the list of recent apps, the screen turning off or Home being pressed around the moment that the PIN is asked, photos, notifications, Watch my phone, locking Settings, the health check, search and saved searches, a week and a month as a report, pausing, wrong PINs on the phone's own lock with their photo, a new app and its notification, the charger, Android's Advanced Protection, turning the access off, a force stop, a restart and an update. See section 9. On 23 December 2026 all 60 passed on each of the three (run 51398555874). Three more, for wrong PINs before and after the first unlock, are written and have not run there yet.
- **Before the first unlock, tried by hand on 24 December 2026**: On a virtual Android 10 phone two wrong PINs right after a restart were noted, the photo was taken and encrypted, and after the unlock the entry opened with it. That phone ran without a real processor, so this build gave the camera more time than the real one. On Android 14 the tries were noted and arrived too, but the camera had not been allowed there, so a photo has not been seen yet.
- **Not checked anywhere yet**: a fingerprint, a face, a pattern or a password on the phone's own lock, a real camera, a SIM card that is taken out, and Android 10 being switched off by a person. Its virtual phone can only have the plug pulled, and then no app hears that it goes off.

## 7. Build Results
- **Debug**: `assembleDebug` builds successfully.
- **Release**: `assembleRelease` builds successfully (minified).

## 8. Release Artifact Information
- The release signing configuration is bound to environment variables. Without them, `./gradlew assembleRelease` safely produces an unsigned `app-release-unsigned.apk`.

## 9. Hardware Verification Status
- **Physical Device**: NOT VERIFIED. First report from one, on 24 December 2026: no photo of wrong tries after a restart. The cause was in WCMP and is fixed, see section 4.
- **Virtual phones**: VERIFIED on Android 10, 14 and 16 (Google images, PIN only, simulated camera).
- **What they cannot show**: a real fingerprint or face, a real camera, and phone makers' own battery saving. The tests also switch the Accessibility access on with a command, not through Android's own page. A SIM card can't be taken out of them.
- **Seen on them**: The first photo can fail with "The camera took too long" while the phone is very busy. The entry is saved and says so.
- **Seen on them**: A force stop makes Android take the Accessibility access away on all three versions. The owner has to switch it on again.
- **Seen on them**: Android 14 can lose one PIN when Home is pressed in the instant that the question opens. WCMP can't close what Android leaves behind, only wait for it and ask again.
- **Seen on them**: A locked app that comes back through the list of recent apps could be read for 0.2 to 0.6 seconds before the lock screen or the cover was there. After three wrong PINs the phone's own lock was back within 0.7 to 1.8 seconds, and the phone stayed locked.
- **Found by them and fixed**: The lock screen could stop asking for the PIN. For half a minute after leaving it, WCMP opened without asking, even when the screen had been off. An app that was unlocked after the home screen had taken over stayed open. The question could be on top of the phone's own lock screen. Android 10 lost PINs when the screen turned off or Home was pressed around the question. On Android 10 a locked app that came back through the list of recent apps could be read for some seconds, and later still for two when the home screen spoke last. Whoever pressed Home on the lock and opened the app again within a second landed on the home screen instead of being asked.

## 10. Known Limitations
- **Room Migrations**: Due to missing historical `.json` schema exports for versions 1, 2, 3, and 4, automated SQLite SQLite migration assertions using `MigrationTestHelper` cannot be fully executed.
- **List of recent apps**: Android shows a small picture of each app's last screen there, also of a locked one. Seen on all three versions. Only the app itself can hide it, and some have a setting for that.
- **Wrong tries at the phone's own lock**: Android reports PINs, patterns and passwords, not fingers or faces. Phone makers can refuse the screen that takes the photo, and then the entry says so. An unlock by finger or face is only noted while the access is on.
- **SIM card**: An eSIM that is switched off looks the same as a card that was taken out, and the report says both. Some phones say nothing about a card while airplane mode is on.
- **Advanced Protection on Android 17**: Takes Accessibility access away from apps like this one, so App Lock can't work next to it. The health check says so. Read in Google's announcements, not tested, because the build still targets Android 16.
- **Hardware Abstractions**: The camera, fingerprint and face readers, and battery saving by phone makers require physical device testing.

## 11. Manual QA Checklist
Automated tests cover the lock logic and draw every screen, but not real fingerprint, camera or accessibility hardware. Do these on a real phone before release. Items marked (virtual) passed on virtual phones, so one quick look is enough.

### First run
- [ ] WCMP asks for your fingerprint or PIN before showing anything.
- [ ] Allow access shows the explanation first, and No thanks does not open settings.
- [ ] (virtual) After turning access on, Home changes to the next step by itself.

### App Lock
- [ ] A locked app shows the lock screen before its content can be read.
- [ ] The right fingerprint opens it, and it does not ask again while it stays open.
- [ ] Back, Home and the back gesture never reveal the app.
- [ ] (virtual) Open a locked app, press Home, and come back quickly through the recent apps: it is locked or covered within a second.
- [ ] (virtual) Unlock an app, turn the screen off and on: locked again.
- [ ] With a lock screen of WCMP showing, turn the screen off and on, and wait five seconds before you unlock the phone. WCMP asks after that, not before, and opens with one fingerprint or PIN.
- [ ] (virtual) Leave WCMP with Home, turn the screen off and on, and open WCMP again straight away: it asks.
- [ ] (virtual) With Settings locked, opening Android settings asks first.
- [ ] (virtual) Restart the phone and open a locked app straight away: it asks.
- [ ] Set Lock again to 1 minute. Coming back within a minute does not ask, coming back later does, and turning the screen off always does.

### Pause
- [ ] Pause for 15 minutes: a locked app opens without asking. Lock now: it asks again.
- [ ] Pause for 15 minutes, open a locked app and leave it open: when the time is over, the lock covers it.
- [ ] Pause until the screen turns off, and turn the screen off and on: a locked app asks again.

### Wrong tries at the phone's lock
- [ ] Settings, Wrong tries: WCMP explains it first, then Android's page opens. After agreeing, the switch is on.
- [ ] Enter one wrong PIN and then the right one: nothing in Activity.
- [ ] Enter three wrong PINs: from the second one a screen says "That didn't unlock the phone", and the phone's lock comes back by itself. Activity has one entry with 3 tries, a photo and the time of the unlock after that.
- [ ] Restart the phone and enter three wrong PINs before unlocking it for the first time: the same happens, and the entry is in Activity after the unlock.
- [ ] The phone's emergency call can still be reached from its lock, right after the photo.
- [ ] Try a wrong finger five times, then the PIN: the wrong fingers are not in Activity, as the explanation says.
- [ ] Switch it off in Settings: wrong PINs are no longer noted, and WCMP can be uninstalled.

- [ ] Settings, Photos, Take it after: choose 1 wrong try. One wrong PIN on the phone's lock now takes a photo, and stays in Activity even if the right one follows. Choose 2 again.

### More than usual
- [ ] After three weeks of use: a week with at least three failed tries, and twice as many as before, says "More than usual" on Home.
- [ ] Tap the week on Home: it opens as a report. "Last 30 days" is one tap away, there and under Activity, Reports.

### Search
- [ ] Search for an app, a day and "photo". Everything that is found fits, and tapping it opens the entry or the report.
- [ ] Save a search, cause something that it finds, and look in Activity: it says "1 new". Open it: the mark goes away.

### New apps
- [ ] Switch it on, install an app from the Play Store: a quiet notification offers to lock it. Tap Lock it, open the app: it asks.
- [ ] Update an app: no notification.

### Watch my phone
- [ ] Turn it on, turn the screen off, unlock the phone, open two apps, then open WCMP. The report shows the unlock and both apps with sensible times.
- [ ] (virtual) Open a locked app without unlocking it. The report says it stayed locked.
- [ ] Restart the phone while watching. It still says it is watching, and notes what comes after.
- [ ] While watching, unplug the charger, take the SIM card out and put it back, install an app and restart the phone. All of it is in the report, once, with sensible times. Airplane mode on and off is not.
- [ ] Turn Accessibility access off while watching. Home says watching is paused.
- [ ] Add the quick settings button in Settings and start watching with it.
- [ ] Leave it on overnight and check the battery use in Android settings.

### Gaps in protection
- [ ] Lock an app, turn WCMP's access off in Android settings and on again: Activity shows "Your apps weren't locked" with both times.
- [ ] Force stop WCMP in Android settings, then open it: Activity shows the gap from when it was last seen working. Check that Android really took the access away.
- [ ] Restart the phone and wait two minutes: no gap is recorded.
- [ ] (virtual) Install a newer version over this one: no gap is recorded.
- [ ] Leave the phone alone overnight, then look for "Android wasn't running it".

### Notifications
- [ ] Switch all three on. Android asks for permission once.
- [ ] Say no: Settings shows "Android is blocking these", and tapping it asks again or opens Android settings.
- [ ] Fail an unlock: a silent notification appears. Tapping it asks to unlock WCMP, then opens Activity, and it is gone.
- [ ] Turn WCMP's access off: "Your apps aren't locked" appears, and goes when the access is back.

### Problems
- [ ] After all tests, look in Settings under About. If Problems is there, open it, copy the text and send it.

### Health check
- [ ] (virtual) Open it from Home and from Settings. Each line matches this phone's own settings.
- [ ] (virtual) Tap a line with a green label: the right Android page opens. Change the setting, come back: the line has changed.
- [ ] (virtual) Check the saved photos. All of them open.
- [ ] (virtual) "Other apps with special access" names the apps that Android's own lists show.

### Photos
- [ ] Save a copy of a photo. It appears in the gallery, in the WCMP folder.
- [ ] Take a test photo in Settings. It appears in Activity, the right way up.
- [ ] Fail an unlock twice: a photo appears with the right app and time.
- [ ] Open a locked app and close the PIN or fingerprint window: the lock screen may briefly say "Taking a photo", the phone goes to its home screen, and the photo is in Activity.
- [ ] Open a locked app, close the PIN window, and press Home straight away: the entry is in Activity with a photo or a reason, and the app stays locked.
- [ ] Open the camera app in split screen or use a video call, then fail an unlock: the entry says why there is no photo, if there is none.
- [ ] Delete one entry, then delete all.

### Comfort
- [ ] Light and dark, and the largest text size in Android settings.
- [ ] TalkBack reads the lock screen, the app switches and the activity list sensibly.
- [ ] (virtual) An Android 10 phone or emulator can unlock with a PIN.

## 12. Final Release Criteria
- **REQUIRES MANUAL QA** on a physical device, then WCMP is ready for Google Play submission.
