# PadelPop V3: design handover

This folder holds the approved design for **PadelPop**, the V3 redesign of Padel Umpire. Build it into the existing `v3` product flavor on branch `v3-esports`. The `classic` flavor (app id `app.padelumpire`) must stay exactly as it is. V3 keeps every capability of the current app: the scoring engine, voice in and out, clicker, serve tracking, history and sharing.

Live design canvas (Lily's account): https://claude.ai/artifact/5A2E7o4MeSBJymhJcnWgex
Voice script doc: https://claude.ai/artifact/6ehjXN2j6CCDGPKqBimGyj

The `*.dc.html` files here are the source of truth for layout, colours, copy and animation timings. Open any of them in a browser to read the markup. They are HTML mockups, not code to embed: rebuild each one natively in Jetpack Compose. Image paths such as `assets/...` are relative to this folder.

## 1. App identity

- App name: **PadelPop** (v3 flavor label). Studio name: **Los Dos Patatas Studios**.
- Logo: `assets/padelpop-logo.png` (full logo), `assets/padelpop-icon-noball.png` (the P tile with the ball removed, used for the intro animation), `assets/padelpop-ball.png` (ball sprite, placed exactly on the P's ball position), `assets/padelpop-wordmark.png`.
- In the logo layout at 844x390: the tile is 128x127 at (0,0) inside a 678x127 box centred on screen, the wordmark is 544x91 at (134,15), and the ball (44x44) sits at (71,12). Scale everything proportionally on real screens.
- Colours: background `#0B0A16`; blue team `#2F8BFF`; red team `#FF3550`; purple `#6A2BEF` / `#4B35F0`; volt green `#7BE33D` (primary buttons, text `#0E2A05`); logo yellow `#E6FF1A`; muted text `#B9B2DA`; panels `#241C45` / `#17142A`.
- Screen background gradient (112deg): `#1F6BFF 0%, #4B35F0 30%, #6A2BEF 44%, #1A0E2E 52%, #5A0F1E 68%, #C3142C 100%`, plus a soft diagonal light beam.
- Fonts: Rubik Black Italic for headings, buttons and numbers (already in `res/font`); Press Start 2P for the studio intro only (OFL, add it to `res/font`).
- Landscape-first, matching the current scoreboard. Each frame is 844x390 except Controls, which is a 390x844 portrait sheet.

## 2. Flow

Intro (studio card, then logo) → Home → Add players → VS intro → Scoreboard. While playing: swipe up → panel (Quit game / Settings / hide) → Settings (Resume, Controls, Announcer, Match rules, New match, Your matches, Your card).

## 3. Screens

### 3.1 Intro: `IntroPop.dc.html`
Total length is about 6.5 s. A tap on the logo screen goes to Home. Add a skip on tap during the studio card.

**Studio card (8-bit, canvas)**, 0 to 4.5 s. It is drawn at 422x195 and scaled 2x with nearest-neighbour filtering. Sprites and timings are in the `LDDP` script inside the file: copy the pixel grids exactly.
- 0 to 0.4 s: fade up from black.
- 0.5 s: "- Los Dos Patatas Studios -" steps in through `#000` → `#555` → `#aaa` → `#fff` over 0.3 s. Press Start 2P, 8px at canvas scale.
- 1.1 s and 1.4 s: two pixel French bulldogs rise from behind the title line (outBack easing, 0.35 s each). Tan "Rubia" has a green harness and her tongue out; black "Negra" has a pink harness. Each gets a short square-wave jump blip.
- 1.9 s: "Presents" steps in with a 4-note chiptune jingle (C, E, G, C plus a held note).
- 3.2 s: both dogs do a quick double hop.
- 4.0 to 4.5 s: fade to black.

**Logo**, from 4.5 s.
- The tile pops in (scale 0.3 → 1.1 → 1, slight rotation) and the wordmark slams in (scale 2.4 → 0.94 → 1), with a white flash at 70% opacity.
- 4.95 s: the ball enters from the right edge, spinning (-900deg), and bounces 3 times with decreasing height (190, 95, 38, 9 px) along the top of the wordmark. It lands on the P at 6.25 s.
- On landing: the tile squashes (scale 1.08 x 0.9), a yellow ring pulses out, and a "ding" plays (988 / 1319 / 1976 Hz square blips).
- 6.9 s: "TAP TO START" fades in and pulses.
- There are no tags under the logo.
- Sound: synthesize the chiptune in-app (`AudioTrack` with square and triangle waves) or pre-render it to a short OGG. The exact notes are in the `schedule()` function.

### 3.2 Home: `HomePop.dc.html`
- Left column: logo; PLAY MATCH (big volt button, "Add players, then go"); QUICK MATCH; three tiles (MATCHES, PLAYER CARD, SETTINGS); and status chips for the mic and the clicker.
- Right side: the player card (avatar, name, level, record, last 5 results).

### 3.3 Add players: `AddPlayers.dc.html`
- Four name inputs; avatars come from a hash of each name.
- Format chips: number of sets, advantage or golden point, who serves first.
- Recent players list.
- START goes to the VS intro (`VsClash`, not the old `VsIntro`).

### 3.4 VS intro: `VsClash.dc.html`
- **0 to 0.7 s, clash:** the blue slab slides in from the left and the red slab from the right (0.55 s) and they collide in the middle.
- **0.7 s:** screen shake (0.45 s), white impact flash, shockwave ring and 6 spark streaks.
- **0.95 s:** "VS" stamps into the seam.
- **1.15 to 1.3 s:** both teams pop in from their sides; format text at the top; team names at the bottom.
- **2.4 s, head-to-head close-up (GeoGuessr style):** the wide shot zooms to 1.7x and fades out. The close-up fades in on a dark purple radial background with sweeping light beams and blue/red side tints.
  - Each team's lead player slides in big (400px, cropped at the screen edge), with their partner (320px, darker, slightly higher) a beat later at 2.7 s. That makes 2 vs 2.
  - All four players are turned toward the centre in a three-quarter view. The right team is mirrored.
  - After landing, everyone slowly pushes toward the centre (translate 26px, scale 1.06 over 4 s).
  - Centre text: "MATCH FORMAT / BEST OF 3 / ADVANTAGE · <server> SERVES".
  - 3.2 s: names come up. 3.6 s: TAP TO PLAY appears and opens the scoreboard.

### 3.5 Scoreboard: `ScorePop.dc.html`
The layout comes from `VersusFinal` and is already in the `v3-esports` code as `VersusScoreScreen`:
- giant scores you can read from far away
- tap the whole left or right half to score
- serving side highlighted, with a SERVE LEFT / RIGHT marker
- call and mic status in the centre

**Change from the current v3 code: declutter the bottom panel.**
- The panel stays hidden. Swipe up from the bottom edge to show it; swipe down or tap the chevron to hide it.
- It holds only three items: **QUIT GAME** (red), **SETTINGS** (gear), and a **hide** chevron.
- Remove UNDO, SCORE, SWITCH SERVER, voice and clicker toggles, lock, share and menu from the panel. Undo stays available through the clicker (3 presses), tap mode (double tap / long press / two fingers) and voice ("undo").
- QUIT GAME opens a confirm dialog: "QUIT GAME?" / "Are you sure? The match stops at <games> in set <n> and is saved to Your matches as unfinished." Buttons: **KEEP PLAYING** (volt) and **YES, QUIT** (red outline, goes to Home). Save the match as unfinished.

### 3.6 In-game settings: `SettingsPop.dc.html`
- Same look as Home.
- Left: logo with a "PAUSED" tag; a big **RESUME MATCH** button; a 3x2 grid of tiles: CONTROLS (clicker · tap · voice), ANNOUNCER (shows the current voice), MATCH RULES, NEW MATCH (ends this one, so confirm), YOUR MATCHES, YOUR CARD.
- Right: a live match card with both teams, games, points, who serves and from which side, and the paused time. Tapping it resumes.
- Settings from the old in-game menu that are no longer on a tile (volume, sets, switch server, lock taps, share, reset) go under Match rules or Controls.

### 3.7 Announcer picker: `AnnouncerPop.dc.html`
- Six voice cards: **ARENA** (hype, EN + ES), **GEORGE**, **EMMA**, **ÁLEX**, **DORA**, **MY VOICE** (record your own clips).
- Each card has a sample line and a SAMPLE button (RECORD on My voice).
- The selected card has a `#E6FF1A` border and a "SELECTED" tag.
- A SHORT / FULL switch at the top sets the call style.

### 3.8 Controls: `Controls.dc.html`
Three input methods, each with its own on/off toggle. They all work at the same time.
- **Clicker:** 1 press = blue point, 2 = red point, 3 = undo, hold = read the score. Presses within 0.4 s count as one group.
- **Tap screen:** left half = blue, right half = red. Undo is configurable: **double tap** (default; note that it delays single taps by about 0.3 s), **long press**, or **two-finger tap** (both instant).
- **Voice:** English or Spanish.
  - Give a point: "Score A/B", "Point blue/red" (ES "Punto A/B", "Punto azul/rojo").
  - Or say the score: "Fifteen, love", "Thirty all", "Deuce", "Advantage A", "Game blue" (ES "Quince, cero", "Treinta iguales", "Iguales", "Ventaja A", "Juego azul").
  - Fix it: "Undo" / "What's the score?" (ES "Deshacer" / "¿Cómo vamos?").
  - **Validation:** a spoken score is accepted only if it is exactly one point away from the current score, and that decides which team gets the point. Anything else gets the reply "That doesn't match the score" ("No cuadra con el marcador") and changes nothing. The current app already does this, so keep it.
- The announcer choice is repeated at the bottom of this sheet.

### 3.9 Player card and matches: `ProfileFinal.dc.html`, `GamesFinal.dc.html`
These are already built in the v3 code (`PlayerCardScreen`, `MatchesScreen`). Restyle them to match.

## 4. Characters: `AvatarFlat.dc.html`
Flat geometric characters, already built in the v3 code as `FlatAvatar.kt`.
- **Animation:** idle bob, head tilt, blink and racket swing.
- **Options:** skin, hair, kit and hairstyle (short / bun / curly / cap).
- **New `turn` parameter (0 to 1) for the VS close-up, three-quarter view:**
  - face features shift `4.5 * turn` units toward the facing side
  - far eye width is `2.3 - 0.35 * turn`, far cheek radius is `3.2 - 0.6 * turn`
  - an ear (skinDark ellipse at 30.5, 48) shows at the back of the head
  - hair and cap do **not** move
  - mirror the whole figure for the right-hand team

## 5. Announcer voice
- **Short calls are the default.** Use team names Blue and Red. Drop the serve and games bookkeeping; keep "Change ends". The full word-count table is in the voice script doc.
- **Arena** is a new fifth voice pack. Render it with Kokoro (the deepest male voice, pitch lowered, short arena reverb, heavy compression), following the existing `tools/render_voice.py` pipeline. (Since replaced: every voice, Arena included, is now rendered with VoxCPM2 by `tools/render_hd_voice.py`.)
- **Arena hype lines.** These are original lines; do not use any game's announcer lines. Say at most one per moment, and the biggest moment wins:

| Moment | EN | ES |
| --- | --- | --- |
| First point of the match | OPENING STRIKE! | ¡PRIMER GOLPE! |
| Ace | ACE! | ¡ACE! |
| 3 points in a row | HAT TRICK! | ¡TRIPLETE! |
| 5 points in a row | ON FIRE! | ¡EN LLAMAS! |
| 8 points in a row | UNSTOPPABLE! | ¡IMPARABLE! |
| Game to love | CLEAN SWEEP! | ¡JUEGO EN BLANCO! |
| Break of serve | BREAK! | ¡ROTURA! |
| Game won from 0-40 down | COMEBACK! | ¡REMONTADA! |
| Golden point | GOLDEN POINT! NEXT POINT WINS! | ¡PUNTO DE ORO! ¡EL QUE GANE, SE LLEVA EL JUEGO! |
| Set point | SET POINT! | ¡BOLA DE SET! |
| Match point | MATCH POINT! | ¡BOLA DE PARTIDO! |
| Set won 6-0 | BAGEL! | ¡ROSCO! |
| Tiebreak starts | TIEBREAK! SHOWDOWN! | ¡TIE-BREAK! ¡AL LÍMITE! |
| Match won | VICTORY, BLUE! | ¡VICTORIA AZUL! |

## 6. Build notes
- Work on branch `v3-esports`, flavor `v3`. Rename the v3 label to "PadelPop". Never change `classic`.
- Respect reduced motion: skip to the end state of every animation.
- Build `:app:assembleV3Debug` and `:app:assembleClassicDebug`, and run `:engine:test :app:testClassicDebugUnitTest`.
- Copy the APK to `dist/PadelPopV3-debug.apk` and update the README.

## 7. Update, 12 Dec 2026: readable scoreboard themes

Players said the scoreboard is hard to read from the court. This update **replaces the scoreboard's look**. Everything else on the scoreboard stays as built:
- whole-half tap to score
- the swipe-up panel with Quit / Settings / hide
- voice, clicker and calls

Files:
- `ScoreReadable.dc.html` (landscape, 844x390)
- `ScoreReadableTall.dc.html` (portrait, 390x844)
- `ThemePicker.dc.html` (the picker)
- `SettingsPop.dc.html` and `Controls.dc.html` (where the picker is opened from)

The `renderVals()` in each file holds the exact colours for all four themes.

### 7.1 Rules for every theme
- **Points font:** Barlow Condensed (OFL, add the 800 and 900 weights to `res/font`), upright, with tabular figures (every digit the same width). No italics, glows, gradients or shadows behind numbers.
- **Points size:** weight 900, about 72% of panel height. In the 844x390 design that is 280sp with line-height 0.76; the point number must never touch the panel edges, so test "AD". Points are centred in each team's half.
- **Team colours:** blue `#3D8BFF`-ish and orange (not red), so people with colour blindness can tell the sides apart.
- **Team name:** top-left of each half, 30sp, in the team colour (white on Clash).
- **Games and sets live in a slim centre strip, not a floating box.**
  - Landscape: a 150px vertical strip between the halves.
  - Portrait: a 96px horizontal strip between the stacked halves.
  - The strip background is a slightly darker shade of the theme. Order: "SET n" label, then GAMES (92sp landscape / 72sp portrait, one number per team, each with a 4px underline in that team's colour), then SETS (48sp / 42sp, softer colour).
  - Labels are 13 to 15sp, letter-spaced, in the muted colour.
- **Serving side:**
  - The serving team's whole half gets a 6px frame in the theme's serve colour.
  - Bottom-left of that half shows a pill: ball icon + "KIM SERVES", 25sp, with a gentle pulse (opacity 1 to 0.75, 1.6s; none with reduced motion).
  - Bottom-right shows a small "FROM" over a big "RIGHT"/"LEFT" (34sp), plus a court diagram: two service boxes (24x44 each) with the active one filled in.
  - Cut the server's name to about 8 characters so the row never overflows.
- **Portrait:** blue team on top, strip in the middle, red team below, each half the same height. Rotating the phone switches between the two layouts.

### 7.2 The four themes

| Theme | Use | Background / panels | Numbers | Serve colour | Centre strip |
| --- | --- | --- | --- | --- | --- |
| **MIDNIGHT** (default) | Indoors, under lights, from far away | `#000000` / `#111111`, team stripe on top | `#FFFFFF` | volt `#D4FF00` (pill text black) | `#070707`, games `#E6E6E6`, sets `#A8A8A8` |
| **SUNLIGHT** | Outdoor courts in direct sun | `#FFFFFF` / `#F1F3F6` | `#000000` | black (pill text white) | `#E4E7EC`, games `#1A1A1A`, sets `#555555` |
| **CLASH** | Team identity at a glance | solid `#1452E6` and `#D9480F` halves | `#FFFFFF` | white (pill text `#0B0A16`) | `#0E0D1C`, games white, sets `#C9CCE0` |
| **ARCADE** | Fun LED-board look | `#050505` / `#0C0C0C` | team colour: cyan `#00C8FF` and amber `#FFB000` | white | `#050505`, games `#D8D8D8`, sets `#8A8A8A` |

Team accent colours per theme:
- Midnight: `#3D8BFF` / `#FF8A1F`
- Sunlight: `#0047FF` / `#E25300`
- Clash: the panel colours
- Arcade: cyan / amber

### 7.3 Choosing a theme
- You can reach the picker from two places:
  - the in-game Settings **THEME** tile (it replaced YOUR CARD, which stays on Home; the sub-label shows the current theme)
  - Home › Settings › Controls › **Scoreboard theme** row
- **Picker:**
  - The four themes are shown as live thumbnails with names. The selected one gets a `#E6FF1A` border and an "ON" tag.
  - Below them is a large live preview with a one-line "best for" text.
  - "TRY: RED SERVES" and "TRY: FROM LEFT" buttons flip the preview.
- **Auto toggle:** uses the light sensor (`Sensor.TYPE_LIGHT`) and switches to SUNLIGHT above about 10,000 lux, back to MIDNIGHT below about 5,000 lux. Leave a gap between the two levels so it doesn't flicker, and wait about 3 s before switching.
- **Saving:** keep the choice in settings (`scoreTheme` = midnight | sunlight | clash | arcade, plus `scoreThemeAuto`). It applies immediately, also mid-match. Default is MIDNIGHT.
- **Classic flavor:** unchanged.

### 7.4 Done when
Build, tests and screenshots of each theme in landscape and portrait, including an "AD" score and each team serving from each side.
