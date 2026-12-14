"""The padel court: its real size, and where it sits in the picture.

Court coordinates are metres. x runs across the court (0 to 10), y runs along
it (0 to 20). y = 0 is the back wall nearest the camera, y = 20 the far back
wall, the net is at y = 10.

The camera is assumed fixed and behind one back wall (the usual club and
broadcast view). One homography then maps the floor in the picture to the
court for the whole video. It is found automatically from the court's colour
and white lines, or given by hand as the four floor corners.
"""
from __future__ import annotations

from dataclasses import dataclass, field
from typing import Optional, Sequence

import cv2
import numpy as np

WIDTH = 10.0
LENGTH = 20.0
NET_Y = 10.0
SERVICE_NEAR_Y = 3.05          # service line: 6.95 m from the net
SERVICE_FAR_Y = LENGTH - 3.05
NET_HEIGHT = 0.88
BACK_WALL_HEIGHT = 4.0

# Floor corners in court metres, in the order used everywhere:
# near-left, near-right, far-right, far-left (as seen by the camera).
CORNERS_M = np.array([[0, 0], [WIDTH, 0], [WIDTH, LENGTH], [0, LENGTH]], dtype=np.float64)

# Lines painted on the floor: (x1, y1, x2, y2) in metres.
FLOOR_LINES_M = [
    (0, SERVICE_NEAR_Y, WIDTH, SERVICE_NEAR_Y),
    (0, SERVICE_FAR_Y, WIDTH, SERVICE_FAR_Y),
    (WIDTH / 2, SERVICE_NEAR_Y, WIDTH / 2, SERVICE_FAR_Y),
]
# Where the walls meet the floor.
BOUNDARY_M = [
    (0, 0, WIDTH, 0), (WIDTH, 0, WIDTH, LENGTH),
    (WIDTH, LENGTH, 0, LENGTH), (0, LENGTH, 0, 0),
]


@dataclass
class Court:
    """Floor homography between picture pixels and court metres."""

    corners_px: np.ndarray                 # 4x2: near-left, near-right, far-right, far-left
    confidence: float = 1.0                # 0..1, how well the picture agrees with the model
    source: str = "manual"
    H: np.ndarray = field(init=False)      # pixels -> metres
    Hinv: np.ndarray = field(init=False)   # metres -> pixels

    def __post_init__(self):
        self.corners_px = np.asarray(self.corners_px, dtype=np.float64).reshape(4, 2)
        self.Hinv = cv2.getPerspectiveTransform(CORNERS_M.astype(np.float32), self.corners_px.astype(np.float32))
        self.H = np.linalg.inv(self.Hinv)

    def to_court(self, pts_px) -> np.ndarray:
        p = np.asarray(pts_px, dtype=np.float64).reshape(-1, 1, 2)
        return cv2.perspectiveTransform(p, self.H).reshape(-1, 2)

    def to_image(self, pts_m) -> np.ndarray:
        p = np.asarray(pts_m, dtype=np.float64).reshape(-1, 1, 2)
        return cv2.perspectiveTransform(p, self.Hinv).reshape(-1, 2)

    def metres_per_pixel_at(self, pt_px) -> float:
        """Rough ground distance covered by one pixel at this spot of the floor."""
        x, y = float(pt_px[0]), float(pt_px[1])
        a = self.to_court([[x, y], [x + 1, y], [x, y + 1]])
        return float((np.linalg.norm(a[1] - a[0]) + np.linalg.norm(a[2] - a[0])) / 2)

    def play_region_mask(self, shape: tuple[int, int], margin_m: float = 0.6) -> np.ndarray:
        """Picture area where the ball can be: the floor, widened, and everything above it.

        The ball flies above the floor, so the region runs from the near floor
        edge up to the top of the picture, between the side walls.
        """
        h, w = shape
        m = margin_m
        ground = self.to_image([[-m, -m], [WIDTH + m, -m], [WIDTH + m, LENGTH + m], [-m, LENGTH + m]])
        x0 = max(0.0, float(ground[:, 0].min()))
        x1 = min(w - 1.0, float(ground[:, 0].max()))
        poly = np.array([[x0, 0], [x1, 0], ground[1], ground[0]], dtype=np.int32)
        mask = np.zeros((h, w), np.uint8)
        cv2.fillConvexPoly(mask, cv2.convexHull(poly), 255)
        return mask

    def to_dict(self) -> dict:
        return {
            "corners_px": [[round(float(x), 1), round(float(y), 1)] for x, y in self.corners_px],
            "confidence": round(float(self.confidence), 3),
            "source": self.source,
        }

    def scaled(self, factor: float) -> "Court":
        return Court(self.corners_px * factor, self.confidence, self.source)


