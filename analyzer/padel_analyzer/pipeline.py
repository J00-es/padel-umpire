"""The whole analysis: one pass to measure, one pass to draw."""
from __future__ import annotations

import csv
import json
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, Optional

import cv2
import numpy as np

from . import __version__
from . import ball as B
from . import court as C
from . import events as E
from . import players as P
from . import render as R
from . import stats as S
from . import track as TR
from . import video as V

DEFAULT_NAMES = ["Near L", "Near R", "Far L", "Far R"]
KEEP_SCORE = TR.TrackParams().keep_score


class CourtNotFound(RuntimeError):
    pass


@dataclass
class Analysis:
    info: V.VideoInfo
    court: C.Court
    start: int
    end: int
    names: list[str]
    boxes: np.ndarray            # T x 4 x 4, working pixels, NaN = unseen
    kps: np.ndarray              # T x 4 x 17 x 3
    pos_raw: np.ndarray          # T x 4 x 2 court metres as detected
    pos: np.ndarray              # T x 4 x 2 smoothed, short holes filled
    ball: np.ndarray             # T x 2 working pixels, NaN = unseen
    ball_conf: np.ndarray        # T
    ball_m: np.ndarray           # T x 2 top-down estimate between hits and bounces
    events: list[E.Event] = field(default_factory=list)
    rallies: list[E.Rally] = field(default_factory=list)
    players: list[dict] = field(default_factory=list)
    match: dict = field(default_factory=dict)
    timing: dict = field(default_factory=dict)
    stabilize: bool = True
    raw: dict = field(default_factory=dict)   # candidates and picture numbers, for tuning and tests

    @property
    def n(self) -> int:
        return self.end - self.start


def pick_device(device: Optional[str] = None) -> str:
    if device:
        return device
    try:
        import torch
        if torch.cuda.is_available():
            return "cuda:0"
        if getattr(torch.backends, "mps", None) is not None and torch.backends.mps.is_available():
            return "mps"
    except Exception:
        pass
    return "cpu"


def make_stabilizer(info: V.VideoInfo, start: int, stabilize: bool = True) -> Optional[V.Stabilizer]:
    """The first analysed frame is the reference every other frame is lined up with."""
    return V.Stabilizer(V.read_frame(info, start)) if stabilize else None


def find_court(info: V.VideoInfo, corners: Optional[str], start: int, end: Optional[int],
               out_dir: Optional[Path] = None, min_confidence: float = 0.5, stabilize: bool = True) -> C.Court:
    frames = V.sample_frames(info, 25, start, end, make_stabilizer(info, start, stabilize))
    bg = C.background(frames)
    if corners:
        court = C.parse_corners(corners, info.scale)
    else:
        court = C.detect_court(bg)
    if out_dir is not None:
        out_dir.mkdir(parents=True, exist_ok=True)
        cv2.imwrite(str(out_dir / "background.jpg"), bg)
        if court is not None:
            cv2.imwrite(str(out_dir / "calibration.jpg"), C.draw_court(bg.copy(), court))
    if court is None or court.confidence < min_confidence:
        conf = "no court found" if court is None else f"confidence {court.confidence:.2f}"
        raise CourtNotFound(
            f"Could not find the court automatically ({conf}). Open tools/calibrate.html, load "
            f"{'background.jpg from the output folder' if out_dir else 'a frame of the video'}, mark four or more "
            "court points and pass the text it gives you as --corners.")
    return court


