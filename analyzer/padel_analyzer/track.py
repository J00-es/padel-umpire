"""Joining ball candidates into one path.

Each frame offers many candidates, most of them rackets, hands and shoes. A
ball is the one that keeps moving smoothly from frame to frame. Candidates are
chained into short tracks by predicting where a ball would be next; the tracks
are scored; one track is chosen for every moment; short holes (ball in front
of a player, or hidden by a post) are filled in.
"""
from __future__ import annotations

from dataclasses import dataclass, field
from typing import Optional, Sequence

import numpy as np

from .ball import Candidate


@dataclass
class TrackParams:
    start_score: float = 0.5      # a candidate this ball-like may start a track
    keep_score: float = 0.15      # weaker ones may still extend a track
    max_speed: float = 170.0      # pixels per frame at 1080p working size
    base_gate: float = 22.0       # search radius round the prediction, pixels
    gate_gain: float = 0.45       # plus this share of the current speed
    max_misses: int = 4           # frames a track survives unseen
    min_length: int = 4           # points needed to count as a ball
    min_travel: float = 25.0      # a ball moves; a stuck false alarm does not
    max_fill: int = 10            # longest hole filled by interpolation, frames
    min_track_score: float = 1.6  # total ball-likeness a track needs


@dataclass
class _Track:
    frames: list[int] = field(default_factory=list)
    pts: list[tuple[float, float]] = field(default_factory=list)
    scores: list[float] = field(default_factory=list)
    misses: int = 0

    def velocity(self) -> tuple[float, float]:
        if len(self.pts) < 2:
            return 0.0, 0.0
        dt = self.frames[-1] - self.frames[-2]
        return ((self.pts[-1][0] - self.pts[-2][0]) / dt, (self.pts[-1][1] - self.pts[-2][1]) / dt)

    def quality(self) -> float:
        return float(sum(self.scores))

    def travel(self) -> float:
        p = np.asarray(self.pts)
        return float(np.linalg.norm(p.max(axis=0) - p.min(axis=0)))


def _build_tracks(cands: Sequence[Sequence[Candidate]], prm: TrackParams) -> list[_Track]:
    active: list[_Track] = []
    done: list[_Track] = []
    for t, frame_c in enumerate(cands):
        frame_c = [c for c in frame_c if c.score >= prm.keep_score]
        used_as_start = [False] * len(frame_c)
        still: list[_Track] = []
        for tr in active:
            dt = t - tr.frames[-1]
            vx, vy = tr.velocity()
            px, py = tr.pts[-1][0] + vx * dt, tr.pts[-1][1] + vy * dt
            speed = float(np.hypot(vx, vy))
            fresh = len(tr.pts) < 2
            # A brand-new track has no direction yet: look anywhere a ball could reach.
            gate = (prm.max_speed * 0.75 if fresh else prm.base_gate + prm.gate_gain * speed) * (1 + 0.5 * (dt - 1))
            best, best_val = -1, -1e9
            for k, c in enumerate(frame_c):
                d_pred = float(np.hypot(c.x - px, c.y - py))
                d_last = float(np.hypot(c.x - tr.pts[-1][0], c.y - tr.pts[-1][1]))
                if d_last > prm.max_speed * dt:
                    continue
                if d_pred > gate:
                    # A hit or a bounce turns the ball: accept a strong candidate nearby anyway.
                    if not (c.score >= prm.start_score and d_last <= max(60.0, 1.4 * speed) * dt):
                        continue
                    val = c.score - 0.6 - d_last / (prm.max_speed * dt)
                else:
                    val = c.score - 0.5 * d_pred / max(gate, 1e-6)
                if fresh and d_last < 2.0:
                    val -= 0.3                      # a ball in play is not standing still
                if val > best_val:
                    best, best_val = k, val
            if best >= 0:
                c = frame_c[best]
                tr.frames.append(t)
                tr.pts.append((c.x, c.y))
                tr.scores.append(c.score)
                tr.misses = 0
                used_as_start[best] = True
                still.append(tr)
            else:
                tr.misses += 1
                (still if tr.misses <= prm.max_misses else done).append(tr)
        # Two tracks that have merged onto the same points are one track: keep the better.
        still.sort(key=lambda r: -r.quality())
        kept: list[_Track] = []
        seen: set[tuple[int, int, int]] = set()
        for tr in still:
            key = (tr.frames[-1], int(tr.pts[-1][0]), int(tr.pts[-1][1]))
            if tr.misses == 0 and len(tr.pts) >= 2:
                if key in seen:
                    done.append(tr)
                    continue
                seen.add(key)
            kept.append(tr)
        active = kept
        for k, c in enumerate(frame_c):
            if not used_as_start[k] and c.score >= prm.start_score:
                active.append(_Track([t], [(c.x, c.y)], [c.score]))
    return done + active