# Court points that can be clicked by hand, by short name, in court metres.
NAMED_POINTS = {
    "nl": (0, 0), "nr": (WIDTH, 0), "fr": (WIDTH, LENGTH), "fl": (0, LENGTH),            # floor corners
    "snl": (0, SERVICE_NEAR_Y), "snr": (WIDTH, SERVICE_NEAR_Y),                            # near service line at the side walls
    "sfl": (0, SERVICE_FAR_Y), "sfr": (WIDTH, SERVICE_FAR_Y),                              # far service line at the side walls
    "tn": (WIDTH / 2, SERVICE_NEAR_Y), "tf": (WIDTH / 2, SERVICE_FAR_Y),                   # where the centre line meets a service line
    "netl": (0, NET_Y), "netr": (WIDTH, NET_Y), "netc": (WIDTH / 2, NET_Y),                # under the net, on the floor
}


def parse_corners(text: str, scale: float = 1.0) -> Court:
    """Court from points clicked by hand (tools/calibrate.html), in source-video pixels.

    Two forms:
    * four floor corners, any order: "x,y;x,y;x,y;x,y". Only right when the
      camera looks along the court, since near and far are told apart by height;
    * four or more named points, for any camera angle or when a corner is out
      of the picture: "nl:x,y;snr:x,y;tn:x,y;fl:x,y". Names are in NAMED_POINTS.
    """
    parts = [p for p in text.replace(" ", "").strip(";").split(";") if p]
    try:
        if any(":" in p for p in parts):
            names = [p.split(":")[0].lower() for p in parts]
            px = np.array([[float(v) for v in p.split(":")[1].split(",")] for p in parts], dtype=np.float64)
            unknown = [n for n in names if n not in NAMED_POINTS]
            if unknown:
                raise ValueError(f"unknown point name {unknown[0]!r}; use {', '.join(NAMED_POINTS)}")
            if len(set(names)) < 4 or px.shape != (len(parts), 2):
                raise ValueError("at least four different named points are needed")
            m = np.array([NAMED_POINTS[n] for n in names], dtype=np.float64)
            Hinv, _ = cv2.findHomography(m, px * scale, 0)
            if Hinv is None or abs(np.linalg.det(Hinv)) < 1e-12:
                raise ValueError("these points do not fix the court (three of them are on one line?)")
            corners = cv2.perspectiveTransform(CORNERS_M.reshape(-1, 1, 2), Hinv).reshape(4, 2)
            return Court(corners, 1.0, "manual")
        pts = np.array([[float(v) for v in p.split(",")] for p in parts])
    except (ValueError, IndexError) as e:
        raise ValueError(f"Cannot read the court points {text!r}: {e}") from e
    if pts.shape != (4, 2):
        raise ValueError('Corners must be four points: "x,y;x,y;x,y;x,y"')
    return Court(order_corners(pts * scale), 1.0, "manual")


def order_corners(pts: np.ndarray) -> np.ndarray:
    pts = np.asarray(pts, dtype=np.float64).reshape(4, 2)
    by_y = pts[np.argsort(pts[:, 1])]
    far, near = by_y[:2], by_y[2:]
    far = far[np.argsort(far[:, 0])]
    near = near[np.argsort(near[:, 0])]
    return np.array([near[0], near[1], far[1], far[0]])


