# PadelPop 4 (Android)

The PadelPop web app (`web/`) inside an Android app: same screens, sounds and rules as https://gopadelpop.vercel.app,
because it *is* the web app, shipped in the APK and shown full screen. App id `app.padelumpire.pop`, so it installs
next to Padel Umpire and PadelPop (v3), which are unchanged.

What the app adds on top of the web version (`MainActivity.kt`, `Bridge.kt`, and `web/src/native.ts` on the web side):

- **Clicker volume buttons.** While the scoreboard or the clicker test is open, volume up/down and media buttons are sent
  to the web app as key presses (1 press Blue, 2 Red, 3 undo, hold reads the score). Elsewhere they change the volume.
- **Voice commands** with the phone's own speech recognition (a WebView has none).
- **The phone's voices** for lines without a recorded clip.
- **Share sheet for text, pictures and videos.** Match cards, training cards and video shorts reach the Android share
  sheet as real files (the web app hands them over in pieces, `fileBegin`/`fileChunk`/`fileEnd`, through a FileProvider).
  "Save" on a short or a card puts it in Movies/PadelPop or Pictures/PadelPop.
- **Court cam**: the camera (and microphone, for sound) are asked for the first time Court cam opens.
- **Signing in through the browser.** Passkeys don't work inside a WebView, so "Sign in or join" opens
  `gopadelpop.vercel.app/app-signin?s=STATE` in the phone's browser. There the person signs in or creates their account
  with a passkey and taps "Back to the app", which asks the API for a separate session (`op=handoff`) and opens
  `padelpop://signin?s=STATE&t=TOKEN`. The app passes it to the web app, which keeps it only if STATE is the one it
  made. The recovery key also works right inside the app.
- Screen kept on, full screen, works offline.

Not in the app yet: Google Drive backup (Google blocks its sign-in inside apps' web views).

## Build

```bash
cd web && npm run build && cd ..
./gradlew :pop:assembleDebug   # pop/build/outputs/apk/debug/pop-debug.apk
```
