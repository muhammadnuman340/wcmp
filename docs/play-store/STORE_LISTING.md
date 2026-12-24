# Store listing for WCMP

Everything Google Play asks for on the listing page. The pictures are not in this repository. They show WCMP's own
screens, with apps that are made up and people who are drawn.

## Title (30 characters at most)

> WCMP App Lock: See Who Tried

Not "WCMP: Who Checked My Phone". Google Play already has "WTMP: Who Touched My Phone" with over a million downloads
(looked up on 24 December 2026). One letter and one word apart is close enough to be taken for the other app, and Google
does not allow titles that can be mistaken for another app's: https://support.google.com/googleplay/android-developer/answer/9888374

## Short description (80 characters at most)

> Lock your apps and see who tried to open them. Everything stays on your phone.

## Full description (4,000 characters at most)

```
WCMP locks the apps you choose and writes down every try to open them. If someone fails, the front camera can take a photo, so you know who it was.

Everything stays on your phone. WCMP has no account, no ads and no internet access.

Lock your apps
• Choose any app: messages, gallery, bank, mail.
• Locked apps open only with your fingerprint, your face or your phone's PIN, pattern or password.
• Choose when an app locks again: right away, after 1 minute or after 5 minutes.
• Pause locking for 15 minutes, for an hour or until the screen turns off. It comes back by itself.
• WCMP can offer to lock an app right after it was installed.

See who tried
• Each failed or cancelled unlock is saved with the app and the time.
• If you allow the camera, WCMP takes a photo after as many wrong tries as you choose. The screen says so while it happens.
• Wrong PINs, patterns and passwords on your phone's own lock can be saved too, if you turn that on.
• Get a notification when someone tried, if you want one.

Leaving your phone?
Turn on Watch my phone. When you're back, you get a report of each unlock, every app that was opened and for how long, apps that were installed or removed, and changes to the charger, SIM card and power.

Find it again
• Search by app, day or time of day, and save the searches you use often.
• See at which hours it happens most.

Know that it works
The health check shows what your phone lets WCMP do, and what could stop it.

Your data is yours
• Photos are encrypted with a key that never leaves your phone.
• Without internet access, WCMP can't send your data anywhere.
• Delete one entry or all of them, or have old activity deleted by itself.

What WCMP asks for, and why
• Accessibility: this app uses the AccessibilityService API to see which app is on the screen, so that it can show its lock over the apps you chose. While Watch my phone is on, it also saves which apps are opened. It doesn't read text, messages or passwords.
• Device admin: this app uses the Device Administrator permission, only if you turn on "Wrong tries". Android then tells WCMP that a wrong PIN, pattern or password was entered, never which one. WCMP can't lock or erase your phone.
• Camera: for photos of failed tries. You can leave it off.
• Notifications: only if you turn them on.

Good to know
• Your phone needs a screen lock: a PIN, pattern or password.
• There is no photo when the camera is blocked or covered, or when someone leaves very quickly.
• On some phones, battery saving can stop WCMP. The health check shows what to change.
• Use WCMP only on a phone that you own. Laws on taking photos of other people differ by country.

Questions or ideas? Write to numanxstudio@gmail.com
```

## Release notes for the first version (500 characters at most)

> The first version of WCMP. If something doesn't work on your phone, write to numanxstudio@gmail.com with its model and Android version.

## Pictures

| File | Where | Alt text (140 characters at most) |
| --- | --- | --- |
| `icon.png` | App icon, 512 × 512 | |
| `feature-graphic.png` | Feature graphic, 1024 × 500 | Drawn photos of three people, the one in front marked with a red cross |
| `1-who-tried.png` | Phone screenshot 1, all 1080 × 1920 | An entry that says Failed to unlock Messages, with the photo of a surprised young man |
| `2-locked.png` | 2 | WCMP's lock screen over Messages, with the buttons Unlock and Go back |
| `3-every-try.png` | 3 | A list of failed tries today, each with a small photo, the app and the time |
| `4-while-away.png` | 4 | A report from 1:05 to 2:40 PM with 2 unlocks, 3 opened apps and 1 app that stayed locked |
| `5-choose-apps.png` | 5 | A list of apps with switches. Bank, Gallery and Mail are locked |
| `6-wrong-pin.png` | 6 | The screen after a wrong PIN on the phone's lock. It says that WCMP is taking a photo |
| `7-search.png` | 7 | A search for Messages with 10 entries and the hours at which they happened |
| `8-stays-here.png` | 8 | WCMP's shield above the words It stays on your phone |

## Other fields

- App or game: App. Free or paid: Free. A free app can never become a paid one later, but it can get purchases inside.
- Category: Tools
- Email: numanxstudio@gmail.com
- Website: https://web.numanxstudio.com
- Privacy policy: https://web.numanxstudio.com/wcmp-privacy. It must have the text of `PRIVACY_POLICY.md` first

## App content (Play Console: Policy and programs, App content)

- Ads: no
- App access: no account or password is needed. Give the reviewers these steps:

```
No account is needed.
1. Set a screen lock (PIN) on the phone.
2. Open WCMP and tap through the welcome pages.
3. On Home, tap Allow access, read the explanation, tap Agree, and turn WCMP on in Android's Accessibility settings.
4. On the Apps tab, switch on any app.
5. Open that app. WCMP's lock screen appears. Tap Go back, then see the entry on the Activity tab.
6. Wrong tries at the phone's own lock: in Settings, switch on Wrong tries, tap Continue and activate it on Android's page. Lock the phone and enter three wrong PINs. The entry is on the Activity tab.
WCMP blocks screenshots and screen recording of its own screens.
```

- Content rating: the category for tools. Every question about violence, sexual content, drugs, gambling, contact with other users, sharing a location and purchases: no
- Target audience: 18 and over. Not made for children
- News app, government app, financial features, health features: no
- Advertising ID: not used
- Data safety, Accessibility and device admin: see `PLAY_CONSOLE_ANSWERS.md`
