"""Measure the analyzer against PadelTracker100 labels.

    python tools/evaluate.py VIDEO --labels LABELS_DIR --name 2022_BCN_FinalF_1 --start 1200 --end 1320

Prints how often the ball is found and how close, how many players are found,
and how many labelled shots are detected.
"""
from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from padel_analyzer import pipeline  # noqa: E402
from tools.build_ball_dataset import load_ball_labels  # noqa: E402


def load_players(path: str, lo: int, hi: int) -> dict[int, list[tuple[list[float], list[float]]]]:
    """Per frame: (box, ankle point) of every labelled player. Boxes are the extent of the labelled joints."""
    d = json.load(open(path))
    frame = {im["id"]: int(im["file_name"].split("_")[1].split(".")[0]) for im in d["images"]}
    out: dict = {}
    for a in d["annotations"]:
        f = frame[a["image_id"]]
        if lo <= f < hi:
            x, y, w, h = a["bbox"]
            k = a.get("keypoints") or []
            ankle = [(k[45] + k[48]) / 2, max(k[46], k[49])] if len(k) >= 51 else [x + w / 2, y + h]
            out.setdefault(f, []).append(([x, y, x + w, y + h], ankle))
    return out


def load_shots(path: str) -> list[tuple[int, int, str]]:
    rows = list(csv.reader(open(path), delimiter=";"))[1:]
    runs: list[list] = []
    for name, has, cat in rows:
        f = int(name.split("_")[1].split(".")[0])
        if has != "1":
            continue
        if runs and runs[-1][2] == cat and f == runs[-1][1] + 1:
            runs[-1][1] = f
        else:
            runs.append([f, f, cat])
    return [(a, b, c) for a, b, c in runs]


def iou(a, b) -> float:
    x1, y1, x2, y2 = max(a[0], b[0]), max(a[1], b[1]), min(a[2], b[2]), min(a[3], b[3])
    inter = max(0.0, x2 - x1) * max(0.0, y2 - y1)
    return inter / ((a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter + 1e-9)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("video")
    ap.add_argument("--labels", required=True)
    ap.add_argument("--name", required=True, help="label file prefix, e.g. 2022_BCN_FinalF_1")
    ap.add_argument("--start", type=float, default=0.0, help="seconds")
    ap.add_argument("--end", type=float)
    ap.add_argument("--quality", default="high")
    ap.add_argument("--ball-weights")
    ap.add_argument("--no-players", action="store_true")
    ap.add_argument("--json")
    ap.add_argument("--dump", help="save the whole analysis (pickle) to tune the later steps without re-running")
    args = ap.parse_args()

    a = pipeline.analyze(args.video, args.quality, None, args.start, args.end, ball_weights=args.ball_weights)
    lo, hi = a.start, a.end
    s = a.info.scale
    lab = Path(args.labels)
    res: dict = {"frames": [lo, hi], "run": a.timing}

    gt = load_ball_labels(str(lab / f"{args.name}_ball.json"))
    for tol in (15, 30):
        tp = wrong = miss = fp = 0
        for f in range(lo, hi):
            p = a.ball[f - lo]
            seen = not np.isnan(p[0])
            if f in gt:
                if not seen:
                    miss += 1
                elif np.hypot(p[0] - gt[f][0] * s, p[1] - gt[f][1] * s) <= tol * a.info.height / 1080:
                    tp += 1
                else:
                    wrong += 1
            elif seen:
                fp += 1
        n = tp + wrong + miss
        res[f"ball@{tol}px"] = {"labelled_frames": n, "recall": round(tp / max(n, 1), 4),
                                "precision": round(tp / max(tp + wrong + fp, 1), 4),
                                "wrong_place": wrong, "missed": miss, "seen_where_no_label": fp}
    errs = [np.hypot(a.ball[f - lo, 0] - gt[f][0] * s, a.ball[f - lo, 1] - gt[f][1] * s)
            for f in range(lo, hi) if f in gt and not np.isnan(a.ball[f - lo, 0])]
    if errs:
        res["ball_error_px"] = {"median": round(float(np.median(errs)), 1), "p90": round(float(np.percentile(errs, 90)), 1)}

    if not args.no_players:
        labelled = load_players(str(lab / f"{args.name}_pose.json"), lo, hi)
        found = total = 0
        errs_m = []
        for f, people in labelled.items():
            mine = [(b, k) for b, k in zip(a.boxes[f - lo], a.kps[f - lo]) if not np.isnan(b[0])]
            for g, ankle in people:
                g = [v * s for v in g]
                total += 1
                cx, cy = (g[0] + g[2]) / 2, (g[1] + g[3]) / 2
                # the labelled box hugs the joints, the detector's box the whole body: ask for overlap, not equality
                hit = [(b, k) for b, k in mine if b[0] <= cx <= b[2] and b[1] <= cy <= b[3] and iou(g, b) >= 0.3]
                if not hit:
                    continue
                found += 1
                b, k = max(hit, key=lambda bk: iou(g, bk[0]))
                if not np.isnan(k[15, 0]) and k[15, 2] > 0.5 and k[16, 2] > 0.5:
                    gm = a.court.to_court([[ankle[0] * s, ankle[1] * s]])[0]
                    bm = a.court.to_court([[(k[15, 0] + k[16, 0]) / 2, max(k[15, 1], k[16, 1])]])[0]
                    errs_m.append(float(np.linalg.norm(gm - bm)))
        res["players"] = {"labelled": total, "found": round(found / max(total, 1), 4),
                          "ankle_error_m_median": round(float(np.median(errs_m)), 2) if errs_m else None,
                          "ankle_error_m_p90": round(float(np.percentile(errs_m, 90)), 2) if errs_m else None}

    shots = [(a_, b_, c) for a_, b_, c in load_shots(str(lab / f"{args.name}_shots.csv")) if lo <= a_ and b_ < hi]
    if shots:
        hits = sorted(e.frame + lo for e in a.events if e.kind == "hit")
        used = set()
        matched = 0
        for a_, b_, _ in shots:
            k = next((i for i, h in enumerate(hits) if i not in used and a_ - 6 <= h <= b_ + 6), None)
            if k is not None:
                used.add(k)
                matched += 1
        last = shots[-1][1]
        in_range = [h for h in hits if h <= last + 6]
        res["shots"] = {"labelled": len(shots), "detected": len(in_range), "matched": matched,
                        "recall": round(matched / len(shots), 3),
                        "precision": round(matched / max(len(in_range), 1), 3)}
    print(json.dumps(res, indent=1))
    if args.json:
        Path(args.json).write_text(json.dumps(res, indent=1))
    if args.dump:
        import pickle
        pickle.dump(a, open(args.dump, "wb"))


if __name__ == "__main__":
    main()
