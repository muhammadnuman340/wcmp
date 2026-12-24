# Play Console answers for WCMP

Drafts that match the code on this branch. Read them before submitting.

## Accessibility declaration

- Accessibility tool for people with disabilities: **No**. Do not set `isAccessibilityTool`.
- Core feature: App Lock. The service reads the package name of the app on screen so that WCMP can show its lock screen over apps the user chose.
- What it does on the screen: Android 10 and 11 hold that lock screen back for up to five seconds after Home was pressed. Until it opens, the service draws a plain cover that says the app is locked. If the lock screen still isn't there after six seconds, the service presses Home and removes the cover. It does nothing else for the user: no taps, no typing. The disclosure says this.
- Second feature: Watch my phone. Only while the user turns it on, WCMP saves the name and time of every app opened and each phone unlock, and changes to the charger, SIM card, power and installed apps, so that they can see what happened on their own phone. The disclosure says this. Off by default.
- Data: package name and time of protected app openings, and of all app openings while Watch my phone is on. Stored only on the phone. Window text is not read (`canRetrieveWindowContent="false"`).
- Video to record on a phone: open WCMP, tap Allow access on Home, show the full disclosure, tap Agree, turn WCMP on in Android settings, then open a protected app and show the lock screen. Also show No thanks, and turning Watch my phone on, its report, and turning it off.
- WCMP blocks screen recording (`FLAG_SECURE`), so film the phone with a second device.

## Device admin

- Off by default. The user turns on "Wrong tries" in Settings, reads WCMP's own explanation first, and then agrees on Android's page.
- The only policy asked for is `watch-login`: Android says that a wrong or right PIN, pattern or password was entered, never which one. WCMP can't lock the phone, erase it or change its password.
- Why: to write down wrong tries at the phone's own lock, with a photo after as many as the user chooses, two unless they change it. The photo is taken by a screen that covers the lock for a moment and says "WCMP is taking a photo", never in secret.
- This also works between a restart and the first unlock. Android wakes WCMP for it, and what WCMP notes then stays in the phone's encrypted storage until the unlock.
- WCMP is removed as a device admin with the same switch. While it is on, Android asks to switch it off before uninstalling. The explanation says this.
- Not used to stop anyone from uninstalling WCMP, and not described that way anywhere.

## Permissions that Android does not ask about

- `QUERY_ADVANCED_PROTECTION_MODE`: the health check says whether Android's Advanced Protection is on, because from Android 17 it takes Accessibility access away from apps like this one.

## Foreground service declaration

- Not needed. WCMP has no foreground service of its own. The front camera photo is taken by the lock screen, by the screen that covers the phone's own lock after wrong tries, or by Settings for a test photo, only while that screen is showing. The screen says "Taking a photo" while it happens.
- If Play Console still asks about `FOREGROUND_SERVICE`: that permission comes from the WorkManager library. WCMP starts no service of any type with it.

## Advanced Protection on Android 17

- Android 17 removes Accessibility access from every app that is not an accessibility tool while Advanced Protection is on. App Lock can't work then. WCMP says so in its health check and doesn't try to get around it.

## Data safety

- The app has no internet permission, so no data is collected by or shared with the developer.
- Google defines collection as sending data off the device. Data handled only on the device does not need to be declared as collected.

## Store text and pictures

In `STORE_LISTING.md`, with the answers for the App content page.

Do not use words such as spy, surveillance, secret, silent or track in the listing, screenshots or title. Never suggest installing WCMP on another person's phone.

## Before you submit

1. Enter https://web.numanxstudio.com/wcmp-privacy as the privacy policy in Play Console, once that page has the text of `PRIVACY_POLICY.md`.
2. Create a release keystore, back it up in two places and never commit it.
3. Build the signed bundle: `gradlew bundleRelease` with KEYSTORE_PATH, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD set.
4. Run the manual checklist in `docs/WCMP_RELEASE_READINESS.md` on a real phone.
5. Check in Play Console whether your account must run a closed test first.
