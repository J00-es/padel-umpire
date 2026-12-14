"""Finding and following the four players.

A general person detector also sees the crowd, the umpire and the ball kids,
and it misses the small players at the far end. Knowing the court fixes both:

* the picture is cut in two crops, the near half and the far half, each
  enlarged to the detector's size, so far players are as big as near ones;
* each detection's feet are mapped to the court, and only people standing on
  the court are kept;
* players never cross the net, so there are always two per side. Each side's
  two players are followed by position (and shirt colour), which keeps the
  identities stable without a general-purpose tracker.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Optional

import cv2
import numpy as np

from . import court as C

# Slots: 0, 1 = near team (left, right at the start); 2, 3 = far team.
N_PLAYERS = 4
PRESETS = {
    # name: (weights, crop size, look for the players every n-th frame; in between they are interpolated)
    "fast": ("yolo11n-pose.pt", 800, 3),
    "high": ("yolo11n-pose.pt", 960, 2),
    "max": ("yolo11m-pose.pt", 1280, 1),
}


@dataclass
class Detection:
    box: np.ndarray            # x1, y1, x2, y2 in working pixels
    conf: float
    foot_px: np.ndarray        # where the player stands, pixels
    court: np.ndarray          # the same in court metres
    keypoints: Optional[np.ndarray] = None   # 17 x 3 (x, y, confidence)
    hist: Optional[np.ndarray] = None        # shirt colour signature


def _crops(court: C.Court, shape: tuple[int, int]) -> list[tuple[int, int, int, int]]:
    """Two picture windows: far half and near half, with headroom for a standing player."""
    h, w = shape
    out = []
    for y0m, y1m in ((C.NET_Y - 1.0, C.LENGTH + 1.5), (-1.5, C.NET_Y + 1.0)):
        g = court.to_image([[-1.5, y0m], [C.WIDTH + 1.5, y0m], [C.WIDTH + 1.5, y1m], [-1.5, y1m]])
        # A person at the far edge of this window: about 2.3 m of the local scale, as pixels.
        far_edge = court.to_image([[0, y1m], [C.WIDTH, y1m]])
        px_per_m = abs(far_edge[1, 0] - far_edge[0, 0]) / C.WIDTH
        top = g[:, 1].min() - 2.4 * px_per_m
        x0, x1 = g[:, 0].min(), g[:, 0].max()
        y1 = g[:, 1].max()
        box = (int(max(0, x0)), int(max(0, top)), int(min(w, x1)), int(min(h, y1 + 0.03 * h)))
        if box[2] - box[0] > 32 and box[3] - box[1] > 32:
            out.append(box)
    return out


class PlayerDetector:
    def __init__(self, court: C.Court, shape: tuple[int, int], quality: str = "high",
                 device: Optional[str] = None, weights: Optional[str] = None):
        from ultralytics import YOLO

        name, self.imgsz, self.stride = PRESETS[quality]
        self.model = YOLO(weights or name)
        self.device = device
        self.court = court
        self.shape = shape
        self.crops = _crops(court, shape)

    def detect(self, frame: np.ndarray) -> list[Detection]:
        imgs = [frame[y0:y1, x0:x1] for x0, y0, x1, y1 in self.crops]
        # One call per window: each keeps its own wide shape instead of being padded to a square.
        results = [self.model.predict(im, imgsz=self.imgsz, conf=0.1, classes=[0], verbose=False,
                                      device=self.device)[0] for im in imgs]
        dets: list[Detection] = []
        for (x0, y0, x1, y1), r in zip(self.crops, results):
            if r.boxes is None or len(r.boxes) == 0:
                continue
            boxes = r.boxes.xyxy.cpu().numpy()
            confs = r.boxes.conf.cpu().numpy()
            kps = r.keypoints.data.cpu().numpy() if r.keypoints is not None else None
            for i in range(len(boxes)):
                b = boxes[i] + np.array([x0, y0, x0, y0])
                kp = None
                if kps is not None and len(kps) > i:
                    kp = kps[i].copy()
                    kp[:, 0] += x0
                    kp[:, 1] += y0
                # A box cut by the window edge belongs to the other window.
                if (y0 > 0 and boxes[i][1] <= 1) or (y1 < self.shape[0] and boxes[i][3] >= (y1 - y0) - 2):
                    cut = True
                else:
                    cut = False
                foot = _foot(b, kp)
                pos = self.court.to_court([foot])[0]
                # People off the court are not players. The far end gets more slack: from a low
                # camera a few pixels there are metres. Those just outside are moved to the wall.
                if not (-1.2 <= pos[0] <= C.WIDTH + 1.2 and -1.5 <= pos[1] <= C.LENGTH + 2.5):
                    continue
                pos = np.clip(pos, [0.0, 0.0], [C.WIDTH, C.LENGTH])
                d = Detection(b, float(confs[i]) * (0.5 if cut else 1.0), foot, pos, kp)
                d.hist = _shirt_hist(frame, b)
                dets.append(d)
        return _nms(dets)


def _foot(box: np.ndarray, kp: Optional[np.ndarray]) -> np.ndarray:
    x = (box[0] + box[2]) / 2
    y = box[3]
    if kp is not None:
        ank = kp[15:17]
        good = ank[ank[:, 2] > 0.5]
        if len(good) == 2:
            x = float(good[:, 0].mean())
            y = float(good[:, 1].max() + 0.03 * (box[3] - box[1]))
    return np.array([x, y], dtype=np.float64)


def _shirt_hist(frame: np.ndarray, box: np.ndarray) -> Optional[np.ndarray]:
    x1, y1, x2, y2 = box
    w, h = x2 - x1, y2 - y1
    xa, xb = int(x1 + 0.25 * w), int(x2 - 0.25 * w)
    ya, yb = int(y1 + 0.2 * h), int(y1 + 0.55 * h)
    patch = frame[max(0, ya):max(0, yb), max(0, xa):max(0, xb)]
    if patch.size < 30:
        return None
    hsv = cv2.cvtColor(patch, cv2.COLOR_BGR2HSV)
    hist = cv2.calcHist([hsv], [0, 1], None, [12, 6], [0, 180, 0, 256]).ravel()
    s = hist.sum()
    return (hist / s).astype(np.float32) if s > 0 else None


def _iou(a: np.ndarray, b: np.ndarray) -> float:
    x1, y1 = max(a[0], b[0]), max(a[1], b[1])
    x2, y2 = min(a[2], b[2]), min(a[3], b[3])
    inter = max(0.0, x2 - x1) * max(0.0, y2 - y1)
    return inter / ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter + 1e-9)


def _nms(dets: list[Detection]) -> list[Detection]:
    """The two windows overlap round the net: drop the weaker copy of a player."""
    dets = sorted(dets, key=lambda d: -d.conf)
    out: list[Detection] = []
    for d in dets:
        if all(_iou(d.box, o.box) < 0.45 for o in out):
            out.append(d)
    return out


class PlayerTracker:
    """Keeps four identities: two on each side of the net."""

    def __init__(self):
        self.last: list[Optional[Detection]] = [None] * N_PLAYERS
        self.age = [10 ** 6] * N_PLAYERS       # frames since each slot was last seen
        self.hist: list[Optional[np.ndarray]] = [None] * N_PLAYERS

    def update(self, dets: list[Detection]) -> list[Optional[Detection]]:
        out: list[Optional[Detection]] = [None] * N_PLAYERS
        for side, slots in ((0, (0, 1)), (1, (2, 3))):
            mine = [d for d in dets if (d.court[1] >= C.NET_Y) == bool(side)]
            mine = sorted(mine, key=lambda d: -d.conf)[:3]
            if not mine:
                continue
            a, b = slots
            if self.last[a] is None and self.last[b] is None:
                # First sight: left player takes the first slot.
                two = sorted(mine[:2], key=lambda d: d.court[0])
                if len(two) == 2:
                    out[a], out[b] = two
                else:
                    out[a if two[0].court[0] < C.WIDTH / 2 else b] = two[0]
                continue
            best, best_cost = None, 1e9
            options = [(i, j) for i in range(-1, len(mine)) for j in range(-1, len(mine)) if i != j or i == -1]
            for i, j in options:
                cost = 0.0
                for slot, k in ((a, i), (b, j)):
                    if k < 0:
                        cost += 2.5                      # leaving a slot empty this frame
                    else:
                        cost += self._cost(slot, mine[k])
                if cost < best_cost:
                    best, best_cost = (i, j), cost
            i, j = best
            if i >= 0:
                out[a] = mine[i]
            if j >= 0:
                out[b] = mine[j]
        for s in range(N_PLAYERS):
            if out[s] is not None:
                self.last[s] = out[s]
                self.age[s] = 0
                if out[s].hist is not None:
                    self.hist[s] = out[s].hist if self.hist[s] is None else 0.9 * self.hist[s] + 0.1 * out[s].hist
            else:
                self.age[s] += 1
        return out

    def _cost(self, slot: int, d: Detection) -> float:
        last = self.last[slot]
        if last is None:
            return 1.5
        dist = float(np.linalg.norm(d.court - last.court))
        # A player covers at most about 8 m/s; allow more after a long absence.
        reach = 0.6 + 0.3 * min(self.age[slot], 60)
        cost = dist / reach if dist <= reach else 1.0 + dist
        if self.hist[slot] is not None and d.hist is not None:
            cost += 0.6 * (1.0 - float(np.minimum(self.hist[slot], d.hist).sum()))
        return cost + 0.3 * (1.0 - d.conf)


def smooth_tracks(pos: np.ndarray, fps: float, max_gap_s: float = 1.5, window_s: float = 0.4) -> np.ndarray:
    """Fill short holes and smooth the court positions (T x 4 x 2, NaN = unseen)."""
    out = pos.copy()
    T = len(out)
    max_gap = int(max_gap_s * fps)
    win = max(3, int(window_s * fps) | 1)
    kernel = np.hanning(win + 2)[1:-1]
    kernel /= kernel.sum()
    for p in range(out.shape[1]):
        for ax in range(2):
            v = out[:, p, ax]
            seen = np.flatnonzero(~np.isnan(v))
            if len(seen) < 2:
                continue
            for a, b in zip(seen[:-1], seen[1:]):
                if 1 < b - a <= max_gap:
                    v[a + 1:b] = np.interp(np.arange(a + 1, b), [a, b], [v[a], v[b]])
            # smooth each unbroken run on its own
            ok = ~np.isnan(v)
            edges = np.flatnonzero(np.diff(np.r_[0, ok.astype(int), 0]))
            for s, e in zip(edges[::2], edges[1::2]):
                if e - s >= win:
                    pad = win // 2
                    seg = np.r_[np.full(pad, v[s]), v[s:e], np.full(pad, v[e - 1])]
                    v[s:e] = np.convolve(seg, kernel, mode="valid")
    return out
