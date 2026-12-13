# PadelPop 4 (Android)

The PadelPop web app (`web/`) inside an Android app: same screens, sounds and rules as https://gopadelpop.vercel.app,
because it *is* the web app, shipped in the APK and shown full screen. App id `app.padelumpire.pop`, so it installs
next to Padel Umpire and PadelPop (v3), which are unchanged.

What the app adds on top of the web version (`MainActivity.kt`, `Bridge.kt`, and `web/src/native.ts` on the web side):

- **Clicker volume buttons.** While the scoreboard or the clicker test is open, volume up/down and media buttons are sent
  to the web app as key presses (1 press Blue, 2 Red, 3 undo, hold reads the score). Elsewhere they change the volume.
- **Voice commands** with the phone's own speech recognition (a WebView has none).
- **The phone's voices** for lines without a recorded clip, and the Android share sheet.
- Screen kept on, full screen, works offline.

Not in the app yet: Google Drive backup (Google blocks its sign-in inside apps' web views), and the watch app link.

## Build

```bash
cd web && npm run build && cd ..
./gradlew :pop:assembleDebug   # pop/build/outputs/apk/debug/pop-debug.apk
```
