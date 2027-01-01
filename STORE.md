# Publishing PadelPop to Google Play and the App Store

PadelPop ships to the stores as the same web app (`web/`) inside two shells: `pop/` + `wear/` for Android and Wear OS,
and `ios/` (Capacitor) for iPhone and iPad. No Mac is needed: Android builds on GitHub Actions, iOS on Codemagic.

App id on both stores: `app.padelumpire.pop`. Privacy policy: https://gopadelpop.vercel.app/privacy.html.
Support and account deletion: https://gopadelpop.vercel.app/support.html (`#delete` for the deletion steps).

## Google Play (phone + watch, one listing)

Rules as of Dec 2026: new apps target Android 16 (API 36), Wear OS apps API 35. Personal developer accounts made after
13 Nov 2023 must run a **closed test with at least 12 testers opted in for 14 days in a row** before production.

1. **Developer account.** Done Jan 1 2027: organisation account for 10K Ventures OÜ (D-U-N-S 536414724), owner login
   kim@10kventures.co, developer name "PadelPop App", trader, public email padelpop@10kventures.co. Organisation
   accounts skip the 12-tester closed test. Identity documents are with Google; then the phone check, then Create app.
2. **Upload key** (once). Made Dec 28 2026: the key, its password and certificate are in the project files under
   `store/signing/` (keep a copy safe). Claude can build signed bundles from it directly; to make a new key instead:
   Any computer with Java:
   `keytool -genkeypair -keystore padelpop-upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000`
   Keep the file and password safe (a password manager). Google re-signs the app with its own key (Play App Signing),
   so a lost upload key can be reset through Play support; it is not the end of the app.
3. **GitHub secrets** (repo Settings, Secrets and variables, Actions): `PP_UPLOAD_KEYSTORE_B64` (the .jks file in
   base64: `base64 -w0 padelpop-upload.jks`, or on Windows `certutil -encode`), `PP_KEYSTORE_PASSWORD`.
4. **Build.** Actions tab, "Store builds (Google Play)", Run workflow. Download `play-bundles`: the phone `.aab` and
   the watch `.aab` (phone version code 2,000,000 + n, watch 1,000,000 + n, same app id).
5. **Create the app** in Play Console, then: Testing, Closed testing, create a track, upload the phone bundle. Add the
   Wear OS form factor (Advanced settings, Form factors) and upload the watch bundle to its closed track.
6. **Testers** (personal accounts only; not needed for this organisation account). Add 12+ Google accounts (an email list or a Google Group), send them the opt-in link, and keep them
   opted in for 14 days. Testers who leave and rejoin restart their 14 days.
7. **Store listing and forms:** app name, short and full description, 512 px icon, 1024x500 feature graphic, phone
   screenshots (and watch screenshots for Wear OS), privacy policy URL, Data safety (see below), content rating,
   target audience (14+, matching the privacy policy), ads: none, account deletion URL (`support.html#delete`).
8. After 14 days: **Apply for production** (Dashboard), answer the questions about the test, and roll out.

Data safety, in short: collected only with an account: name/handle, user content (posts, comments), optional
approximate location and heart rate on posts, Google account email if used. Not shared, not sold, encrypted in transit,
deletable in the app. Microphone audio is processed by the phone's speech recognition and never stored or sent by us.

Installing the store version over a sideloaded APK: uninstall the old one first (different signing key).

## App Store (iPhone and iPad)

1. **Apple Developer Program**, individual, $99 a year, at developer.apple.com/programs. Approval is usually 1 to 2 days.
2. **App Store Connect**: My Apps, new app, bundle id `app.padelumpire.pop` (register it under Identifiers first),
   SKU `padelpop`. Users and Access, Integrations, App Store Connect API: create a key with App Manager access and
   download the `.p8` (only once).
3. **Codemagic** (codemagic.io, sign in with GitHub, free plan has 500 Mac minutes a month): add the repo, Team
   settings, Integrations, Developer Portal: add the API key (issuer id, key id, `.p8`) and name it `PadelPop ASC`.
4. **Build.** Start the "PadelPop iOS to TestFlight" workflow (`codemagic.yaml`). About 10 to 15 minutes. It builds
   the web app, syncs it into `ios/`, signs it and uploads to TestFlight.
5. **Test on the iPad**: install TestFlight from the App Store, accept the invite (you are an internal tester).
6. **Submit**: in App Store Connect add screenshots (iPhone 6.9"; the app is iPhone-only for now, so no iPad set), description, keywords, support URL,
   privacy policy URL, App Privacy answers (same as Data safety above), age rating, and a review note that explains
   voice scoring and gives a demo account for the feed. Then Submit for Review.

What the iOS app adds over the website (`web/src/native-ios.ts`, it fills in the same `window.PadelNative` bridge as
Android): the phone's speech recognition and voices, the share sheet for cards and video shorts, screen kept on, and
signing in through the browser (passkeys) with the `padelpop://signin` return link. iOS gives apps no access to the
volume buttons, so Bluetooth clickers that only send volume up/down do not work on iPhone; the watch app is Wear OS only.

Local iOS steps (on any computer with Node 24): `cd web && npm ci && npm run build`, then `cd ios && npm ci && npm run sync`.

## Review checklist (both stores)

- Account deletion in the app (Edit profile, Delete account) and on the web (`support.html#delete`). Done.
- Report post, block user, published contact (padelpop@10kventures.co). Done.
- Google sign-in is hidden in the iOS app and on the sign-in page it opens (`app-signin?ios=1`): offering it on iOS
  would also require Sign in with Apple (guideline 4.8).
- The iOS app is iPhone-only (`TARGETED_DEVICE_FAMILY = 1`) until the layout uses an iPad's width; it still runs on iPads.
- A sharper 1024 px app icon is wanted: the current one is upscaled from 512 px.