def _smoothness(tr: _Track) -> float:
    """0..1: share of the path that moves without wild jerks."""
    if len(tr.pts) < 3:
        return 0.0
    p = np.asarray(tr.pts, dtype=np.float64)
    f = np.asarray(tr.frames, dtype=np.float64)[:, None]
    v = np.diff(p, axis=0) / np.diff(f, axis=0)
    a = np.linalg.norm(np.diff(v, axis=0), axis=1)
    sp = np.linalg.norm(v, axis=1)
    ok = a <= 12.0 + 0.5 * np.maximum(sp[:-1], sp[1:])
    return float(ok.mean())


def link(cands: Sequence[Sequence[Candidate]], prm: Optional[TrackParams] = None) -> tuple[np.ndarray, np.ndarray]:
    """Ball path over the frames.

    Returns (xy, conf): xy is T x 2 with NaN where the ball is not seen;
    conf is the ball-likeness of a detected point, 0 for filled-in points.
    """
    prm = prm or TrackParams()
    T = len(cands)
    xy = np.full((T, 2), np.nan)
    conf = np.zeros(T)
    tracks = []
    for tr in _build_tracks(cands, prm):
        if len(tr.pts) < prm.min_length or tr.travel() < prm.min_travel:
            continue
        q = tr.quality() * (0.4 + 0.6 * _smoothness(tr))
        if q < prm.min_track_score:
            continue
        tracks.append((q, tr))
    # Best tracks claim their frames first; a weaker track only keeps what is still free.
    tracks.sort(key=lambda x: -x[0])
    owner = np.full(T, -1)
    for idx, (q, tr) in enumerate(tracks):
        f = np.asarray(tr.frames)
        lo, hi = f[0], f[-1]
        free = owner[lo:hi + 1] < 0
        if free.mean() < 0.6:
            continue
        for fr, p, s in zip(tr.frames, tr.pts, tr.scores):
            if owner[fr] < 0:
                xy[fr] = p
                conf[fr] = s
        owner[lo:hi + 1][free] = idx
    _drop_outliers(xy, conf, prm)
    _fill_gaps(xy, prm)
    return xy, conf


def _drop_outliers(xy: np.ndarray, conf: np.ndarray, prm: TrackParams) -> None:
    """Remove single points that jump away from both neighbours."""
    seen = np.flatnonzero(~np.isnan(xy[:, 0]))
    for a, b, c in zip(seen[:-2], seen[1:-1], seen[2:]):
        if c - a > 6:
            continue
        mid = xy[a] + (xy[c] - xy[a]) * (b - a) / (c - a)
        span = np.linalg.norm(xy[c] - xy[a])
        if np.linalg.norm(xy[b] - mid) > 40 + 1.5 * span:
            xy[b] = np.nan
            conf[b] = 0


def _fill_gaps(xy: np.ndarray, prm: TrackParams) -> None:
    seen = np.flatnonzero(~np.isnan(xy[:, 0]))
    for a, b in zip(seen[:-1], seen[1:]):
        gap = b - a
        if gap <= 1 or gap > prm.max_fill:
            continue
        if np.linalg.norm(xy[b] - xy[a]) > prm.max_speed * 0.6 * gap:
            continue
        for k in range(a + 1, b):
            xy[k] = xy[a] + (xy[b] - xy[a]) * (k - a) / gap