def analyze(path: str | Path, quality: str = "high", corners: Optional[str] = None,
            start_s: float = 0.0, end_s: Optional[float] = None, names: Optional[list[str]] = None,
            device: Optional[str] = None, out_dir: Optional[Path] = None,
            ball_weights: Optional[str] = None, progress: Optional[Callable[[str], None]] = print,
            stabilize: bool = True) -> Analysis:
    say = progress or (lambda s: None)
    info = V.probe(path)
    start = int(round(start_s * info.fps))
    end = info.frame_count if end_s is None else min(info.frame_count, int(round(end_s * info.fps)))
    if end <= start:
        raise ValueError("Nothing to analyse: the end is not after the start.")
    device = pick_device(device)
    say(f"Video: {info.src_width}x{info.src_height}, {info.fps:.2f} fps, {(end - start) / info.fps:.0f} s to analyse. "
        f"Running on {device}.")

    t0 = time.time()
    court = find_court(info, corners, start, end, out_dir, stabilize=stabilize)
    stab = make_stabilizer(info, start, stabilize)
    say(f"Court: {court.source}, confidence {court.confidence:.2f}.")

    shape = (info.height, info.width)
    detector = P.PlayerDetector(court, shape, quality, device)
    tracker = P.PlayerTracker()
    finder = B.CandidateFinder(court.play_region_mask(shape))
    classifier = B.BallClassifier(ball_weights, device)
    if not classifier.learned:
        say("Ball model file not found: using the simpler built-in ball scoring.")

    T = end - start
    boxes = np.full((T, 4, 4), np.nan, np.float32)
    kps = np.full((T, 4, 17, 3), np.nan, np.float32)
    pos_raw = np.full((T, 4, 2), np.nan, np.float64)

    distinct: list[tuple[int, np.ndarray]] = []      # last three different pictures
    distinct_frames: list[int] = []                  # frame number of every different picture
    cands: list[list[B.Candidate]] = []
    picture_of = np.zeros(T, np.int64)               # which different picture each frame shows

    last_report = time.time()
    n_read = 0
    for i, frame in V.read_frames(info, start, end, stab):
        k = i - start
        if k >= T:
            break
        n_read = k + 1
        # players
        if k % detector.stride == 0:
            slots = tracker.update(detector.detect(frame))
            for s, d in enumerate(slots):
                if d is None:
                    continue
                boxes[k, s] = d.box
                pos_raw[k, s] = d.court
                if d.keypoints is not None:
                    kps[k, s] = d.keypoints
        # ball
        if distinct and B.is_duplicate(frame, distinct[-1][1]):
            picture_of[k] = len(distinct_frames) - 1
        else:
            distinct.append((k, frame))
            distinct = distinct[-3:]
            distinct_frames.append(k)
            cands.append([])
            picture_of[k] = len(distinct_frames) - 1
            if len(distinct) == 3:
                trio = (distinct[0][1], distinct[1][1], distinct[2][1])
                cs = finder.find(*trio)
                classifier.score(trio, cs)
                # keep only what the tracker can use: a long match would otherwise hold millions
                cands[-2] = sorted((c for c in cs if c.score >= KEEP_SCORE), key=lambda c: -c.score)[:12]
        if time.time() - last_report > 15:
            last_report = time.time()
            rate = n_read / (time.time() - t0)
            say(f"  analysed {n_read}/{T} frames ({100 * n_read / T:.0f}%), {rate:.1f} frames/s, "
                f"about {(T - n_read) / max(rate, 1e-6) / 60:.1f} min left")
    T = n_read
    boxes, kps, pos_raw, picture_of = boxes[:T], kps[:T], pos_raw[:T], picture_of[:T]
    t_pass = time.time() - t0

    # ball path over the different pictures, then back to every frame
    ball_d, conf_d = TR.link(cands)
    frame_of = np.asarray(distinct_frames, dtype=np.int64)
    ball = ball_d[picture_of] if len(ball_d) else np.full((T, 2), np.nan)
    ball_conf = conf_d[picture_of] if len(conf_d) else np.zeros(T)

    # players: fill the frames between detections, smooth
    _interp_players(boxes, kps, max_gap=max(int(info.fps * 0.7), detector.stride + 1))
    pos = P.smooth_tracks(pos_raw, info.fps)

    names = list(names) if names else list(DEFAULT_NAMES)
    events = E.detect_events(ball_d, frame_of, boxes, pos, court, info.fps) if len(ball_d) else []
    seen = ~np.isnan(ball[:, 0])
    rallies = E.find_rallies(events, seen, info.fps)
    ball_m = E.ball_on_court(events, T)
    a = Analysis(info, court, start, start + T, names, boxes, kps, pos_raw, pos, ball, ball_conf, ball_m,
                 events, rallies)
    a.raw = {"candidates": cands, "frame_of": frame_of, "picture_of": picture_of}
    a.players = S.player_stats(pos, info.fps, events, names)
    a.match = S.match_stats(pos, info.fps, events, rallies, seen)
    a.stabilize = stabilize
    a.timing = {"analysis_seconds": round(t_pass, 1), "frames_per_second": round(T / max(t_pass, 1e-6), 1),
                "device": device, "quality": quality, "ball_model": "learned" if classifier.learned else "built-in"}
    if stab is not None:
        cam = stab.summary()
        a.timing["camera"] = cam
        if cam["frames_moved_share"] > 0.02:
            say(f"Camera shake corrected in {100 * cam['frames_moved_share']:.0f}% of frames "
                f"(up to {cam['max_shift_px']:.0f} px).")
        if cam["frames_lost_share"] > 0.05:
            say(f"Warning: the camera moved too much to follow in {100 * cam['frames_lost_share']:.0f}% of frames. "
                "Results there are unreliable; a fixed camera gives far better results.")
    say(f"Analysis done in {t_pass / 60:.1f} min ({a.timing['frames_per_second']} frames/s). "
        f"Ball seen in {100 * seen.mean():.0f}% of frames, {a.match['shots']} shots, {a.match['rallies']} rallies.")
    return a


