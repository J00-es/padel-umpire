# Padel Umpire

A private Android app that acts as your courtside padel umpire. Leave the phone by the court, say “Cucu, our point” or “Cucu, their point” after each rally (or just say the new score), and a calm umpire calls the score in English or Spanish. Your Fitbit mirrors a notification after every score change. Everything you say is transcribed as text so you can review afterwards why you won or lost.

Everything runs on the phone. There is no cloud backend, no analytics and no paid service, and raw audio is never stored. The one exception is the **optional AI helper** (off by default): if you turn it on with your own Anthropic API key, the words after the wake word that the built-in parser can't read are sent to Claude as text (see below).

## Install

1. Copy `dist/PadelUmpire-debug.apk` to your Android phone (Android 8.0 or newer).
2. Open it and allow “Install unknown apps” for your file manager or browser when Android asks.
3. Open **Padel Umpire**. Allow the microphone when you tap **Start listening**. Allow notifications if you want Fitbit alerts.

For **PadelPop** (V3, the esports look, below), install `dist/PadelPopV3-debug.apk` the same way. It is a separate app, so it sits next to Padel Umpire and keeps its own matches and settings. (It replaces the earlier `PadelUmpireV3-debug.apk`: same app id, so it installs over it.)

### PadelPop on a Wear OS watch (Pixel Watch, Galaxy Watch…)

`dist/PadelPopWatch-debug.apk` is PadelPop for the watch. It works with **PadelPop 4** on the phone (`dist/PadelPop4-debug.apk`, the app that matches the website), which keeps the match while the watch shows the score and sends taps. Keep PadelPop 4 open on the phone while you play: the watch's taps score there. (Earlier watch builds paired with PadelPop V3 instead.)

