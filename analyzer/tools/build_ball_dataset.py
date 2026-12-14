"""Make training patches for the ball model from a labelled video.

Works with PadelTracker100 (https://zenodo.org/records/14653706, CC BY 4.0):
a match video plus its COCO file of ball boxes. For every frame the analyzer's
own candidate finder runs; candidates on the labelled ball become positives,
a few of the others negatives. Output: one .npz with 32x32x9 patches.

    python tools/build_ball_dataset.py 2022_BCN_FinalF_1.mp4 labels/2022_BCN_FinalF_1_ball.json f1.npz
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from padel_analyzer import ball as B, court as C, video as V  # noqa: E402


def load_ball_labels(path: str) -> dict[int, tuple[float, float]]:
    d = json.load(open(path))
    frame = {im["id"]: int(im["file_name"].split("_")[1].split(".")[0]) for im in d["images"]}
    ball_id = next(c["id"] for c in d["categories"] if c["name"].lower() == "ball")
    out = {}
    for a in d["annotations"]:
        if a["category_id"] == ball_id:
            x, y, w, h = a["bbox"]
            out[frame[a["image_id"]]] = (x + w / 2, y + h / 2)
    return out


def is_positive(c: B.Candidate, gx: float, gy: float) -> bool:
    if np.hypot(c.x - gx, c.y - gy) <= 10:
        return True
    return abs(c.x - gx) <= c.w / 2 + 5 and abs(c.y - gy) <= c.h / 2 + 5


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("video")
    ap.add_argument("labels")
    ap.add_argument("out")
    ap.add_argument("--negatives", type=int, default=3, help="negatives kept per frame")
    ap.add_argument("--start", type=int, default=0)
    ap.add_argument("--end", type=int)
    ap.add_argument("--corners")
    args = ap.parse_args()

    gt = load_ball_labels(args.labels)
    info = V.probe(args.video)
    court = C.parse_corners(args.corners, info.scale) if args.corners else C.detect_court(C.background(V.sample_frames(info, 25)))
    if court is None:
        sys.exit("Court not found; pass --corners")
    print("court", court.to_dict(), flush=True)
    finder = B.CandidateFinder(court.play_region_mask((info.height, info.width)))
    rng = np.random.default_rng(0)
    X, Y, F, XY = [], [], [], []
    distinct: list[tuple[int, np.ndarray]] = []
    n_gt = n_found = 0
    for i, frame in V.read_frames(info, args.start, args.end):
        if distinct and B.is_duplicate(frame, distinct[-1][1]):
            continue
        distinct.append((i, frame))
        distinct = distinct[-3:]
        if len(distinct) < 3:
            continue
        j = distinct[1][0]
        trio = (distinct[0][1], distinct[1][1], distinct[2][1])
        cs = finder.find(*trio)
        pos, neg = [], []
        if j in gt:
            n_gt += 1
            gx, gy = gt[j][0] * info.scale, gt[j][1] * info.scale
            for c in cs:
                (pos if is_positive(c, gx, gy) else neg).append(c)
            n_found += bool(pos)
            # only the candidate closest to the label is a sure positive; drop other near ones
            if len(pos) > 1:
                pos.sort(key=lambda c: np.hypot(c.x - gx, c.y - gy))
                pos = pos[:1]
        else:
            neg = cs
        if len(neg) > args.negatives:
            # half random, half the strongest movers (the hard ones)
            neg.sort(key=lambda c: -c.motion)
            hard = neg[:args.negatives * 3]
            pick = list(rng.choice(len(hard), size=min(len(hard), (args.negatives + 1) // 2), replace=False))
            rest = [c for k, c in enumerate(neg) if k not in pick]
            neg = [hard[k] for k in pick] + [rest[k] for k in rng.choice(len(rest), size=args.negatives // 2, replace=False)]
        for c, lab in [(c, 1) for c in pos] + [(c, 0) for c in neg]:
            X.append(B.extract_patch(trio, c.x, c.y))
            Y.append(lab)
            F.append(j)
            XY.append((c.x, c.y))
        if len(distinct) and i % 3000 == 0:
            print(f"frame {i}: {len(X)} patches, {sum(Y)} positives, label recall {n_found / max(n_gt, 1):.3f}", flush=True)
    np.savez(args.out, x=np.asarray(X, np.uint8), y=np.asarray(Y, np.uint8), frame=np.asarray(F, np.int32),
             xy=np.asarray(XY, np.float32))
    print(f"saved {len(X)} patches ({sum(Y)} positives), label recall {n_found / max(n_gt, 1):.3f}")


if __name__ == "__main__":
    main()
