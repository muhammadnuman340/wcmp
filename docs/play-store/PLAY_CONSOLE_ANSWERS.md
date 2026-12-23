# Play Console answers for WCMP

Drafts that match the code on this branch. Read them before submitting.

## Accessibility declaration

- Accessibility tool for people with disabilities: **No**. Do not set `isAccessibilityTool`.
- Core feature: App Lock. The service reads the package name of the app on screen so that WCMP can show its lock screen over apps the user chose.
- What it does on the screen: Android 10 and 11 hold that lock screen back for up to five seconds after Home was pressed. Until it opens, the service draws a plain cover that says the app is locked. If the lock screen still isn't there after six seconds, the service presses Home and removes the cover. It does nothing else for the user: no taps, no typing. The disclosure says this.
- Second feature: Watch my phone. Only while the user turns it on, WCMP saves the name and time of every app opened and each phone unlock, so that they can see what happened on their own phone. The disclosure says this. Off by default.
- Data: package name and time of protected app openings, and of all app openings while Watch my phone is on. Stored only on the phone. Window text is not read (`canRetrieveWindowContent="false"`).
- Video to record on a phone: open WCMP, tap Allow access on Home, show the full disclosure, tap Agree, turn WCMP on in Android settings, then open a protected app and show the lock screen. Also show No thanks, and turning Watch my phone on, its report, and turning it off.
- WCMP blocks screen recording (`FLAG_SECURE`), so film the phone with a second device.

## Foreground service declaration

- Not needed. WCMP has no foreground service of its own. The front camera photo is taken by the lock screen, or by Settings for a test photo, only while that screen is showing. The screen says "Taking a photo" while it happens.
- If Play Console still asks about `FOREGROUND_SERVICE`: that permission comes from the WorkManager library. WCMP starts no service of any type with it.

## Data safety

- The app has no internet permission, so no data is collected by or shared with the developer.
- Google defines collection as sending data off the device. Data handled only on the device does not need to be declared as collected.

## Store text

Short description (max 80 characters):

> Lock your apps and see who tried to open them. Everything stays on your phone.

Do not use words such as spy, surveillance, secret, silent or track in the listing, screenshots or title. Never suggest installing WCMP on another person's phone.

## Before you submit

1. Enter https://web.numanxstudio.com/wcmp-privacy as the privacy policy in Play Console, once that page is live.
2. Create a release keystore, back it up in two places and never commit it.
3. Build the signed bundle: `gradlew bundleRelease` with KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD set.
4. Run the manual checklist in `docs/WCMP_RELEASE_READINESS.md` on a real phone.
5. Check in Play Console whether your account must run a closed test first.
