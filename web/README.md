# PadelPop on the web

The same umpire as the Android app (the scoring engine is shared Kotlin, compiled to JavaScript), as a web app you can
install on any phone. It works offline once opened, and updates itself when a new version is published.

- **Open it:** https://j00-es.github.io/padel-umpire/
- **Install:** Android (Chrome): "Install PadelPop" on the home screen, or the browser menu. iPhone (Safari): Share, then
  "Add to Home Screen".
- **Updates:** every push to `main` that touches the engine or `web/` rebuilds the site (`.github/workflows/web.yml`).
  Installed copies download the new version in the background and switch to it on the home screen, never mid-match.
- **Voice commands** use the browser's speech recognition (Chrome on Android, Safari on iPhone). The microphone pauses
  while the umpire speaks, so it never scores from its own announcements.
- **Your data** stays in the browser. Optional Google sign-in backs up matches and settings to a hidden PadelPop folder in
  your own Google Drive (`drive.appdata` scope: the app sees only its own file).

## Google sign-in setup (once, free)

1. In Google Cloud Console, create a project, then an OAuth client of type "Web application".
2. Authorised JavaScript origin: `https://j00-es.github.io`.
3. Add the client ID as a repository variable named `GOOGLE_CLIENT_ID` (it is public, not a secret), or paste it in the
   app under Settings → Google Drive backup.

## Develop

```bash
./gradlew :engine:jsBrowserProductionLibraryDistribution   # engine to JavaScript
cd web && npm install && npm run voices                       # umpire clips to web/public/voice (needs ffmpeg)
npm run dev
```
