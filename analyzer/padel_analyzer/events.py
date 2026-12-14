"""What happened: hits, bounces and rallies, read from the ball's path.

The ball changes direction when it is hit, when it bounces on the floor and
when it comes off a wall. A sharp turn next to a player is a hit by that
player; a turn on the floor, away from the players, is a bounce.
"""
from __future__ import annotations

from dataclasses import dataclass, asdict
from typing import Optional

import cv2
import numpy as np

from . import court as C


@dataclass
class Event:
    frame: int                 # video frame
    kind: str                  # "hit", "bounce" or "wall"
    x: float                   # ball in the picture
    y: float
    player: int = -1           # who hit it (0..3), -1 otherwise
    court_x: float = float("nan")   # where on the court (hitter's feet, or the bounce spot)
    court_y: float = float("nan")
    speed_kmh: float = float("nan")  # hits: average speed of the shot to the next hit or bounce
    strength: float = 0.0      # how sharply the ball turned, pixels per frame

    def to_dict(self) -> dict:
        d = asdict(self)
        return {k: (None if isinstance(v, float) and np.isnan(v) else (round(v, 2) if isinstance(v, float) else v))
                for k, v in d.items()}


def _turns(xy: np.ndarray, k: int = 2) -> np.ndarray:
    """Size of the change of velocity at each point, pixels per frame. NaN where unknown."""
    T = len(xy)
    out = np.full(T, np.nan)
    if T < 2 * k + 1:
        return out
    v_in = (xy[k:-k] - xy[:-2 * k]) / k
    v_out = (xy[2 * k:] - xy[k:-k]) / k
    dv = np.linalg.norm(v_out - v_in, axis=1)
    sp = np.maximum(np.linalg.norm(v_in, axis=1), np.linalg.norm(v_out, axis=1))
    val = np.where(dv > np.maximum(7.0, 0.55 * sp), dv, 0.0)
    val[np.isnan(dv)] = np.nan
    out[k:-k] = val
    return out


def _reach(box: np.ndarray) -> np.ndarray:
    """A player's box widened by the racket's reach."""
    x1, y1, x2, y2 = box
    h = y2 - y1
    return np.array([x1 - 0.45 * h, y1 - 0.35 * h, x2 + 0.45 * h, y2 + 0.05 * h])


def _dist_to_box(p: np.ndarray, b: np.ndarray) -> float:
    dx = max(b[0] - p[0], 0.0, p[0] - b[2])
    dy = max(b[1] - p[1], 0.0, p[1] - b[3])
    return float(np.hypot(dx, dy))


def detect_events(ball: np.ndarray, frame_of: np.ndarray, boxes: np.ndarray, feet_m: np.ndarray,
                  court: C.Court, fps: float) -> list[Event]:
    """Events from the ball path.

    ball:     D x 2 ball position per distinct picture (NaN = unseen)
    frame_of: D     video frame of each distinct picture
    boxes:    T x 4 x 4 player boxes per video frame (NaN = unseen)
    feet_m:   T x 4 x 2 player court positions per video frame
    """
    D = len(ball)
    turn = _turns(ball)
    valid = ~np.isnan(ball[:, 0])
    cand: list[tuple[int, float]] = []
    for i in range(D):
        if not valid[i]:
            continue
        t = turn[i]
        if not np.isnan(t) and t > 0:
            lo, hi = max(0, i - 3), min(D, i + 4)
            if t >= np.nanmax(turn[lo:hi]):
                cand.append((i, float(t)))
        # A path that starts or ends is an event too (the ball leaves a racket, or dies).
        if (i == 0 or not valid[i - 1]) and i + 3 < D and valid[i + 1:i + 4].all():
            cand.append((i, 0.0))
    cand.sort()

    floor = court.corners_px.astype(np.float32).reshape(-1, 1, 2)
    events: list[Event] = []
    for i, t in cand:
        f = int(frame_of[i])
        p = ball[i]
        best, best_d = -1, 1e9
        for s in range(boxes.shape[1]):
            b = boxes[min(f, len(boxes) - 1), s]
            if np.isnan(b[0]):
                continue
            hgt = b[3] - b[1]
            d = _dist_to_box(p, _reach(b)) / max(hgt, 1.0)
            if d < best_d:
                best, best_d = s, d
        if best >= 0 and best_d <= 0.12:
            fm = feet_m[min(f, len(feet_m) - 1), best]
            events.append(Event(f, "hit", float(p[0]), float(p[1]), best, float(fm[0]), float(fm[1]), strength=t))
            continue
        if t <= 0:
            continue
        on_floor = cv2.pointPolygonTest(floor, (float(p[0]), float(p[1])), False) >= 0
        # A floor bounce: the ball was going down the picture and now goes up (or much slower down).
        k = 2
        going_down = i >= k and valid[i - k] and ball[i, 1] - ball[i - k, 1] > 1.0
        comes_up = i + k < D and valid[i + k] and (ball[i + k, 1] - ball[i, 1]) < 0.5 * (ball[i, 1] - ball[i - k, 1]) if going_down else False
        if on_floor and going_down and comes_up:
            m = court.to_court([p])[0]
            events.append(Event(f, "bounce", float(p[0]), float(p[1]), -1, float(m[0]), float(m[1])))
        else:
            events.append(Event(f, "wall", float(p[0]), float(p[1])))

    events = _one_hit_per_turn(events, fps)
    out = events
    _shot_speeds(out, fps)
    return out


