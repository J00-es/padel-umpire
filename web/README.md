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

## Match insights

Your matches → a match opens the insights report (`src/insights/`), built on the phone from the engine's
point-by-point timeline (`WebHistory.timeline`): the story of the match, momentum you can scrub point by point, key
moments, game by game, head-to-head stats, each player's serve and return, a coach with strengths, things to work on
and drills for your level (Player card level, 0 to 7), and your progress over your last matches.

Sharing needs no server: **Share image** draws a 1080 × 1350 card on the phone; **Share live report** puts the match
inside the link after `#r=` (compressed, never sent to the web host), and anyone opening it gets the same interactive
report. What people said during the match is never put in a link or a card.

## Video shorts

Film a match and turn it into a 9:16 short with a TV-style score bug (`src/shorts/`), all on the phone:

- **Court cam** (Paused menu): films with the back camera while the match is scored by voice, clicker or watch. The
  recording keeps going across screens (a small REC picture shows it) and is saved in two-second pieces to IndexedDB,
  so a crash loses at most the last piece. Or pick a video filmed with the phone's camera app.
- **Cuts from the score**: each point's scoring time marks the end of its rally, so every rally is found without
  looking at the pictures (`plan.ts`). Court cam videos line up from the clock; an imported file is guessed from its
  save time and can be lined up by pausing on the end of one rally ("Point N ended here"). Each clip can be trimmed.
- **Best moments** picks the points that mattered (match, set and break points, games, long rallies), about 45 s.
- **Looks** (`templates.ts`): Prime, Pop, Clean and Arcade, all original. Score bug with sets, games, points and
  server; banners for break, set, match and golden points; who won the point; title and final cards; slow-motion
  replay of the last rally; an original synthesised beat (`beat.ts`) and/or the court sound.
- **Follow the play** (`follow.ts`) pans a 4:5 window towards what moves in the frame, leaning on small yellow-green
  moving spots that look like the ball. It is a smart pan from motion, not a trained ball tracker; for real ball
  tracking use `analyzer/`.
- **Export** (`render.ts`): the canvas and the sound are recorded with MediaRecorder in real time, MP4 where the
  browser can (Chrome 126+ and Safari), else WebM; shared through the phone's share sheet or saved. Nothing is uploaded.
## Training

Home → **Train** (`src/training/`): five programs built for padel and tennis (Court Ready, Fast Feet, Smash Power,
Injury Shield, Baseline Engine), each with three sessions. You pick the sport, sessions a week (2 to 5), level,
intensity and length (4, 6 or 8 weeks); each week adds a little and every fourth week is lighter. A session is
warm-up, a circuit for 2 or 3 rounds, then stretches, guided step by step with a timer, beeps and an original moving
figure for every exercise (`poses.ts`). There is also a 10 minute match warm-up, an after-match stretch, a library of
all 33 exercises, and a log for matches, classes and other activity. After a session you log effort (1 to 10), and
optionally where and your average heart rate; the hub shows this week, your week streak and minutes per week.
**Share image** draws a 1080 × 1350 card on the phone, **Share text** shares a line with the link. Training is saved in
this browser (`pp.training`) and in the Google Drive backup. When the accounts feature (`src/social/`) is in the app,
a **Post to feed** button appears and training posts get their own card in the feed.

General fitness guidance, not medical advice: a safety note is shown before the first program.

## PadelPop online (accounts and feed)

Home → **FEED**. Players make an account with a passkey (Face ID, fingerprint or screen lock: no password, no email),
follow each other, and post matches from the insights report ("POST TO FEED"). Posts get kudos and comments, and each
one is shown to everyone, followers or only you. The club, a ~1 km area and heart rate go with a post only when ticked.
Profiles and posts have links: `/u/handle` and `/p/id`.

- Server: `api/social.ts` (one Vercel Function), stored in the same free Upstash Redis as live score sharing.
- Client: `src/social/`. Other features post with `openComposer(draft)` (`api.ts`) and draw their card with
  `registerCard(kind, Component)` (`cards.tsx`).
- Google sign-in shows when `GOOGLE_CLIENT_ID` is set on Vercel (the same web client ID as `VITE_GOOGLE_CLIENT_ID`). Only a hash of the Google account id is kept, no email. Passkey accounts can link Google in Edit profile.
- A recovery key is shown once at passkey sign-up for a lost phone. Account → Download my data / Delete account.
- Inside the Android app, accounts open the web version (WebView passkeys need extra Android work).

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