# --------------------------------------------------------------------------
# Automatic detection
# --------------------------------------------------------------------------

def background(frames: Sequence[np.ndarray]) -> np.ndarray:
    """Median of frames spread over the video: the court without the players."""
    return np.median(np.stack(frames), axis=0).astype(np.uint8)


def _turf_mask(bg: np.ndarray) -> Optional[np.ndarray]:
    """Pixels with the colour of the playing surface, read from the middle of the picture."""
    h, w = bg.shape[:2]
    hsv = cv2.cvtColor(cv2.GaussianBlur(bg, (5, 5), 0), cv2.COLOR_BGR2HSV)
    # The floor fills the lower middle of a behind-the-court view.
    patch = hsv[int(h * 0.55):int(h * 0.80), int(w * 0.35):int(w * 0.65)].reshape(-1, 3)
    sat = patch[:, 1]
    keep = patch[sat >= np.percentile(sat, 30)]        # ignore painted lines and glare
    if len(keep) < 100:
        return None
    hue = float(np.median(keep[:, 0]))
    s_med = float(np.median(keep[:, 1]))
    v_med = float(np.median(keep[:, 2]))
    if s_med < 40:                                      # grey floor: colour will not find it
        return None
    dh = np.abs(hsv[:, :, 0].astype(np.float32) - hue)
    dh = np.minimum(dh, 180 - dh)
    mask = (dh <= 12) & (hsv[:, :, 1] >= 0.45 * s_med) & (hsv[:, :, 2] >= 0.35 * v_med)
    return mask.astype(np.uint8) * 255


def _line_map(bg: np.ndarray) -> np.ndarray:
    """0..1 map of thin bright unsaturated strokes: the painted lines."""
    hsv = cv2.cvtColor(bg, cv2.COLOR_BGR2HSV)
    v = hsv[:, :, 2]
    k = max(9, int(bg.shape[0] / 60) | 1)
    top = cv2.morphologyEx(v, cv2.MORPH_TOPHAT, cv2.getStructuringElement(cv2.MORPH_RECT, (k, k)))
    white = (top.astype(np.float32) / 255.0) * (1.0 - hsv[:, :, 1].astype(np.float32) / 255.0)
    white = np.clip(white * 4.0, 0, 1)
    return white


