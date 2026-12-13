# Padel Analyzer

Turns a video of a padel match into an analysed match: the four players and the ball are followed, drawn on the
video next to a top-down mini court, and counted into shots, rallies, distances, speeds and heatmaps.

It is the padel version of a tennis analyzer such as
[tennis-analyzer-YOLOv8](https://github.com/BimsaraS99/tennis-analyzer-YOLOv8) (players, ball, court, 2D map side by
side), built for how padel is played and filmed: four players, glass walls, a small fast ball, one fixed camera
behind the court.

**It costs nothing to run.** Everything is open source and runs on your own computer, or on a free Google Colab
GPU. There is no account, no paid API and no cloud service of ours. Your video never leaves the machine that
analyses it.

## What you get

In the output folder:

| File | What it is |
|---|---|
| `analysis.mp4` | Your video with the players (name, skeleton, floor ring), the ball and its trail, the court lines, and beside it the mini court with live distance and shot counts. Original sound kept. |
| `report.html` | One page: shots, rallies, and per player the heatmap, distance, speeds, shots, and share of time at the net, mid court and back. Opens in any browser, works offline. |
| `stats.json` | The same numbers plus every rally and event, for other programs. |
| `tracks.csv` | Every frame: ball position, and each player's position on the court in metres. |
| `events.csv` | Every shot (who, where, estimated speed), floor bounce and wall rebound. |
| `calibration.jpg` | The court as the analyzer found it, to check by eye. |

## The video it needs

The better the view, the better the numbers, but it is built for real club footage, not only a perfect set-up.

| Your video | What to expect |
|---|---|
| Camera behind a back wall, high, whole court in view (club camera, phone on a tripod) | Best results. The court is found by itself. |
| Camera off-centre, in a corner, or low | Works. If the court is not found by itself, mark it once by hand (below); any angle is fine as long as most of the floor is visible. From a low camera the far players and the ball are hidden more often, and far positions are less exact. |
| Camera that shakes (phone clipped to the fence, a wobbly tripod) | Works. Every frame is lined up with the first one before analysis, and the output video comes out steady. |
| Part of the court cut off | Works for what is visible. Mark the court by hand with the points you can see. |
| Dim light, 720p, heavy compression | Players and court hold up. The ball is found less often. |
| Hand-held and panning, TV edits with cuts and replays, fisheye action cameras | Not supported. The analyzer warns when it cannot follow the camera. |

1080p is best; 4K is read and scaled down. 25 fps works; 50 or 60 fps follows fast balls better.

## Run it free on Google Colab (nothing to install)