def _one_hit_per_turn(events: list[Event], fps: float, window_s: float = 1.0) -> list[Event]:
    """A team hits the ball once, then it is the other team's turn.

    Near a player the ball often turns twice or more: it bounces at their feet
    or comes off the glass, then it is hit. Of several hits by one team in a
    row with no long pause, only the last clear turn is the shot; the others are
    kept as wall or floor contacts.
    """
    hits = [e for e in events if e.kind == "hit"]
    drop: set[int] = set()
    group: list[Event] = []

    def close(g: list[Event]) -> None:
        if len(g) > 1:
            # The hit is the last real turn: what comes before it is the ball arriving.
            top = max(e.strength for e in g)
            keep = [e for e in g if e.strength >= 0.35 * top][-1]
            drop.update(id(e) for e in g if e is not keep)

    for h in hits:
        if group and (h.player // 2 != group[-1].player // 2 or h.frame - group[-1].frame > window_s * fps):
            close(group)
            group = []
        group.append(h)
    close(group)
    for e in events:
        if id(e) in drop:
            e.kind, e.player = "wall", -1
            e.court_x = e.court_y = float("nan")
    return events


def _shot_speeds(events: list[Event], fps: float) -> None:
    """Average ground speed of each shot: from the hitter to where the ball is next hit or lands."""
    for i, e in enumerate(events):
        if e.kind != "hit" or np.isnan(e.court_x):
            continue
        for nxt in events[i + 1:]:
            if nxt.frame - e.frame > 3 * fps:
                break
            if nxt.kind in ("hit", "bounce") and not np.isnan(nxt.court_x):
                dt = (nxt.frame - e.frame) / fps
                dist = float(np.hypot(nxt.court_x - e.court_x, nxt.court_y - e.court_y))
                if dt >= 0.12 and dist >= 2.0:
                    kmh = dist / dt * 3.6
                    if kmh <= 220:
                        e.speed_kmh = kmh
                break


@dataclass
class Rally:
    start: int
    end: int
    hits: int

    def to_dict(self) -> dict:
        return asdict(self)


def find_rallies(events: list[Event], ball_seen: np.ndarray, fps: float, max_pause_s: float = 2.5) -> list[Rally]:
    """A rally: hits that follow each other without a long pause."""
    hits = [e for e in events if e.kind == "hit"]
    rallies: list[Rally] = []
    cur: list[Event] = []
    for h in hits:
        if cur and h.frame - cur[-1].frame > max_pause_s * fps:
            if len(cur) >= 2:
                rallies.append(Rally(cur[0].frame, cur[-1].frame, len(cur)))
            cur = []
        cur.append(h)
    if len(cur) >= 2:
        rallies.append(Rally(cur[0].frame, cur[-1].frame, len(cur)))
    # Extend each rally to the moment the ball is lost after its last hit.
    for r in rallies:
        e = r.end
        limit = min(len(ball_seen) - 1, e + int(max_pause_s * fps))
        last = e
        for f in range(e, limit + 1):
            if ball_seen[f]:
                last = f
        r.end = int(last)
    return rallies


def ball_on_court(events: list[Event], T: int) -> np.ndarray:
    """Top-down ball position per frame, drawn straight between hits and bounces.

    The camera cannot tell how high the ball is, so its floor position is only
    known when it is hit (at the hitter) and when it bounces. In between it is
    joined by a straight line. Returns T x 2, NaN where unknown.
    """
    out = np.full((T, 2), np.nan)
    pts = [e for e in events if e.kind in ("hit", "bounce") and not np.isnan(e.court_x)]
    for a, b in zip(pts[:-1], pts[1:]):
        n = b.frame - a.frame
        if n <= 0 or n > 90:
            continue
        for f in range(a.frame, min(b.frame + 1, T)):
            w = (f - a.frame) / n
            out[f] = (a.court_x + (b.court_x - a.court_x) * w, a.court_y + (b.court_y - a.court_y) * w)
    return out
