# PadelPop on the web

The same umpire as the Android app (the scoring engine is shared Kotlin, compiled to JavaScript), as a web app you can
install on any phone. It works offline once opened, and updates itself when a new version is published.

- **Open it:** https://gopadelpop.vercel.app
- **Install:** Android (Chrome): "Install PadelPop" on the home screen, or the browser menu. iPhone (Safari): Share, then
  "Add to Home Screen".
- **Updates:** Vercel (project `padelpop`) builds `web/` on every push: `main` goes live, other branches get a preview
  link. Installed copies download the new version in the background and switch to it on the home screen, never mid-match.
- **Engine and clips:** Vercel has no Java or ffmpeg, so the engine compiled to JavaScript (`web/engine`) and the clips
  (`web/public/voice`) are kept in the repo. `.github/workflows/web-sync.yml` refreshes them when the engine or the
  Android clips change on `main`.
- **Voice commands** use the browser's speech recognition (Chrome on Android, Safari on iPhone). The microphone pauses
  while the umpire speaks, so it never scores from its own announcements.
- **Your data** stays in the browser. Optional Google sign-in backs up matches and settings to a hidden PadelPop folder in
  your own Google Drive (`drive.appdata` scope: the app sees only its own file).

## Google sign-in setup (once, free)

1. In Google Cloud Console, create a project, then an OAuth client of type "Web application".
2. Authorised JavaScript origin: `https://gopadelpop.vercel.app`.
3. In Vercel, project `padelpop` → Settings → Environment Variables, add `VITE_GOOGLE_CLIENT_ID` (it is public, not a
   secret) and redeploy. Or paste it in the app under Settings → Google Drive backup.

## Develop

```bash
cd web && npm install
npm run engine    # engine to JavaScript in web/engine (needs Java 17)
npm run voices    # umpire clips to web/public/voice (needs ffmpeg)
npm run dev
```
