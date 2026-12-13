"""Video reading and writing.

Frames are decoded with OpenCV and scaled once to a fixed working height, so
every later step (ball sizes, thresholds, drawing) can assume the same scale
whatever the camera recorded. Writing goes through ffmpeg when it is installed
(small, sharp H.264 that plays everywhere, with the original sound kept) and
falls back to OpenCV's own writer when it is not.
"""
from __future__ import annotations

import shutil
import subprocess
from dataclasses import dataclass
from pathlib import Path
from typing import Iterator, Optional

import cv2
import numpy as np

WORK_HEIGHT = 1080


@dataclass
class VideoInfo:
    path: str
    fps: float
    frame_count: int
    src_width: int
    src_height: int
    width: int   # working size
    height: int

    @property
    def scale(self) -> float:
        """Working pixels per source pixel."""
        return self.height / self.src_height


def probe(path: str | Path, work_height: int = WORK_HEIGHT) -> VideoInfo:
    cap = cv2.VideoCapture(str(path))
    if not cap.isOpened():
        raise FileNotFoundError(f"Cannot open video: {path}")
    fps = cap.get(cv2.CAP_PROP_FPS) or 30.0
    n = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    w = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH))
    h = int(cap.get(cv2.CAP_PROP_FRAME_HEIGHT))
    cap.release()
    if w <= 0 or h <= 0:
        raise ValueError(f"Video has no readable frames: {path}")
    if not 1.0 <= fps <= 480.0:
        fps = 30.0
    wh = work_height
    ww = int(round(w * wh / h / 2)) * 2
    return VideoInfo(str(path), float(fps), n, w, h, ww, wh)


def _fit(frame: np.ndarray, info: VideoInfo) -> np.ndarray:
    """Scale a decoded frame to the working size."""
    shrink = frame.shape[0] > info.height
    return cv2.resize(frame, (info.width, info.height), interpolation=cv2.INTER_AREA if shrink else cv2.INTER_LINEAR)


class Stabilizer:
    """Lines every frame up with one reference frame.

    A phone clipped to the fence shakes when the ball hits the glass, and a
    tripod gets nudged. The rest of the analysis needs a still picture, so
    fixed points of the reference frame are followed into each frame and the
    frame is shifted, turned and scaled back onto the reference.
    """

    SCALE = 0.5

    def __init__(self, reference: np.ndarray):
        self.h, self.w = reference.shape[:2]
        self.ref = self._small(reference)
        pts = cv2.goodFeaturesToTrack(self.ref, maxCorners=400, qualityLevel=0.01, minDistance=12, blockSize=7)
        self.pts = pts if pts is not None else np.zeros((0, 1, 2), np.float32)
        self.M = np.array([[1, 0, 0], [0, 1, 0]], np.float64)   # frame -> reference, working pixels
        self.moved = 0          # frames that needed moving
        self.lost = 0           # frames where the camera could not be followed
        self.frames = 0
        self.max_shift = 0.0

    def _small(self, frame: np.ndarray) -> np.ndarray:
        g = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
        return cv2.resize(g, None, fx=self.SCALE, fy=self.SCALE, interpolation=cv2.INTER_AREA)

    def align(self, frame: np.ndarray) -> np.ndarray:
        self.frames += 1
        if len(self.pts) < 12:
            return frame
        cur = self._small(frame)
        # start the search from where the camera was in the last frame
        Minv = cv2.invertAffineTransform(self.M)
        guess = (cv2.transform(self.pts / self.SCALE, Minv) * self.SCALE).astype(np.float32)
        nxt, ok, _ = cv2.calcOpticalFlowPyrLK(self.ref, cur, self.pts, guess.copy(), winSize=(21, 21), maxLevel=3,
                                              flags=cv2.OPTFLOW_USE_INITIAL_FLOW)
        good = ok.ravel() == 1
        M = None
        if good.sum() >= 12:
            M, inl = cv2.estimateAffinePartial2D(nxt[good] / self.SCALE, self.pts[good] / self.SCALE,
                                                 method=cv2.RANSAC, ransacReprojThreshold=2.0)
            if M is not None and (inl is None or inl.sum() < max(10, 0.3 * good.sum())):
                M = None
        if M is None:
            self.lost += 1          # keep the last known position
        else:
            self.M = M
        corners = np.array([[[0, 0]], [[self.w, 0]], [[0, self.h]], [[self.w, self.h]]], np.float64)
        shift = float(np.abs(cv2.transform(corners, self.M) - corners).max())
        self.max_shift = max(self.max_shift, shift)
        if shift < 0.35:
            return frame
        self.moved += 1
        return cv2.warpAffine(frame, self.M, (self.w, self.h), flags=cv2.INTER_LINEAR,
                              borderMode=cv2.BORDER_REPLICATE)

    def summary(self) -> dict:
        n = max(self.frames, 1)
        return {"frames_moved_share": round(self.moved / n, 3), "frames_lost_share": round(self.lost / n, 3),
                "max_shift_px": round(self.max_shift, 1)}


