"""Drawing: the annotated camera view and the top-down mini court beside it."""
from __future__ import annotations

from typing import Optional, Sequence

import cv2
import numpy as np

from . import court as C

# BGR. Near team blue, far team red (as PadelPop's Blue and Red), one shade per player.
PLAYER_COLORS = [(255, 170, 40), (255, 220, 130), (70, 70, 240), (150, 150, 255)]
BALL_COLOR = (60, 255, 230)
PANEL_BG = (28, 24, 20)
TURF = (150, 70, 20)
FONT = cv2.FONT_HERSHEY_SIMPLEX
SKELETON = [(5, 7), (7, 9), (6, 8), (8, 10), (5, 6), (5, 11), (6, 12), (11, 12), (11, 13), (13, 15), (12, 14), (14, 16)]


def _text(img, s, org, scale=0.55, color=(255, 255, 255), thick=1):
    cv2.putText(img, s, org, FONT, scale, (0, 0, 0), thick + 2, cv2.LINE_AA)
    cv2.putText(img, s, org, FONT, scale, color, thick, cv2.LINE_AA)


def draw_frame(frame: np.ndarray, court: C.Court, boxes: np.ndarray, kps: Optional[np.ndarray],
               names: Sequence[str], ball_trail: np.ndarray, ball_now: Optional[np.ndarray],
               hit_flash: Optional[tuple[int, float]] = None, skeleton: bool = True) -> np.ndarray:
    """Overlay on the camera picture. boxes: 4 x 4 (NaN = unseen); ball_trail: N x 2 recent positions."""
    out = frame
    overlay = out.copy()
    C.draw_court(overlay, court, (255, 255, 255), 1)
    cv2.addWeighted(overlay, 0.35, out, 0.65, 0, out)
    for p in range(len(boxes)):
        b = boxes[p]
        if np.isnan(b[0]):
            continue
        col = PLAYER_COLORS[p]
        x1, y1, x2, y2 = [int(round(v)) for v in b]
        if skeleton and kps is not None and not np.isnan(kps[p, 0, 0]):
            k = kps[p]
            for a, c in SKELETON:
                if k[a, 2] > 0.4 and k[c, 2] > 0.4:
                    cv2.line(out, (int(k[a, 0]), int(k[a, 1])), (int(k[c, 0]), int(k[c, 1])), col, 2, cv2.LINE_AA)
        # a floor ring under the feet reads better than a box round the body
        cx, w = (x1 + x2) // 2, max(14, (x2 - x1) // 2)
        cv2.ellipse(out, (cx, y2), (w, max(5, w // 3)), 0, 0, 360, col, 2, cv2.LINE_AA)
        label = names[p]
        (tw, th), _ = cv2.getTextSize(label, FONT, 0.55, 1)
        ly = max(th + 8, y1 - 8)
        cv2.rectangle(out, (cx - tw // 2 - 5, ly - th - 6), (cx + tw // 2 + 5, ly + 4), col, -1, cv2.LINE_AA)
        cv2.putText(out, label, (cx - tw // 2, ly - 2), FONT, 0.55, (20, 20, 20), 1, cv2.LINE_AA)
    n = len(ball_trail)
    for i in range(1, n):
        a, b = ball_trail[i - 1], ball_trail[i]
        if np.isnan(a[0]) or np.isnan(b[0]):
            continue
        t = i / n
        cv2.line(out, (int(a[0]), int(a[1])), (int(b[0]), int(b[1])), BALL_COLOR, max(1, int(1 + 3 * t)), cv2.LINE_AA)
    if ball_now is not None and not np.isnan(ball_now[0]):
        c = (int(round(ball_now[0])), int(round(ball_now[1])))
        cv2.circle(out, c, 9, BALL_COLOR, 2, cv2.LINE_AA)
        cv2.circle(out, c, 2, BALL_COLOR, -1, cv2.LINE_AA)
    if hit_flash is not None:
        p, strength = hit_flash
        b = boxes[p]
        if not np.isnan(b[0]):
            c = (int((b[0] + b[2]) / 2), int((b[1] + b[3]) / 2))
            r = int((b[3] - b[1]) * (0.55 + 0.4 * (1 - strength)))
            cv2.circle(out, c, r, PLAYER_COLORS[p], max(1, int(4 * strength)), cv2.LINE_AA)
    return out


class MiniCourt:
    """Top-down court with players, ball and live numbers, drawn in a side panel."""

    def __init__(self, panel_w: int, panel_h: int):
        self.w, self.h = panel_w, panel_h
        pad = int(panel_w * 0.09)
        self.scale = min((panel_w - 2 * pad) / C.WIDTH, (panel_h * 0.62 - 2 * pad) / C.LENGTH)
        self.cw, self.ch = int(C.WIDTH * self.scale), int(C.LENGTH * self.scale)
        self.x0 = (panel_w - self.cw) // 2
        self.y0 = pad + 34
        self.base = self._base()

    def pt(self, m) -> tuple[int, int]:
        """Court metres to panel pixels. The near end (y = 0) is at the bottom, like the camera view."""
        return (int(round(self.x0 + m[0] * self.scale)), int(round(self.y0 + (C.LENGTH - m[1]) * self.scale)))

    def _base(self) -> np.ndarray:
        img = np.full((self.h, self.w, 3), PANEL_BG, np.uint8)
        cv2.rectangle(img, self.pt((0, C.LENGTH)), self.pt((C.WIDTH, 0)), TURF, -1)
        white = (245, 245, 245)
        cv2.rectangle(img, self.pt((0, C.LENGTH)), self.pt((C.WIDTH, 0)), white, 2, cv2.LINE_AA)
        for x1, y1, x2, y2 in C.FLOOR_LINES_M:
            cv2.line(img, self.pt((x1, y1)), self.pt((x2, y2)), white, 2, cv2.LINE_AA)
        a, b = self.pt((0, C.NET_Y)), self.pt((C.WIDTH, C.NET_Y))
        cv2.line(img, (a[0] - 6, a[1]), (b[0] + 6, b[1]), (200, 200, 200), 3, cv2.LINE_AA)
        cv2.putText(img, "PADEL ANALYZER", (self.x0, self.y0 - 14), FONT, 0.6, BALL_COLOR, 2, cv2.LINE_AA)
        return img

    def draw(self, pos: np.ndarray, trails: np.ndarray, ball_m: Optional[np.ndarray], ball_trail_m: np.ndarray,
             names: Sequence[str], lines: Sequence[tuple[str, tuple[int, int, int]]]) -> np.ndarray:
        """pos: 4 x 2 metres; trails: N x 4 x 2; lines: text rows under the court."""
        img = self.base.copy()
        n = len(trails)
        for p in range(pos.shape[0]):
            col = PLAYER_COLORS[p]
            for i in range(1, n):
                a, b = trails[i - 1, p], trails[i, p]
                if np.isnan(a[0]) or np.isnan(b[0]):
                    continue
                cv2.line(img, self.pt(a), self.pt(b), col, 1, cv2.LINE_AA)
        for i in range(1, len(ball_trail_m)):
            a, b = ball_trail_m[i - 1], ball_trail_m[i]
            if np.isnan(a[0]) or np.isnan(b[0]):
                continue
            cv2.line(img, self.pt(a), self.pt(b), BALL_COLOR, 1, cv2.LINE_AA)
        for p in range(pos.shape[0]):
            if np.isnan(pos[p, 0]):
                continue
            c = self.pt(np.clip(pos[p], [-0.5, -0.5], [C.WIDTH + 0.5, C.LENGTH + 0.5]))
            cv2.circle(img, c, 11, PLAYER_COLORS[p], -1, cv2.LINE_AA)
            cv2.circle(img, c, 11, (20, 20, 20), 1, cv2.LINE_AA)
            cv2.putText(img, str(p + 1), (c[0] - 5, c[1] + 5), FONT, 0.45, (20, 20, 20), 1, cv2.LINE_AA)
        if ball_m is not None and not np.isnan(ball_m[0]):
            cv2.circle(img, self.pt(ball_m), 5, BALL_COLOR, -1, cv2.LINE_AA)
            cv2.circle(img, self.pt(ball_m), 5, (20, 20, 20), 1, cv2.LINE_AA)
        y = self.y0 + self.ch + 36
        for s, col in lines:
            # plain text: the panel is dark, an outline would only smudge the digits
            cv2.putText(img, s, (self.x0 - 8, y), FONT, 0.5, col, 1, cv2.LINE_AA)
            y += 24
        return img


def heatmap_image(h: np.ndarray, width: int = 300, color: tuple[int, int, int] = (60, 255, 230)) -> np.ndarray:
    """A court picture with a heatmap (as made by stats.heatmap) on it."""
    scale = width / C.WIDTH
    wh, ht = width, int(C.LENGTH * scale)
    img = np.full((ht, wh, 3), TURF, np.uint8)
    heat = cv2.resize(h, (wh, ht), interpolation=cv2.INTER_CUBIC)
    heat = np.clip(heat, 0, 1) ** 0.6
    lut = cv2.applyColorMap((heat * 255).astype(np.uint8), cv2.COLORMAP_INFERNO)
    a = heat[:, :, None]
    img = (img * (1 - a) + lut * a).astype(np.uint8)
    white = (245, 245, 245)

    def pt(m):
        return (int(round(m[0] * scale)), int(round((C.LENGTH - m[1]) * scale)))

    cv2.rectangle(img, (0, 0), (wh - 1, ht - 1), white, 2)
    for x1, y1, x2, y2 in C.FLOOR_LINES_M:
        cv2.line(img, pt((x1, y1)), pt((x2, y2)), white, 1, cv2.LINE_AA)
    cv2.line(img, pt((0, C.NET_Y)), pt((C.WIDTH, C.NET_Y)), (200, 200, 200), 2, cv2.LINE_AA)
    return img
