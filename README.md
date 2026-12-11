# Padel Umpire

A private Android app that acts as your courtside padel umpire. Leave the phone by the court, say “Win” or “Lose” after each rally, and a calm British umpire calls the score. Your Fitbit mirrors a notification after every score change. Everything you say is transcribed as text so you can review afterwards why you won or lost.

Everything runs on the phone. There is no cloud backend, no analytics and no paid service, and raw audio is never stored.

## Install

1. Copy `dist/PadelUmpire-debug.apk` to your Android phone (Android 8.0 or newer).
2. Open it and allow “Install unknown apps” for your file manager or browser when Android asks.
3. Open **Padel Umpire**. Allow the microphone when you tap **Start listening**. Allow notifications if you want Fitbit alerts.

To build it yourself: `./gradlew :app:assembleDebug` (needs JDK 17+ and the Android SDK).

## How you score

| You say (on its own) | What happens |
|---|---|
| **“Win”** (or “Our point”, “Point us”) | Your team wins the rally |
| **“Lose”** (or “Their point”, “Point them”) | They win the rally |
| **“Score”** (or “What’s the score?”, “Current score”) | Reads points, games and sets. Changes nothing and sends no alert |
| **“Undo”** | Removes the last rally, even one that ended a game, set or match |
| “Win smash”, “Lose net”, “Lose out”, “Win volley”, “Lose double fault” … | Same as Win/Lose, and the reason goes into the analysis |

* Only a short command on its own counts. Sentences like “we lost that one” go into the transcript and never score.
* The mic pauses while the umpire speaks, so its own calls are never heard as commands.
* If the same command arrives twice within 2.5 seconds (a duplicate result, an echo, or you repeating yourself), it counts once. You can change the window in Settings.
* The two big **+ US / + THEM** buttons, **Undo** and **Score** always work as a backup.
* If you rename the teams (for example Blue and Red), “Blue”, “Point blue” and “Red point” also work.

### Do I need to follow points, games and sets?

No. Watch the **big number**: that’s the current game (0, 15, 30, 40, then the game). Points win games, games win sets (first to 6, two clear, tiebreak at 6–6), and sets win the match (best of three). The umpire announces games and sets when they change, and the smaller numbers show them.

Defaults: best of three, **classic advantage**, 7-point tiebreak at 6–6 (win by two). Under **New match** you can switch to golden point, one set or best of five, use a 10-point match tiebreak instead of a deciding set, and choose who serves first.

## The announcer

* **George** (British male) and **Emma** (British female) are pre-rendered and bundled: 243 calls each, made with the open Kokoro-82M model (Apache-2.0). Nothing is streamed and nothing is paid per rally. `tools/render_voice.py` regenerates them.
* Ordinary rallies get a short call (“Thirty, fifteen.”). The umpire also announces games, change of ends, tiebreaks, sets and the match. Saying “Score” gets “Thirty, fifteen. We lead four games to three. One set all.”
* Settings has **Hear announcer** and **Hear a game** previews. **Phone’s system voice** is the fallback (British locale), and it also speaks custom team names.
* **My voice**: Settings › Record my own voice. You record the umpire lines yourself, most-used first, and any line you skip uses George. This is your own recordings, not AI voice cloning (see “Not built” below).
* Sound plays through the phone’s current media output, including a connected Bluetooth speaker.

## Fitbit alerts

1. Menu › **Fitbit alerts** › turn on **Score alerts**.
2. In the **Fitbit app** on the phone, go to your device › Notifications › App notifications, then turn on **Padel Umpire**. Make sure Android lets the Fitbit app read notifications.
3. Tap **Test Fitbit alert**. The watch should buzz with “30–15 points · 4–3 games · 1–1 sets”.

Each point, game, set, match, undo, new match or reset posts a **new** notification with a new ID on the “Score alerts (Fitbit)” channel. Asking for the score never posts one. The app doesn’t use any Fitbit API.

## Players and Google sign-in

Menu › **Players** lets each player sign in with Google on this phone (Android Credential Manager), then set their own name and team. You can also add players by name. Players are saved with each match and its report.

Google requires a free OAuth client before sign-in works. This takes about 5 minutes and you only do it once:

1. In console.cloud.google.com, create a project, then go to APIs & Services › OAuth consent screen (External, add yourself and your friends as test users).
2. Go to Credentials › Create OAuth client ID › **Android**, with package `app.padelumpire` and SHA-1 `A8:6D:0F:90:6C:56:9D:3B:BD:F6:4B:E5:9D:32:3D:BB:B5:57:B0:CE`. The APK is signed with the fixed key in `app/debug.keystore`.
3. Create another OAuth client ID of type **Web application**. Copy its client ID.
4. In the app, go to Players and paste the Web client ID.