def _interp_players(boxes: np.ndarray, kps: np.ndarray, max_gap: int) -> None:
    """Fill boxes and keypoints linearly across short runs of unseen frames (in place)."""
    T = len(boxes)
    for s in range(boxes.shape[1]):
        seen = np.flatnonzero(~np.isnan(boxes[:, s, 0]))
        for a, b in zip(seen[:-1], seen[1:]):
            gap = b - a
            if gap <= 1 or gap > max_gap:
                continue
            w = ((np.arange(a + 1, b) - a) / gap).astype(np.float32)
            boxes[a + 1:b, s] = boxes[a, s] + (boxes[b, s] - boxes[a, s]) * w[:, None]
            if not np.isnan(kps[a, s, 0, 0]) and not np.isnan(kps[b, s, 0, 0]):
                kps[a + 1:b, s] = kps[a, s] + (kps[b, s] - kps[a, s]) * w[:, None, None]
                kps[a + 1:b, s, :, 2] = np.minimum(kps[a, s, :, 2], kps[b, s, :, 2])


# --------------------------------------------------------------------------
# Output
# --------------------------------------------------------------------------

def render_video(a: Analysis, out_path: str | Path, panel_width: int = 520, out_height: int = 1080,
                 progress: Optional[Callable[[str], None]] = print) -> None:
    say = progress or (lambda s: None)
    info = a.info
    mini = R.MiniCourt(panel_width, info.height)
    full_w = info.width + panel_width
    scale = out_height / info.height
    ow, oh = int(round(full_w * scale / 2)) * 2, int(round(out_height / 2)) * 2
    fps = info.fps
    trail_n = max(4, int(0.35 * fps))
    ptrail_n = int(3 * fps)
    hits = [e for e in a.events if e.kind == "hit"]
    hit_at = {e.frame: e for e in hits}
    shots_so_far = np.zeros((a.n + 1, 4), np.int32)
    for e in hits:
        if 0 <= e.player < 4:
            shots_so_far[e.frame + 1:, e.player] += 1
    step = np.linalg.norm(np.diff(a.pos, axis=0), axis=2)
    step[np.isnan(step) | (step * fps > 9.0)] = 0.0
    dist_so_far = np.vstack([np.zeros((1, 4)), np.cumsum(step, axis=0)])
    rally_no = np.zeros(a.n, np.int32)
    for i, r in enumerate(a.rallies):
        rally_no[r.start:r.end + 1] = i + 1

    flash: Optional[tuple[int, int]] = None
    t0 = time.time()
    last = t0
    with V.VideoWriter(out_path, ow, oh, fps, audio_from=info.path, audio_start=a.start / fps) as w:
        for i, frame in V.read_frames(info, a.start, a.end, make_stabilizer(info, a.start, a.stabilize)):
            k = i - a.start
            if k >= a.n:
                break
            if k in hit_at and hit_at[k].player >= 0:
                flash = (hit_at[k].player, k)
            hf = None
            if flash is not None:
                age = (k - flash[1]) / (0.35 * fps)
                hf = (flash[0], 1 - age) if age < 1 else None
            lo = max(0, k - trail_n)
            left = R.draw_frame(frame, a.court, a.boxes[k], a.kps[k], a.names, a.ball[lo:k + 1], a.ball[k], hf)
            lines = [(f"{p + 1}  {a.names[p][:12]}: {dist_so_far[k, p]:.0f} m, {shots_so_far[k, p]} shots", R.PLAYER_COLORS[p])
                     for p in range(4)]
            tsec = (a.start + k) / fps
            head = f"{int(tsec // 60):02d}:{tsec % 60:04.1f}"
            if rally_no[k]:
                head += f"   rally {rally_no[k]}"
            lines.insert(0, (head, (255, 255, 255)))
            plo = max(0, k - ptrail_n)
            right = mini.draw(a.pos[k], a.pos[plo:k + 1:2], a.ball_m[k], a.ball_m[max(0, k - trail_n * 2):k + 1],
                              a.names, lines)
            out = np.hstack([left, right])
            if (ow, oh) != (out.shape[1], out.shape[0]):
                out = cv2.resize(out, (ow, oh), interpolation=cv2.INTER_AREA)
            w.write(out)
            if time.time() - last > 15:
                last = time.time()
                say(f"  drawn {k + 1}/{a.n} frames ({100 * (k + 1) / a.n:.0f}%)")
    say(f"Video written in {(time.time() - t0) / 60:.1f} min: {out_path}")