def _quad_from_mask(mask: np.ndarray, seed: tuple[int, int]) -> Optional[np.ndarray]:
    n, labels, stats, _ = cv2.connectedComponentsWithStats(mask, 8)
    lab = labels[seed[1], seed[0]]
    if lab == 0:
        # take the biggest component near the seed
        ys, xs = np.nonzero(mask[max(0, seed[1] - 40):seed[1] + 40, max(0, seed[0] - 40):seed[0] + 40])
        if len(xs) == 0:
            return None
        lab = labels[max(0, seed[1] - 40) + ys[0], max(0, seed[0] - 40) + xs[0]]
    comp = (labels == lab).astype(np.uint8)
    cnts, _ = cv2.findContours(comp, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not cnts:
        return None
    hull = cv2.convexHull(max(cnts, key=cv2.contourArea))
    peri = cv2.arcLength(hull, True)
    for eps in np.linspace(0.01, 0.12, 23):
        approx = cv2.approxPolyDP(hull, eps * peri, True)
        if len(approx) == 4:
            return order_corners(approx.reshape(4, 2))
        if len(approx) < 4:
            break
    return None


class _Scorer:
    """How well a candidate set of corners explains the picture."""

    def __init__(self, turf: np.ndarray, lines: np.ndarray):
        self.h, self.w = turf.shape
        self.turf = cv2.GaussianBlur(turf.astype(np.float32) / 255.0, (0, 0), 3)
        self.turf_sharp = cv2.GaussianBlur(turf.astype(np.float32) / 255.0, (0, 0), 1.2)
        # Wide and narrow line maps: wide pulls a rough guess in, narrow fixes it.
        self.lines_wide = cv2.GaussianBlur(lines, (0, 0), 6)
        self.lines_wide /= max(1e-6, float(np.percentile(self.lines_wide[lines > 0.5], 50))) if (lines > 0.5).any() else 1.0
        self.lines_wide = np.clip(self.lines_wide, 0, 1)
        self.lines_narrow = np.clip(cv2.GaussianBlur(lines, (0, 0), 2) * 1.5, 0, 1)

    def _sample(self, img: np.ndarray, pts: np.ndarray) -> np.ndarray:
        x = np.clip(pts[:, 0], 0, self.w - 1).astype(np.float32)
        y = np.clip(pts[:, 1], 0, self.h - 1).astype(np.float32)
        return cv2.remap(img, x.reshape(-1, 1), y.reshape(-1, 1), cv2.INTER_LINEAR).ravel()

    def parts(self, corners: np.ndarray, narrow: int = 0) -> dict:
        corners = np.asarray(corners, dtype=np.float64).reshape(4, 2)
        try:
            Hinv = cv2.getPerspectiveTransform(CORNERS_M.astype(np.float32), corners.astype(np.float32))
        except cv2.error:
            return {"inside": 0.0, "outside": 1.0, "lines": 0.0}

        def proj(pm):
            return cv2.perspectiveTransform(np.asarray(pm, np.float64).reshape(-1, 1, 2), Hinv).reshape(-1, 2)

        # Turf inside the floor, and no turf just outside its edge. The first pass looks
        # well away from the edge (a rough guess still scores); the second hugs it.
        turf = self.turf_sharp if narrow else self.turf
        off_in, off_out = [(0.4, 0.6), (0.15, 0.15), (0.04, 0.04)][int(narrow)]
        gx, gy = np.meshgrid(np.linspace(0.4, WIDTH - 0.4, 14), np.linspace(0.4, LENGTH - 0.4, 28))
        inside = float(self._sample(self.turf, proj(np.c_[gx.ravel(), gy.ravel()])).mean())
        ring_in, ring_out = [], []
        t = np.linspace(0.02, 0.98, 60)
        for (x1, y1, x2, y2), (ox, oy) in zip(BOUNDARY_M, [(0, -1), (1, 0), (0, 1), (-1, 0)]):
            px = x1 + (x2 - x1) * t
            py = y1 + (y2 - y1) * t
            ring_out.append(self._sample(turf, proj(np.c_[px + ox * off_out, py + oy * off_out])))
            ring_in.append(self._sample(turf, proj(np.c_[px - ox * off_in, py - oy * off_in])))
        outside = float(np.concatenate(ring_out).mean())
        if narrow:
            inside = 0.5 * inside + 0.5 * float(np.concatenate(ring_in).mean())

        lm = self.lines_narrow if narrow else self.lines_wide
        vals = []
        for x1, y1, x2, y2 in FLOOR_LINES_M:
            ts = np.linspace(0.04, 0.96, 60)
            vals.append(float(self._sample(lm, proj(np.c_[x1 + (x2 - x1) * ts, y1 + (y2 - y1) * ts])).mean()))
        # The far service line is often hidden by the net: count the two clearest lines fully.
        vals.sort(reverse=True)
        line = (vals[0] + vals[1] + 0.5 * vals[2]) / 2.5
        return {"inside": inside, "outside": outside, "lines": line}

    def score(self, corners: np.ndarray, narrow: int = 0) -> float:
        p = self.parts(corners, narrow)
        return p["inside"] - p["outside"] + 1.5 * p["lines"]


def _plausible(c: np.ndarray, w: int, h: int) -> bool:
    c = c.reshape(4, 2)
    nl, nr, fr, fl = c
    near_w, far_w = nr[0] - nl[0], fr[0] - fl[0]
    depth = (nl[1] + nr[1]) / 2 - (fl[1] + fr[1]) / 2
    if near_w < 0.2 * w or far_w < 0.05 * w or depth < 0.1 * h:
        return False
    if far_w > near_w * 1.05:                 # the far end can never look wider
        return False
    if abs(nl[1] - nr[1]) > 0.25 * h or abs(fl[1] - fr[1]) > 0.25 * h:
        return False
    return cv2.isContourConvex(c.astype(np.float32).reshape(-1, 1, 2))


def detect_court(bg: np.ndarray) -> Optional[Court]:
    """Find the floor corners in an empty-court background picture.

    Returns None when no trustworthy fit is found; the caller then asks for
    the corners by hand.
    """
    from scipy.optimize import minimize

    h, w = bg.shape[:2]
    turf = _turf_mask(bg)
    if turf is None:
        return None
    lines = _line_map(bg)
    # Lines only count on or next to the playing surface.
    near_turf = cv2.dilate(turf, cv2.getStructuringElement(cv2.MORPH_RECT, (15, 15)))
    lines = lines * (near_turf > 0)
    scorer = _Scorer(turf, lines)
    seed = (w // 2, int(h * 0.68))

    # Starting guesses: the surface blob, closed with growing kernels so the net
    # tape, lines and wall frames do not cut it in pieces.
    starts: list[np.ndarray] = []
    for kx, ky in [(5, 5), (9, 15), (9, 31), (15, 51), (15, 81)]:
        ky = int(ky * h / 1080) | 1
        m = cv2.morphologyEx(turf, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_RECT, (kx, ky)))
        m = cv2.morphologyEx(m, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (9, 9)))
        q = _quad_from_mask(m, seed)
        if q is not None and _plausible(q, w, h) and not any(np.abs(q - s).max() < 6 for s in starts):
            starts.append(q)
    if not starts:
        return None

    best, best_score = None, -1e9
    for q in starts:
        # A blob cut at the net only shows the near half: also try it stretched to the far end.
        variants = [q]
        nl, nr, fr, fl = q
        # If q were only the near half (y 0..10), the far corners of the full court follow.
        try:
            Hhalf = cv2.getPerspectiveTransform(
                np.array([[0, 0], [WIDTH, 0], [WIDTH, NET_Y], [0, NET_Y]], np.float32), q.astype(np.float32))
            full = cv2.perspectiveTransform(CORNERS_M.reshape(-1, 1, 2), Hhalf.astype(np.float64)).reshape(4, 2)
            if _plausible(full, w, h):
                variants.append(full)
        except cv2.error:
            pass
        for v in variants:
            x0 = v.ravel().copy()

            def cost(x, narrow):
                if not _plausible(x, w, h):
                    return 10.0
                return -scorer.score(x.reshape(4, 2), narrow)

            # Coarse to fine: each pass looks closer to the floor's edge and at thinner lines.
            r = minimize(cost, x0, args=(0,), method="Powell", options={"xtol": 0.5, "ftol": 1e-4, "maxiter": 4000})
            for level in (1, 2):
                r = minimize(cost, r.x, args=(level,), method="Powell",
                             options={"xtol": 0.1, "ftol": 1e-5, "maxiter": 4000})
            s = -float(r.fun)
            if s > best_score and _plausible(r.x, w, h):
                best, best_score = r.x.reshape(4, 2).copy(), s
    if best is None:
        return None
    p = scorer.parts(best, narrow=1)
    conf = float(np.clip(min((p["inside"] - p["outside"]) / 0.6, p["lines"] / 0.45, 1.0), 0, 1))
    return Court(best, conf, "auto")


def draw_court(img: np.ndarray, court: Court, color=(0, 255, 255), thickness: int = 2) -> np.ndarray:
    """Draw the court model on a frame (to check a calibration by eye)."""
    out = img
    segs = list(BOUNDARY_M) + list(FLOOR_LINES_M) + [(0, NET_Y, WIDTH, NET_Y)]
    for x1, y1, x2, y2 in segs:
        a, b = court.to_image([[x1, y1], [x2, y2]])
        cv2.line(out, tuple(np.round(a).astype(int)), tuple(np.round(b).astype(int)), color, thickness, cv2.LINE_AA)
    for i, p in enumerate(court.corners_px):
        cv2.circle(out, tuple(np.round(p).astype(int)), 7, (0, 0, 255), -1, cv2.LINE_AA)
    return out