Sign-in only identifies people on this phone. There is no server, so nothing syncs to other phones. If other players want to **see** the score, turn on Settings › **Live scoreboard**. Anyone on the same Wi-Fi or on your hotspot can then open the address shown (`http://<phone-ip>:8765`) in a browser. It shows the score only, never the transcript.

## Transcript and “why we won / lost”

Every recognised phrase is saved as text with its time and the score at that moment: talk, commands, ignored duplicates, umpire calls and mic events. Menu › **Why we won / lost** (or **History** for older matches) shows:

* A ranked story: points share, break points converted, hold percentage, pressure points (30–30, deuce, game points), deuce and golden points, tiebreaks, set-by-set trend, the reasons you called (“net ×7”), and the words said most before points you lost.
* A momentum chart, a stats table and the full transcript with filters.
* **Share report + transcript** sends it as plain text, for example to an AI assistant for deeper coaching.

## Two-minute courtside test

1. Connect your Bluetooth speaker if you’re using one. Open the app and tap **Start listening**. The chip should turn green and read “Listening”.
2. Say **“Win”**. You should hear “Fifteen, love.” and see 15–0. If alerts are on, the watch buzzes.
3. Say **“Win”** again right away. It is ignored as a duplicate (shown in amber in the transcript). After a few seconds, say **“Lose”**. You should hear “Fifteen all.”
4. Say “that was a great shot”. The score doesn’t change, and the line appears under “Heard:”.
5. Say **“Score”**. You get the full readout and no watch buzz.
6. Say **“Undo”**. You hear “Correction. Fifteen, love.”
7. Tap **+ US** three times. You should hear “Our game. We lead one game to love. Change ends.”
8. Turn the screen off (power button) for 30 seconds, then say **“Win”**. Check whether it counted (see the limits below).
9. Force-close the app, reopen it, and check that the score is unchanged and **Undo** still works.

## What was tested (in this build environment)

* **33 engine tests** (pure Kotlin, no Android): 40–40 under advantage (deuce, AD, back to deuce) and golden point; 6–6 tiebreak to 7–5 and to 9–7 (win by two), with tiebreak serve order; sets needing a two-game lead; match end at 2–1, with points refused afterwards; undo across a set boundary and across match end; the match-tiebreak option; change of ends; score recovery after a restart, with undo history intact; fallback to the backup file when the save is damaged; voice parser accepting commands and rejecting chatter and every umpire phrase; duplicate voice results counting once; consecutive alert payloads distinct and exact (“30–15 points · 4–3 games · 1–1 sets”); every clip used in 60 random full matches existing, with matching text.
* **9 Robolectric tests** (Android framework on the JVM): the real `NotificationManager` gets three different notification IDs for three consecutive points; a score readout posts nothing; undo, new match, reset and match end each alert; alerts off posts nothing; voice duplicates through the controller; restart across a set boundary; and a UI smoke test that launches the app, taps the buttons and opens each screen.
* Android lint: 0 errors. The voice clips were checked with an offline Whisper transcription.

## Needs your phone or hardware to verify

* **Real speech recognition**: accuracy for your voice and accent, on-device versus Google recognizer, and the recognizer’s restart beeps on some phones.
* **Screen off**: the app runs a microphone foreground service with a wake lock, but some phones still cut the recognizer when the screen is off. **Courtside mode** (on by default) keeps the screen awake while listening. Menu › **Dim screen** lowers brightness to save battery. If the mic stops, the chip turns red, the phone vibrates, the umpire says “Microphone needs attention” and a notification is posted. Points are never dropped silently.
* **Bluetooth earbud or clip-on mic**: Settings › “Use Bluetooth headset mic” is experimental. Some phones then also play the umpire through the earbud.
* **Bluetooth speaker output** and audio ducking.
* **Fitbit delivery**: the phone side is tested. Whether the watch shows every alert depends on the Fitbit app and the watch.
* **Google sign-in**: the code is built in, but it needs your OAuth client ID and wasn’t exercised against Google here.

## Not built, and why

* **Voice cloning**: a real clone of your voice would need a cloud service or a large model the phone can’t run. “My voice” records the umpire lines in your own voice instead.
* **Cloud accounts or sync**: you asked for no backend, so Google sign-in is local only. Other phones can see the score through the local Wi-Fi scoreboard.
