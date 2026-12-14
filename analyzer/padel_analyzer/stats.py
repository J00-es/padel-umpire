"""Numbers per player and per team from the tracks and events."""
from __future__ import annotations

import numpy as np

from . import court as C
from .events import Event, Rally

ZONES = ("net", "mid", "back")


def zone_of(y_m: float) -> str:
    """Padel zones by distance from the net."""
    d = abs(y_m - C.NET_Y)
    return "net" if d <= 4.0 else ("mid" if d <= 7.0 else "back")


def player_stats(pos: np.ndarray, fps: float, events: list[Event], names: list[str]) -> list[dict]:
    """pos: T x 4 x 2 smoothed court positions (NaN = unseen)."""
    T = len(pos)
    out = []
    for p in range(pos.shape[1]):
        xy = pos[:, p]
        seen = ~np.isnan(xy[:, 0])
        step = np.linalg.norm(np.diff(xy, axis=0), axis=1)          # NaN across holes
        ok = ~np.isnan(step)
        speed = step[ok] * fps                                       # m/s
        # A single bad detection can teleport a player: ignore impossible steps.
        good = speed <= 9.0
        dist = float(step[ok][good].sum())
        tracked_s = float(seen.sum() / fps)
        zones = {z: 0.0 for z in ZONES}
        if seen.any():
            d = np.abs(xy[seen, 1] - C.NET_Y)
            zones = {"net": float((d <= 4).mean()), "mid": float(((d > 4) & (d <= 7)).mean()),
                     "back": float((d > 7).mean())}
        hits = [e for e in events if e.kind == "hit" and e.player == p]
        sp = [e.speed_kmh for e in hits if not np.isnan(e.speed_kmh)]
        out.append({
            "player": p,
            "name": names[p],
            "team": "near" if p < 2 else "far",
            "tracked_seconds": round(tracked_s, 1),
            "tracked_share": round(float(seen.mean()), 3) if T else 0.0,
            "distance_m": round(dist, 1),
            "avg_speed_kmh": round(dist / tracked_s * 3.6, 2) if tracked_s > 0 else 0.0,
            "top_speed_kmh": round(float(np.percentile(speed[good], 99.5)) * 3.6, 1) if good.sum() > 10 else 0.0,
            "zone_share": {k: round(v, 3) for k, v in zones.items()},
            "avg_position_m": [round(float(np.nanmean(xy[:, 0])), 2), round(float(np.nanmean(xy[:, 1])), 2)] if seen.any() else None,
            "shots": len(hits),
            "avg_shot_speed_kmh": round(float(np.mean(sp)), 1) if sp else None,
            "max_shot_speed_kmh": round(float(np.max(sp)), 1) if sp else None,
        })
    return out


def match_stats(pos: np.ndarray, fps: float, events: list[Event], rallies: list[Rally],
                ball_seen: np.ndarray) -> dict:
    T = len(pos)
    hits = [e for e in events if e.kind == "hit"]
    teams = {}
    for name, (a, b) in (("near", (0, 1)), ("far", (2, 3))):
        both = ~np.isnan(pos[:, a, 0]) & ~np.isnan(pos[:, b, 0])
        da = np.abs(pos[:, a, 1] - C.NET_Y)
        db = np.abs(pos[:, b, 1] - C.NET_Y)
        teams[name] = {
            "shots": sum(1 for e in hits if e.player in (a, b)),
            "both_at_net_share": round(float(((da <= 4) & (db <= 4))[both].mean()), 3) if both.any() else None,
            "avg_gap_between_partners_m": round(float(np.nanmean(np.linalg.norm(pos[:, a] - pos[:, b], axis=1))), 2) if both.any() else None,
        }
    lens = [r.hits for r in rallies]
    durs = [(r.end - r.start) / fps for r in rallies]
    return {
        "duration_s": round(T / fps, 1),
        "ball_tracked_share": round(float(ball_seen.mean()), 3) if T else 0.0,
        "shots": len(hits),
        "bounces": sum(1 for e in events if e.kind == "bounce"),
        "rallies": len(rallies),
        "avg_rally_shots": round(float(np.mean(lens)), 1) if lens else None,
        "longest_rally_shots": int(max(lens)) if lens else None,
        "avg_rally_seconds": round(float(np.mean(durs)), 1) if durs else None,
        "teams": teams,
    }


def heatmap(xy: np.ndarray, cell_m: float = 0.25, sigma_m: float = 0.5) -> np.ndarray:
    """Time spent per court cell, 0..1. Rows run along the court (far end first)."""
    import cv2

    nx, ny = int(C.WIDTH / cell_m), int(C.LENGTH / cell_m)
    seen = xy[~np.isnan(xy[:, 0])]
    h, _, _ = np.histogram2d(np.clip(seen[:, 1], 0, C.LENGTH - 1e-6), np.clip(seen[:, 0], 0, C.WIDTH - 1e-6),
                             bins=[ny, nx], range=[[0, C.LENGTH], [0, C.WIDTH]])
    h = cv2.GaussianBlur(h.astype(np.float32), (0, 0), sigma_m / cell_m)
    if h.max() > 0:
        h /= h.max()
    return h[::-1]
