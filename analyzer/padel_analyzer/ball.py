"""Finding the ball.

A padel ball is a few pixels wide and often a blur, so a general object
detector misses it. With a fixed camera the ball is, however, one of the very
few small things that move. The steps:

1. Candidates: small blobs that differ from both the frame before and the
   frame after (so only what is at that spot in this frame).
2. A tiny network looks at a 32 px window around each candidate in the three
   frames and says how ball-like it is. It is small enough to run on a laptop
   processor in real time.
3. A tracker (see track.py) joins the candidates into the one path that moves
   like a ball, and drops the rest.
"""
from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
from typing import Optional

import cv2
import numpy as np

PATCH = 32
MAX_CANDIDATES = 150
WEIGHTS = Path(__file__).parent / "weights" / "ball_patch.pt"


@dataclass
class Candidate:
    x: float
    y: float
    area: float
    motion: float          # mean frame difference inside the blob, 0..255
    w: float = 0.0         # blob box, pixels (a fast ball is a streak)
    h: float = 0.0
    score: float = 0.0     # 0..1 ball-likeness once classified


def _gray(frame: np.ndarray) -> np.ndarray:
    # max over channels keeps a yellow ball bright on blue, green or red courts
    return frame.max(axis=2)


class CandidateFinder:
    """Small moving blobs from three consecutive frames."""

    def __init__(self, region: Optional[np.ndarray] = None, threshold: int = 12,
                 min_area: int = 3, max_area: int = 700):
        self.threshold = threshold
        self.min_area = min_area
        self.max_area = max_area
        self._k3 = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (3, 3))
        # Work only inside the bounding box of the play region.
        self.region = None
        self.box = None
        if region is not None:
            x, y, w, h = cv2.boundingRect(region)
            self.box = (x, y, w, h)
            self.region = np.ascontiguousarray(region[y:y + h, x:x + w])

    @staticmethod
    def _diff(a: np.ndarray, b: np.ndarray) -> np.ndarray:
        """How far each pixel of a lies outside what b shows within one pixel of that spot.

        A plain difference lights up every sharp edge as soon as the camera
        trembles by a fraction of a pixel, or the video compression shimmers.
        Comparing with the brightest and darkest neighbour in the other frame
        ignores that, and still shows anything that really moved.
        """
        k = np.ones((3, 3), np.uint8)
        over = cv2.subtract(a, cv2.dilate(b, k))
        under = cv2.subtract(cv2.erode(b, k), a)
        d = cv2.max(over, under)
        return cv2.max(cv2.max(d[:, :, 0], d[:, :, 1]), d[:, :, 2])

    def find(self, prev: np.ndarray, cur: np.ndarray, nxt: np.ndarray) -> list[Candidate]:
        ox = oy = 0
        if self.box is not None:
            ox, oy, w, h = self.box
            prev, cur, nxt = (f[oy:oy + h, ox:ox + w] for f in (prev, cur, nxt))
        d = cv2.min(self._diff(cur, prev), self._diff(cur, nxt))
        if self.region is not None:
            d = cv2.bitwise_and(d, self.region)
        out: list[Candidate] = []
        # Two passes: a low threshold catches a faint far ball, a high one cuts a
        # bright ball loose from the moving player or racket it touches.
        for thr in (self.threshold, self.threshold * 3):
            _, m = cv2.threshold(d, thr, 255, cv2.THRESH_BINARY)
            if thr == self.threshold:
                m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, self._k3)
            n, labels, stats, cents = cv2.connectedComponentsWithStats(m, 8)
            for i in range(1, n):
                x, y, w, h, area = stats[i]
                if area < self.min_area or area > self.max_area or w > 80 or h > 80:
                    continue
                cx, cy = float(cents[i][0]) + ox, float(cents[i][1]) + oy
                if any(abs(c.x - cx) < 4 and abs(c.y - cy) < 4 for c in out):
                    continue
                roi = d[y:y + h, x:x + w]
                lab = labels[y:y + h, x:x + w] == i
                out.append(Candidate(cx, cy, float(area), float(roi[lab].mean()), float(w), float(h)))
        if len(out) > MAX_CANDIDATES:
            out.sort(key=lambda c: -c.motion)
            out = out[:MAX_CANDIDATES]
        return out