Open
[`notebooks/PadelAnalyzer_Colab.ipynb`](https://colab.research.google.com/github/j00-es/padel-umpire/blob/main/analyzer/notebooks/PadelAnalyzer_Colab.ipynb)
in Colab, choose the free T4 GPU, run the cells, upload the video, download the results.

## Run it on your computer

Needs Python 3.10 or newer. `ffmpeg` is optional (smaller, sharper video and the sound; without it the video is
still written, silent).

```bash
cd analyzer
```

```bash
pip install -r requirements.txt
```

```bash
python -m padel_analyzer match.mp4
```

Results land in `match_analysis/` next to the video. Useful options:

```bash
python -m padel_analyzer match.mp4 --names "Ana,Bea,Carla,Dani" --quality fast --start 60 --end 600
```

| Option | Meaning |
|---|---|
| `--quality fast` | Looks for the players every third frame, at a smaller size. For a laptop without a GPU. |
| `--quality high` | Default. Players every second frame; the ball always every frame. |
| `--quality max` | A bigger player model on every frame. For a GPU. |
| `--names` | Near-left, near-right, far-left, far-right as seen at the start. |
| `--start`, `--end` | Seconds. Analyse only part of the video. |
| `--no-video` | Numbers and report only (quicker). |
| `--check-court` | Only find the court and save `calibration.jpg`. |
| `--corners` | Court points marked by hand (below). |
| `--no-stabilize` | Skip the camera-shake correction. |

### If the court is not found, or the angle is unusual

The court is found automatically from its colour and lines. On an unusual court, with strong reflections or from
an odd angle, the analyzer stops and says so instead of guessing. Then open `tools/calibrate.html` in a browser
(one file, nothing is uploaded), load the video, and mark four or more court points: floor corners, where a service
line meets a wall, the two T points, under the net. Mark only what you can see; the page draws the whole court
over your picture so you can check it. Pass the text it gives you:

```bash
python -m padel_analyzer match.mp4 --corners "nl:223,947;nr:1703,945;tn:960,787;fl:579,315;fr:1341,312"
```

Always look at `calibration.jpg` in the output folder once: the yellow lines should sit on the court's lines.

## How it works

0. **Steady picture.** Fixed points of the first frame are followed into every frame, and each frame is shifted
   and turned back onto the first. A shaking camera then looks fixed to the later steps.
1. **Court.** The median of 25 frames spread over the video is the court without players. The floor is found by
   its colour, then a model of a real court (20 m x 10 m, service lines 6.95 m from the net) is fitted to the
   floor's edge and the painted lines. That gives one mapping between picture and court for the whole video.
2. **Players.** A YOLO11 pose model (Ultralytics) runs on two windows cut from the picture, the near half and the
   far half, each enlarged, so the far players are as large as the near ones. Feet are mapped to the court; people
   off the court are dropped. Players never cross the net, so each side's two players are followed by position and
   shirt colour.
3. **Ball.** With a fixed camera the ball is one of the few small things that move. Small blobs that differ from
   both the frame before and the frame after are candidates. A tiny network (1.1 MB, trained for this project)
   looks at a 32 pixel window round each candidate in three frames and scores it. A tracker joins the candidates
   that move like a ball into one path and fills short holes.
4. **Events.** A sharp turn of the ball next to a player is a shot by that player; a turn on the floor away from
   the players is a bounce; rallies are shots that follow each other.
5. **Mini court.** Players are placed by their feet. One camera cannot tell how high the ball is, so the ball is
   placed where it is known (at the hitter, at a bounce) and drawn straight in between.

## How good is it

Measured with `tools/evaluate.py` on [PadelTracker100](https://zenodo.org/records/14653706) (two professional
matches, every frame labelled by hand), on a stretch of video the ball model never saw in training:

| What | Result |
|---|---|
| Ball found, within 30 px of the hand label | 93% of labelled frames |
| Ball position error | 3 px median, 11 px for 9 in 10 |
| Ball marks that match a label | 84% (see note) |
| Players found | 97% |
| Player foot position error | 0.12 m median, 0.27 m for 9 in 10 |
| Shots detected (2 minutes, 76 labelled shots) | 96% found, 91% of detections correct |

Note: most ball marks without a matching label fall in frames where the labellers marked no ball. Of eight such
frames checked by eye, seven showed a real ball, so the true figure is higher than 84%.

The same minute of video, deliberately degraded to imitate a rough recording:

| Video | Court | Ball found | Players tracked |
|---|---|---|---|
| Camera shaking up to 32 px | found automatically, shake corrected in 99% of frames | 93% | 96 to 100% |
| Tilted and off-centre view, dimmed, 720p | found automatically | 90% | 97 to 100% |

What that means in practice, and the limits:

* The numbers come from professional broadcast footage of one arena. A club court filmed with a phone will differ:
  expect the players and court to hold up well and the ball to be found less often, mostly in poor light or at
  25 fps.
* Shot speed is an estimate (ground distance between hitter and next contact, over time). It is good for comparing
  shots and players, not a radar reading.
* Partners who cross right behind one another can swap names for the rest of the video.
* It does not keep the score. Use the Padel Umpire / PadelPop apps in this repository for that.

## Speed

| Machine | `high` | `fast` |
|---|---|---|
| Laptop-class processor, 4 cores, no GPU | about 6 to 7 frames/s (a 60 s clip takes 4 to 5 minutes) | about 8 frames/s |
| Free Colab T4 GPU | not measured yet; expect several times faster | not measured yet |

## Improving the ball model with your own footage

`tools/build_ball_dataset.py` and `tools/train_ball.py` retrain the ball model on any video with ball labels in
COCO format (PadelTracker100's format). Training takes minutes on a laptop processor; no GPU is needed.

## Tests

```bash
python -m pytest -q tests
```

## Licences and credits

* Player detection uses [Ultralytics YOLO11](https://github.com/ultralytics/ultralytics) (AGPL-3.0); its weights
  are downloaded on first run. AGPL is free for personal and open-source use; a closed commercial product needs
  an Ultralytics licence.
* The ball model was trained on **PadelTracker100** (Bada-Nerín et al., 2025, CC BY 4.0,
  [doi:10.5281/zenodo.14653706](https://doi.org/10.5281/zenodo.14653706)). The dataset itself is not in this
  repository.
* OpenCV, NumPy, SciPy, PyTorch.