* **Score from the wrist**: tap the top half for Blue, the bottom half for Red; press and hold to undo. Swipe up for the menu: who serves, undo, shot counting, teach me, this match.
* **The score on the wrist**: points, games, sets, a volt dot for the server and the box they serve from (L / R), deuce, tiebreak and other badges. In always-on mode the score stays on screen in white on black.
* **Always says if it is synced** (2.5): the rim and a word at the top are green (SYNCED) when the phone has this score, yellow while a tap travels, orange when it is late (it is then sent once more, and can't count twice) and red (NOT SYNCED) when the phone doesn't answer. The watch also checks the link every 10 seconds (30 with the screen dimmed). The phone's scoreboard shows the same: SYNCED or NO WATCH.
* **Buzzes**: a light tick when you tap, one firm buzz when the point counted on the phone, two for a game, a long pattern for a set and a longer one for the match, and four quick ones if the link is lost. Strong, normal or off under MATCH > Vibration.
* **Who has the watch?** Choose the player when you add players, or in Settings during a match. On an upright scoreboard their team is at the bottom, with each player on the side they play.
* **Shots and heart rate** (wear the watch on your racket arm): the watch counts every swing from its motion sensors, rates its power (0 to 100: how fast the wrist turned), and reads your heart rate. **Teach me** learns your own forehand, backhand, volley, bandeja, smash, lob and serve: pick a shot, play it at least 4 times, and once two shots are taught the watch names your shots. The phone shows it all per set under the match in Your matches ("From your watch"), with **Share watch data** to send the numbers to someone if you choose. Swings are statistics only: they never score a point.
* **Stays on screen for the whole match** (2.1): while a match is on, PadelPop is an ongoing activity, so the watch no longer drops back to the watch face mid-match; if you go to the watch face yourself, the PadelPop icon there brings it back in one tap.
* **Speaks your language**: the watch follows the phone app's language: English, Español or Català.
* Everything stays on the watch and the phone, over Bluetooth. No account, no internet, no Fitbit.

**Installing it** (once): a watch cannot install an app from a download link, so it is installed from a computer over Wi-Fi with Google's free `adb` tool:

1. On the watch: Settings > System > About > Versions, tap **Build number** 7 times. Then Settings > Developer options: turn on **ADB debugging** and **Wireless debugging** (watch and computer on the same Wi-Fi).
2. On the computer: install Android SDK Platform-Tools (developer.android.com/tools/releases/platform-tools) and download the watch app from https://gopadelpop.vercel.app/PadelPopWatch.apk (the same file as `dist/PadelPopWatch-debug.apk`).
3. On the watch, Wireless debugging > **Pair new device** shows an address and a 6-digit code. On the computer run `adb pair <address>` and type the code.
4. Then `adb connect <address shown on the Wireless debugging screen>` and `adb install PadelPopWatch.apk`.
5. Turn Wireless debugging off again (it uses battery). Open PadelPop on the watch, allow heart rate, and start a match in PadelPop 4 on the phone. The shots and heart rate show under the match's report ("From your watch").

The watch app has the same app id and signing key as PadelPop on the phone (`app.padelumpire.v3`, `app/debug.keystore`): Wear OS only lets an app talk to its own phone app. Built with `./gradlew :wear:assembleDebug`.

To build it yourself (needs JDK 17+ and the Android SDK), there are two apps in this project:

* `./gradlew :app:assembleClassicDebug` builds the original Padel Umpire (app id `app.padelumpire`).
* `./gradlew :app:assembleV3Debug` builds **PadelPop** (V3, app id `app.padelumpire.v3`), the esports redesign described below.

Both can be installed on the same phone at the same time. Tests: `./gradlew :engine:test :app:testClassicDebugUnitTest :app:testV3DebugUnitTest`. The shared UI tests in `app/src/test` are written against the classic screens and full calls, so the V3 test task runs only its own walk-through of the PadelPop screens (`V3ScreensTest`), which saves screenshots to `app/build/screens/pop_*.png`.

## Padel Analyzer (match video analysis)

`analyzer/` turns a video of a match, from one camera behind the court, into an analysed match: players and ball
followed and drawn on the video beside a top-down mini court, with shots, rallies, distances, speeds and heatmaps.
It runs on your own computer or on a free Google Colab GPU, with no paid service. It is separate from the apps:
nothing in the phone, watch or web app depends on it. See [`analyzer/README.md`](analyzer/README.md).

## PadelPop (V3, esports look)

PadelPop is the same umpire with a new face, built from the approved design in `design/padelpop/` (read `HANDOVER.md` there first). Voice commands, the clicker, screen-off listening, Fitbit alerts, the analysis, the Wi-Fi scoreboard, the AI helper and every settings screen work the same, because both apps share the engine and the controller. The app is labelled **PadelPop** on the phone. What it adds:

* **Intro.** An 8-bit card: “Los Dos Patatas Studios presents” with two pixel frenchies who pop in, hop and blink, over a short chiptune that the phone synthesises itself (no audio file, nothing downloaded). Then the PadelPop logo slams in and the ball bounces in from the right and lands on the P. Tap during the studio card to skip it; tap the logo to go on. With Android's “Remove animations” on, it opens straight on the logo.
* **Home.** Play match, Quick match (or Resume match when one is on), Matches, Player card, Settings, the mic and clicker status, and your player card with your record and last five results.
* **Add players.** Four names (left = revés, right = drive) with a character each, recent players to tap in, the format (1 set, best of 3, best of 5), advantage or golden point, and who serves first. Start opens the VS screen.
* **VS clash.** The two team slabs smash together, VS stamps, the four players pop up; then a 2 vs 2 head-to-head close-up with all four players turned towards the middle (the new three-quarter “turn” of the characters; the red team is mirrored), the match format in the middle and TAP TO PLAY. Tapping anywhere starts the match.
* **Scoreboard.** Giant points, tap a whole half to score, the serving side highlighted with “SERVING · NAME” and a SERVE LEFT / RIGHT pill, the call and the mic in the middle. The bottom panel stays hidden: swipe up from the bottom edge to show it, swipe down or tap the chevron to hide it. It holds only **QUIT GAME** (asks first, then saves the match to Your matches as unfinished and goes Home), **SETTINGS** and the hide chevron.
* **Undo and Edit score buttons** are always on the board (under it when the phone is upright, in the middle strip when sideways). Undo still also works by 3 clicker presses, the tap gesture you choose in Controls (double tap by default, long press, or a two-finger tap), or saying “undo”.
* **Edit score.** One screen with plus and minus for the points, the games of this set, every finished set (add or remove sets), who serves, and **Reset 0-0**. Save puts the match straight there, and the umpire reads the new score. Undo right after takes the whole edit back. Real points are kept where they still fit (going back keeps the points up to there; adding a missed point keeps everything before it), and only the missing part is filled in. A score that cannot happen (a set at 6-5, too many sets) is explained and not saved.
* **Who serves first?** Before the first point the board asks: tap the team, or with a clicker press once for Team A or twice for Team B.
* **Court theme.** The first app's scoreboard as a fifth theme: court green, Team A in yellow and Team B in sky blue, giant points, and the set, games, sets and finished sets in the middle.
* **In-game settings** (the paused screen): Resume match, Controls, Announcer, Match rules, New match (asks first: it ends this one), Your matches, Your card, and the live match on the right (teams, games, points, who serves and from where, how long it has been paused; tap it to resume). **Match rules** holds what used to be in the in-game menu: number of sets, switch server, one more set, reset to love all, share, why we won / lost, umpire volume, dim screen, record my voice, history, help, Google sign-in, Fitbit and all settings.
* **Announcer.** SHORT / FULL calls and six voices: **Arena** (new hype announcer, English and Spanish), **George**, **Emma**, **Álex**, **Dora** and **My voice** (record your own). Each card has a sample.
* **Controls.** Clicker, tap screen and voice, each with its own switch, all working at the same time. Voice: English or Spanish commands (“Score A”, “Point blue”, or just say the score), and a spoken score only counts when it is exactly one point from the current score.
* **Short calls** are the default in PadelPop: bare scores and Blue / Red (“Thirty, fifteen.”, “Game, Blue. Four three. Change ends.”, “Set, Blue. Six four.”). The classic app keeps the full calls. With Arena, one hype line plays on big moments (at most one; the biggest wins): opening strike, ace, hat trick, on fire, unstoppable, clean sweep, break, comeback, golden point, set point, match point, bagel, tiebreak, victory.

The 115 short-call clips for each calm voice and the full Arena pack (418 clips per language) are rendered on a computer with VoxCPM2 (`tools/render_hd_voice.py`) and bundled in the app, like the other voices. Nothing is generated or streamed per rally.

PadelPop has its own app id, so Google sign-in needs its own Android OAuth client: package `app.padelumpire.v3` with the same SHA-1. Finding and joining matches with other players online is not in PadelPop: it needs a server.

## How you score

**Just say it: “Team A scored”, “point Team B”, “undo”, “score”.** No wake word needed (new default).

To stay safe from chatter without a wake word, a point needs a team name or the word point / scored: “we won”, “ellos” or “nice one” never score. Score words such as “thirty fifteen”, “deuce” or “game Team A” (the way the umpire itself talks), and “ace” / “double fault”, only count after a wake word.

The wake word **“cucu”**, **“gamja”** or **“guma”** (also 쿠쿠, 꾸꾸, 감자, 구마) still works in front of anything and unlocks the free wording below. If chatter on your court ever scores, Settings › Voice commands › **Commands must start with cucu** brings back the strict mode.
The two sides are **Team A** (“we / us / our”, the phone owner's team) and **Team B** (“they / them / their”).

| You say | What happens |
|---|---|
| **“Cucu, our point”** (or “we scored”, “our score”, “we win”, “we got it”, “Team A”, “they missed” …) | Team A wins the rally |
| **“Cucu, their point”** (or “they scored”, “their score”, “they win”, “they got it”, “we lost”, “Team B” …) | Team B wins the rally |
| **“Cucu, forty fifteen”**, “Cucu, 40”, “Cucu, deuce”, “Cucu, advantage us”, “Cucu, game” | Say the new score: the umpire works out who won the rally |
| **“Cucu, score”**, “what set is it?”, “how many games?”, “who serves?”, “how long have we played?”, “stats”, “repeat” | Answers aloud. Changes nothing and sends no alert |
| **“Cucu, undo”** (“take it back”, “wrong”) | Removes the last rally, even one that ended a game, set or match |
| “Cucu, we serve” / “they serve” / “switch server” | Sets who is serving |
| “Cucu, start with Team B” / “change serve to start with Team B” / “Team B serves first” | Team B served the first game; every rally is kept |
| “Cucu, I'll speak English but say the scores in Spanish” / “umpire in Spanish” / “listen in English” / “everything in Spanish” | Sets the umpire's language and the language you give commands in, separately |
| “Cucu, our point, smash” / “their point, net” / “ace” / “double fault” | Scores, and the reason goes into the analysis |
| “Cucu, new match” then “Cucu, confirm”; “golden point rules”; “advantage rules”; “quiet”; “call every point”; “louder”; “softer”; “let”; “stop listening” | Match and umpire controls |

The full script, in English and Spanish, is in [COMMANDS.md](COMMANDS.md) and in the app under Menu › Voice commands.

* **Spoken scores are safe.** After a rally only two scores are possible. If what you say fits one, that team gets the point. If it fits both (“advantage” at deuce), the umpire asks whose point. If it fits neither (“cucu, 50”, or a two-point jump), it says “That doesn't match the score” and changes nothing.
* Say “cucu” on its own and the umpire answers “Listening” and waits about nine seconds for the command.
* Wake word not reacting? Settings › Voice commands › **Teach my wake word**: say it once and the app saves however your phone writes it. Many spellings are built in (cuckoo, cu cu, coco, kuku, gam ja, gooma, the Korean ones…), and a near miss one letter away (“cucoo”, “gamjah”) also wakes it, unless it is an ordinary word such as “cocoa” or “gamma”.
* The mic pauses while the umpire speaks, so its own calls are never heard as commands.
* If the same command arrives twice within 2.5 seconds (a duplicate result, an echo, or you repeating yourself), it counts once.
* **Tap a team's big score number** to give them the point: each half of the scoreboard is one big button (portrait and sideways). Two taps closer than a third of a second count once.
* The **+ TEAM A / + TEAM B** buttons, **Undo** and **Score** always work as a backup.
* Custom team names (for example Blue and Red) also work: “Blue scored”, “point Red”.

### Bluetooth clicker (no voice)

Pair a selfie / camera remote with the phone in Android's Bluetooth settings, open the app, and score with presses:

| Presses | What happens |
|---|---|
| 1 | Point Team A |
| 2 | Point Team B |
| 3 | Undo |
| 4, or hold for a second | Read the score aloud |

A short tick sounds for each press so you can count without looking, and the umpire calls the score as usual. Remotes that send two keys per press (volume up plus enter) count once, while quick presses of the same key always count separately. Bluetooth can deliver a press late, which used to split three quick presses into “two” and then “one”: now a press that comes within about half a second of a finished 1- or 2-press pattern joins it (the point just given is taken back quietly and the whole pattern counts). Only keys from the remote are used: the phone's own volume buttons work as normal. Settings › **Bluetooth clicker** has a live test line (press and see what arrived), a swap option (1 press = Team B) and the gap between presses. Key presses only reach the app while it is on screen, so while a clicker is connected the screen stays on and shows over the lock screen.

### Players on the court

Under **New match** (or by tapping a player on the score screen) enter the four players: left (revés) and right (drive) for each team. The score screen shows a court from above, Team A on the left: the server has a ball and walks to the half they serve from, the receiver is ringed, and a dashed line shows the serve. The app rotates servers inside each team; tap a player to rename them, mark “this player is serving now”, or swap sides with their partner. Menu › Hide the court turns it off.

### Share the score

**Share** (on the score screen, at match end, and in the menu) makes a picture of the score in the Cucu desk look: cream paper, Instrument Serif headline, every set, the current game, players, points won, service games held, longest run and minutes. The picture is made on the phone and handed to the Android share sheet (WhatsApp, Instagram, Photos…). Nothing is uploaded by the app.

### Serving

Choose who serves first under **New match**. The umpire says who serves before every game (“Team B to serve.”) and calls the **server's score first**, as umpires do. Wrong server? Say “Cucu, we serve” or “Cucu, switch server”; no points are lost. Settings can switch to “always Team A's score first”.

### Languages

Settings › **Language · Idioma**: English or Español for the screens. The umpire's voice (George/Emma in English, Álex/Dora in Spanish) and the language the microphone listens for follow it, or can be set on their own: for example you give commands in English and the umpire calls the scores in Spanish. You can also say it: “Cucu, I'll speak English but say the scores in Spanish”. Spanish calls follow Spanish padel usage: “Quince, nada”, “Iguales”, “Ventaja para el Equipo A”, “Juego para el Equipo B”, “Saca el Equipo A”.

### Sideways scoreboard

Turn the phone to landscape and the whole screen becomes a scoreboard readable from the back of the court: giant points for each team, games and sets in the middle, a ball marking the server, and a slim bar with + Team A, Undo, Listening, Score and + Team B.

### Do I need to follow points, games and sets?

No. Watch the **big number**: that’s the current game (0, 15, 30, 40, then the game). Points win games, games win sets (first to 6, two clear, tiebreak at 6–6), and sets win the match (best of three). The umpire announces games and sets when they change, and the smaller numbers show them.

Defaults: best of three, **classic advantage**, 7-point tiebreak at 6–6 (win by two). Under **New match** you can switch to golden point, one set, **best of 5 or 7**, or **open play** (keep playing sets until you start a new match), use a 10-point match tiebreak instead of a deciding set, and choose who serves first. Mid-match: Menu › **Number of sets**, or **One more set** (also “cucu, one more set” / “otro set”), which also reopens a finished match for another set.

## The announcer

* **George** and **Emma** (British English) and **Álex** and **Dora** (Spanish) are pre-rendered and bundled: 287 calls each. In **PadelPop** they are in studio quality (48 kHz), kept in the PadelPop flavor's own assets (`app/src/v3/assets/voice`), which replace the shared ones in that app only; the classic Padel Umpire keeps its original Kokoro clips (`app/src/main/assets/voice`). The studio clips are made once on a computer with the open VoxCPM2 model (Apache-2.0, free): each voice was designed from a short written description, then every line is spoken by copying that one reference clip (`tools/voice_refs`), so all of a voice's calls sound like the same person. Mastering is gentle (loudness matched to -12 LUFS, a light peak limiter, no hard compression), saved as 48 kHz Vorbis. Nothing is streamed and nothing is paid per rally. `tools/render_hd_voice.py` regenerates them (several hours on a CPU). Every clip was transcribed back with Whisper and the misread ones re-rendered; the Arena "Four all." (`s_all_4`) kept its earlier render because the studio model kept garbling it.
* Ordinary rallies get a short call (“Thirty, fifteen.”). The umpire also announces games, change of ends, tiebreaks, sets and the match. Saying “Cucu, score” gets “Thirty, fifteen. Team A leads four games to three. One set all.”
* Settings has **Hear announcer** and **Hear a game** previews. **Phone’s system voice** is the fallback (British locale), and it also speaks custom team names.
* **My voice**: Settings › Record my own voice. You record the umpire lines yourself, most-used first, and any line you skip uses the bundled voice (one set of recordings per language). This is your own recordings, not AI voice cloning (see “Not built” below).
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

## DJI Mic and other plugged-in mics

Plug the DJI Mic receiver (or any USB-C, USB or wired mic) into the phone and clip the transmitter on. It's used automatically (Settings › Voice commands › **Use a plugged-in mic**, on by default). The mic line under the score shows which mic is in use, for example “External mic: DJI MIC (USB)”. Plugging it in or out while listening switches over by itself.

* **Keep the umpire on the phone speaker** (on by default): a receiver can take the sound away from the speaker, so the umpire's clips stay on the phone. Turn it off to hear the umpire in headphones plugged into the receiver. The phone's system voice, used for custom team names, follows Android's own routing.
* If the line still says “Phone microphone” with the receiver plugged in, the phone isn't offering it as an input. Unplug it, plug it back in, and check that the receiver is on.

## Optional AI helper

Off by default. Settings › **AI helper**: turn it on and paste your own Anthropic API key (console.anthropic.com). When the umpire hears the wake word but the rest is not a command it knows (“cucu, let team B open the match and talk in Castilian”), it asks Claude to turn the words into the app's own commands, and runs them through the same safety checks as spoken commands (one point at most, duplicates ignored, new match still needs “confirm”).

* Only the words after the wake word and the current score are sent, as text. Never audio, never ordinary conversation (no wake word, no call), never the transcript.
* It uses Claude Haiku 5.5, the cheapest current model ($0.10 per million input tokens, $0.50 per million output). One call is under 1,000 tokens in and a few hundred out at most, about $0.0001 to $0.0002, so a thousand calls cost roughly 10 to 20 cents. It's billed to your Anthropic account, not to anyone else.
* The key is stored only on the phone, apart from the other settings. **Test the AI helper** checks it without changing the match.
* Without a connection or a key the umpire just says “Sorry, say that again” as before.

## Volume

The umpire's clips were re-rendered about 7 dB louder (compressed speech, same peak level). On top of that, Menu › **Umpire volume** (also in Settings) has:

* **Umpire loudness**, 25% to 400%. Above 100% the voice is boosted through Android's loudness enhancer, which limits peaks, so it gets louder without crackling. Default 200% (+6 dB) in the classic app. In PadelPop the default is 150% (+3 dB), and settings saved with the old 200% default move to 150% once, because the studio clips are already mastered loud.
* **Phone media volume**, the phone's own slider, and **Max it out** (phone at full, umpire at 300%, then reads the score so you can hear it).
* “Cucu, louder” raises the phone volume, and once that is at the top it raises the umpire's boost.

## Two-minute courtside test

1. Connect your Bluetooth speaker if you’re using one. Open the app and tap **Start listening**. The chip should turn green and read “Listening”.
2. Say **“Team A scored”**. You should hear “Fifteen, love.” and see 15–0. If alerts are on, the watch buzzes. Look at the “Heard:” line: if “cucu” was written differently, add that spelling in Settings.
3. Say **“Cucu, our point”** again right away. It is ignored as a duplicate. After a few seconds, say **“Cucu, they scored”**. You should hear “Fifteen all.”
4. Say “we won that one, great shot” and “thirty fifteen” without cucu. The score doesn’t change.
5. Say **“Cucu, thirty fifteen”**. Team A gets the point. Then say **“Cucu, 50”**: “That doesn't match the score.”
6. Say **“Cucu, score”**, then **“Cucu, who serves?”**. You get answers and no watch buzz.
7. Say **“Cucu, undo”**. You hear “Correction. Fifteen all …”
8. Turn the phone sideways and check you can read the score from across the court.
9. Tap **+ Team A** until the game ends. You should hear “Game, Team A. Team A leads one game to love. Change ends. Team B to serve.”
10. Turn the screen off (power button) for 30 seconds, then say **“Cucu, our point”**. Check whether it counted (see the limits below).
11. Force-close the app, reopen it, and check that the score is unchanged and **Undo** still works.

## What was tested (in this build environment)

* **PadelPop build**: both flavors build (`assembleV3Debug`, `assembleClassicDebug`); the V3 APK is labelled “PadelPop”, and the classic APK is unchanged (“Padel Umpire”, full calls, no Arena voice). 81 engine tests (new: the short calls in English and Spanish, every short and hype clip id existing, the hype priorities, “point blue / red” and the other Blue / Red commands, a bare “red” never scoring), 25 classic Robolectric tests and 2 PadelPop walk-throughs pass; lint has 0 errors in both flavors. The walk-through drives the real app on an 844 x 390 landscape phone, as in the design: intro studio card and logo, Home, Add players, VS wide shot and close-up, scoreboard (a tap scores, a double tap undoes), the panel (only Quit game, Settings, hide), the quit confirm, Settings, Announcer (picking Arena), Controls (picking long press), Match rules, then Quit for real (saved as unfinished, back Home); and Home, scoreboard, panel and Controls held upright. Every short-call and Arena clip was rendered and checked present and at full level. Not checked here: the chiptune and all the animations playing in real time (tests hold them at fixed moments), the real swipe, long-press and two-finger gestures on glass, how the Arena voice sounds (listen to it on the phone), and voice commands with a live microphone.
* **V3 build**: both flavors build (`assembleV3Debug`, `assembleClassicDebug`); the V3 APK is app id `app.padelumpire.v3`, label “Padel Umpire V3”, and the classic APK is still `app.padelumpire`, “Padel Umpire”. Classic is unchanged: 73 engine tests and 25 classic Robolectric tests pass, and lint has 0 errors in both flavors. Two V3 Robolectric tests (`app/src/testV3/…/V3ScreensTest.kt`) drive the real V3 screens and save screenshots: the portrait scoreboard (tapping Team A's panel scores; the controls stay hidden until the swipe-up action, then Undo works), the landscape scoreboard (tapping Team B's panel scores), the player card, and Your matches with a finished WIN card and a LIVE card. Fixed while checking those screens: in portrait the notched top bar covered the set scores in the corners (it is now compact there), and the control bar ran off the side of the screen with Menu out of sight (it now wraps onto extra rows, and the scoreboard makes room for it). The V3 animations (background pulse, characters) are switched off in tests; on a phone they run as designed. Not checked here: the real swipe gesture (the test uses its accessibility action), the player card's text fields and sharing, and how the animations look and feel on a device.
* **This build**: 73 engine tests and 25 Robolectric tests pass, lint has 0 errors. New: the clicker decoder (1/2/3/4 presses, two keys per press, auto-repeat, long hold, swap); best of 7 and open play; one more set reopening a finished match; serve rotation inside each team, “this player serves now” and swapping sides; old saved matches without players still loading; no-wake-word mode (plain team commands score, chatter, “we won”, score words, “ace” and umpire phrases do not, cucu still unlocks everything); clicker key events through the real Activity, ignored when they come from the phone itself; the court with names, server and receiver; the share picture in English (live) and Spanish (finished) and the share intent through the file provider; volume and clicker settings; number-of-sets dialog; player names from New match.
* **58 engine tests** (pure Kotlin, no Android): 40–40 under advantage (deuce, AD, back to deuce) and golden point; 6–6 tiebreak to 7–5 and to 9–7 (win by two), with tiebreak serve order; match end at 2–1, with points refused afterwards; undo across a set boundary and across match end; restart recovery with undo history; damaged-save fallback; duplicate voice results counting once; consecutive alert payloads distinct and exact; every clip used in 60 random matches per language existing with matching text. New: the wake word is required and its recognizer spellings work; about 60 ways of awarding a point in English and Spanish; mixed or negated wording is refused; ordinary talk and every umpire phrase in both languages never score; spoken scores (one rally only, server-first order, deuce, advantage, ambiguity, tiebreak numbers, game/set/match calls, “50” rejected); every example in the in-app command guide is understood; Spanish calls and alerts; server announcements; set-server and rule changes keeping every rally. New: cucu/gamja/guma and the Korean wake words, near misses, Hangul kept by the normaliser; “start with team B” and other first-server wording; separate voice and listening languages from one sentence; the AI helper's answer parser (one point at most, junk ignored).
* **19 Robolectric tests** (Android framework on the JVM): the real `NotificationManager` gets a different notification ID for each consecutive point; score, server and set questions post nothing; undo, new match, reset and match end each alert; alerts off posts nothing; duplicates through the controller; restart across a set boundary; “cucu” alone then a command; spoken scores end to end; server, rules, quiet mode, new match with confirmation and stop listening by voice; a full Spanish sequence; “start with team B” and English commands with Spanish calls by voice; the AI helper used only when turned on, a “none” answer or a failure changing nothing, and the request shape; a plugged-in USB receiver chosen over the phone and wired mics; and UI tests for the portrait screens, the landscape scoreboard and the Spanish screens.
* Android lint: 0 errors. A sample of clips from all four voices was transcribed with an offline Whisper model. English and Spanish sentences came back correct; a few very short Spanish clips (such as “Diez, cero.”) were transcribed poorly by that model, so listen to those on the phone.

## Needs your phone or hardware to verify

* **Real speech recognition**: accuracy for your voice and accent, **how your phone spells “cucu”, “gamja” and “guma”** (the parser was tested on text, not on live audio; use Teach my wake word), the DJI Mic receiver on your phone (detection was tested with a simulated USB device), the AI helper against the live API with your key (the request was built and checked here, but no call was made), English commands while the mic is set to Spanish and the other way round, on-device versus Google recognizer, and the recognizer’s restart beeps on some phones.
* **Screen off**: the app runs a microphone foreground service with a wake lock, but some phones still cut the recognizer when the screen is off. **Courtside mode** (on by default) keeps the screen awake while listening. Menu › **Dim screen** lowers brightness to save battery. If the mic stops, the chip turns red, the phone vibrates, the umpire says “Microphone needs attention” and a notification is posted. Points are never dropped silently.
* **Bluetooth earbud or clip-on mic**: Settings › “Use Bluetooth headset mic” is experimental. Some phones then also play the umpire through the earbud.
* **Bluetooth speaker output** and audio ducking.
* **Fitbit delivery**: the phone side is tested. Whether the watch shows every alert depends on the Fitbit app and the watch.
* **Google sign-in**: the code is built in, but it needs your OAuth client ID and wasn’t exercised against Google here.

## Fonts

The share picture uses DM Sans and Instrument Serif, V3 uses Rubik, and the PadelPop intro uses Press Start 2P, all under the SIL Open Font License 1.1 (see `licenses/`).

## Not built, and why

* **Voice cloning**: a real clone of your voice would need a cloud service or a large model the phone can’t run. “My voice” records the umpire lines in your own voice instead.
* **Cloud accounts or sync**: you asked for no backend, so Google sign-in is local only. Other phones can see the score through the local Wi-Fi scoreboard.