def is_duplicate(a: np.ndarray, b: np.ndarray) -> bool:
    """True when two frames are the same picture (videos converted from 25 to 30 fps repeat frames)."""
    d = cv2.absdiff(a[::4, ::4], b[::4, ::4])
    # A repeat differs only by compression noise; any real motion leaves strong pixels.
    return int(cv2.countNonZero(cv2.inRange(d, (21, 0, 0), (255, 255, 255)))) + \
        int(cv2.countNonZero(cv2.inRange(d, (0, 21, 0), (255, 255, 255)))) + \
        int(cv2.countNonZero(cv2.inRange(d, (0, 0, 21), (255, 255, 255)))) <= 2


def extract_patch(frames: tuple[np.ndarray, np.ndarray, np.ndarray], x: float, y: float,
                  size: int = PATCH) -> np.ndarray:
    """9-channel uint8 window (previous, current, next frame) centred on (x, y)."""
    h, w = frames[1].shape[:2]
    half = size // 2
    cx, cy = int(round(x)), int(round(y))
    x0, y0 = cx - half, cy - half
    out = np.zeros((size, size, 9), np.uint8)
    sx0, sy0 = max(0, x0), max(0, y0)
    sx1, sy1 = min(w, x0 + size), min(h, y0 + size)
    if sx1 <= sx0 or sy1 <= sy0:
        return out
    for k, f in enumerate(frames):
        out[sy0 - y0:sy1 - y0, sx0 - x0:sx1 - x0, 3 * k:3 * k + 3] = f[sy0:sy1, sx0:sx1]
    return out


def build_net():
    import torch.nn as nn

    def block(i, o):
        return nn.Sequential(nn.Conv2d(i, o, 3, padding=1), nn.BatchNorm2d(o), nn.ReLU(inplace=True))

    return nn.Sequential(
        block(9, 24), block(24, 24), nn.MaxPool2d(2),
        block(24, 48), block(48, 48), nn.MaxPool2d(2),
        block(48, 96), block(96, 96), nn.MaxPool2d(2),
        block(96, 128), nn.AdaptiveAvgPool2d(1), nn.Flatten(),
        nn.Dropout(0.2), nn.Linear(128, 1),
    )


class BallClassifier:
    """Scores candidates 0..1. Falls back to a hand-made score with no weights file."""

    def __init__(self, weights: Optional[str | Path] = None, device: str = "cpu"):
        self.net = None
        self.device = device
        path = Path(weights) if weights else WEIGHTS
        if path.exists():
            import torch
            net = build_net()
            state = torch.load(str(path), map_location="cpu")
            net.load_state_dict(state["model"] if "model" in state else state)
            self.net = net.to(device).eval()

    @property
    def learned(self) -> bool:
        return self.net is not None

    def score(self, frames: tuple[np.ndarray, np.ndarray, np.ndarray], cands: list[Candidate]) -> None:
        if not cands:
            return
        if self.net is None:
            for c in cands:
                c.score = _heuristic_score(frames[1], c)
            return
        import torch
        batch = np.stack([extract_patch(frames, c.x, c.y) for c in cands])
        with torch.inference_mode():
            t = torch.from_numpy(batch).to(self.device).permute(0, 3, 1, 2).float().div_(255.0)
            p = torch.sigmoid(self.net(t)).squeeze(1).cpu().numpy()
        for c, s in zip(cands, p):
            c.score = float(s)


def _heuristic_score(frame: np.ndarray, c: Candidate) -> float:
    """Ball-likeness without the network: small, bright, yellow-green, moving."""
    h, w = frame.shape[:2]
    x, y = int(round(c.x)), int(round(c.y))
    p = frame[max(0, y - 3):y + 4, max(0, x - 3):x + 4].reshape(-1, 3).astype(np.float32)
    if len(p) == 0:
        return 0.0
    b, g, r = p[:, 0].mean(), p[:, 1].mean(), p[:, 2].mean()
    yellow = np.clip(((g + r) / 2 - b) / 80.0, 0, 1)
    bright = np.clip(max(g, r) / 200.0, 0, 1)
    size = 1.0 if 6 <= c.area <= 220 else 0.4
    motion = np.clip(c.motion / 60.0, 0, 1)
    return float(0.15 + 0.85 * (0.35 * yellow + 0.25 * bright + 0.4 * motion) * size)