def results_dict(a: Analysis) -> dict:
    return {
        "analyzer_version": __version__,
        "video": {"file": Path(a.info.path).name, "fps": round(a.info.fps, 3),
                  "width": a.info.src_width, "height": a.info.src_height,
                  "first_frame": a.start, "frames": a.n},
        "court": {**a.court.scaled(1 / a.info.scale).to_dict(), "units": "source video pixels",
                  "order": ["near-left", "near-right", "far-right", "far-left"]},
        "match": a.match,
        "players": a.players,
        "rallies": [r.to_dict() for r in a.rallies],
        "events": [e.to_dict() for e in a.events],
        "run": a.timing,
        "notes": [
            "Court positions are metres: x across (0-10), y along (0-20), y=0 at the wall nearest the camera.",
            "Frame numbers count from first_frame.",
            "Shot speed is the average ground speed from the hitter to where the ball is next hit or bounces; "
            "one camera cannot measure the ball's height, so it is an estimate.",
        ],
    }


def write_outputs(a: Analysis, out_dir: Path, video: bool = True,
                  progress: Optional[Callable[[str], None]] = print) -> dict:
    out_dir.mkdir(parents=True, exist_ok=True)
    res = results_dict(a)
    (out_dir / "stats.json").write_text(json.dumps(res, indent=1))
    inv = 1 / a.info.scale
    with open(out_dir / "tracks.csv", "w", newline="") as f:
        w = csv.writer(f)
        head = ["frame", "time_s", "ball_x_px", "ball_y_px", "ball_court_x_m", "ball_court_y_m"]
        for p in range(4):
            head += [f"p{p + 1}_x_m", f"p{p + 1}_y_m"]
        w.writerow(head)

        def fmt(v, nd=2):
            return "" if np.isnan(v) else f"{v:.{nd}f}"

        for k in range(a.n):
            row = [a.start + k, f"{(a.start + k) / a.info.fps:.3f}",
                   fmt(a.ball[k, 0] * inv, 1), fmt(a.ball[k, 1] * inv, 1), fmt(a.ball_m[k, 0]), fmt(a.ball_m[k, 1])]
            for p in range(4):
                row += [fmt(a.pos[k, p, 0]), fmt(a.pos[k, p, 1])]
            w.writerow(row)
    with open(out_dir / "events.csv", "w", newline="") as f:
        w = csv.writer(f)
        w.writerow(["frame", "time_s", "kind", "player", "court_x_m", "court_y_m", "shot_speed_kmh"])
        for e in a.events:
            d = e.to_dict()
            w.writerow([a.start + e.frame, f"{(a.start + e.frame) / a.info.fps:.2f}", e.kind,
                        a.names[e.player] if e.player >= 0 else "", d["court_x"] if d["court_x"] is not None else "",
                        d["court_y"] if d["court_y"] is not None else "", d["speed_kmh"] if d["speed_kmh"] is not None else ""])
    from .report import write_report
    write_report(a, out_dir)
    if video:
        render_video(a, out_dir / "analysis.mp4", progress=progress)
    return res