def read_frame(info: VideoInfo, index: int) -> np.ndarray:
    cap = cv2.VideoCapture(info.path)
    cap.set(cv2.CAP_PROP_POS_FRAMES, int(index))
    ok, frame = cap.read()
    cap.release()
    if not ok:
        raise ValueError(f"Could not read frame {index} of {info.path}")
    if frame.shape[0] != info.height or frame.shape[1] != info.width:
        frame = _fit(frame, info)
    return frame


def read_frames(
    info: VideoInfo, start: int = 0, end: Optional[int] = None, stabilizer: Optional[Stabilizer] = None
) -> Iterator[tuple[int, np.ndarray]]:
    """Yield (frame index, BGR frame at working size), lined up with the reference if a stabilizer is given."""
    cap = cv2.VideoCapture(info.path)
    if start > 0:
        cap.set(cv2.CAP_PROP_POS_FRAMES, start)
    i = start
    try:
        while end is None or i < end:
            ok, frame = cap.read()
            if not ok:
                break
            if frame.shape[0] != info.height or frame.shape[1] != info.width:
                frame = _fit(frame, info)
            if stabilizer is not None:
                frame = stabilizer.align(frame)
            yield i, frame
            i += 1
    finally:
        cap.release()


def sample_frames(info: VideoInfo, count: int = 25, start: int = 0, end: Optional[int] = None,
                  stabilizer: Optional[Stabilizer] = None) -> list[np.ndarray]:
    """Evenly spaced frames, used to build the empty-court background."""
    last = info.frame_count if end is None else min(end, info.frame_count)
    last = max(last, start + 1)
    idxs = np.linspace(start, last - 1, num=min(count, last - start)).astype(int)
    cap = cv2.VideoCapture(info.path)
    out = []
    for i in idxs:
        cap.set(cv2.CAP_PROP_POS_FRAMES, int(i))
        ok, frame = cap.read()
        if not ok:
            continue
        if frame.shape[0] != info.height or frame.shape[1] != info.width:
            frame = _fit(frame, info)
        if stabilizer is not None:
            frame = stabilizer.align(frame)
        out.append(frame)
    cap.release()
    if not out:
        raise ValueError(f"Could not read any frame from {info.path}")
    return out


class VideoWriter:
    """H.264 writer. Uses ffmpeg if present, else OpenCV's mp4v."""

    def __init__(self, path: str | Path, width: int, height: int, fps: float,
                 crf: int = 18, audio_from: Optional[str] = None, audio_start: float = 0.0):
        self.path = str(path)
        self.width, self.height = width, height
        self.proc = None
        self.cv = None
        ffmpeg = shutil.which("ffmpeg")
        if ffmpeg:
            cmd = [ffmpeg, "-y", "-loglevel", "error",
                   "-f", "rawvideo", "-pix_fmt", "bgr24", "-s", f"{width}x{height}",
                   "-r", f"{fps:.6f}", "-i", "-"]
            if audio_from:
                cmd += ["-ss", f"{audio_start:.3f}", "-i", audio_from, "-map", "0:v:0", "-map", "1:a:0?",
                        "-c:a", "aac", "-b:a", "128k", "-shortest"]
            cmd += ["-c:v", "libx264", "-preset", "medium", "-crf", str(crf),
                    "-pix_fmt", "yuv420p", "-movflags", "+faststart", self.path]
            self.proc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
        else:
            self.cv = cv2.VideoWriter(self.path, cv2.VideoWriter_fourcc(*"mp4v"), fps, (width, height))

    def write(self, frame: np.ndarray) -> None:
        if frame.shape[1] != self.width or frame.shape[0] != self.height:
            frame = cv2.resize(frame, (self.width, self.height))
        if self.proc is not None:
            self.proc.stdin.write(np.ascontiguousarray(frame).tobytes())
        else:
            self.cv.write(frame)

    def close(self) -> None:
        if self.proc is not None:
            self.proc.stdin.close()
            code = self.proc.wait()
            if code != 0:
                raise RuntimeError(f"ffmpeg failed writing {self.path} (exit {code})")
        elif self.cv is not None:
            self.cv.release()

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        self.close()
