"""Command line: python -m padel_analyzer match.mp4"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

from . import pipeline, __version__
from .players import PRESETS


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(
        prog="padel_analyzer",
        description="Analyse a padel match filmed by one fixed camera behind the court: "
                    "players, ball, a top-down mini court, shots, rallies, distances and heatmaps.")
    ap.add_argument("video", help="the match video (mp4, mov, ...)")
    ap.add_argument("-o", "--out", help="output folder (default: <video name>_analysis next to the video)")
    ap.add_argument("--quality", choices=sorted(PRESETS), default="high",
                    help="fast: quickest on a laptop. high (default). max: bigger player model on every frame, for a GPU")
    ap.add_argument("--corners", help="court points marked by hand with tools/calibrate.html, for a court that is "
                                      "not found or an unusual camera angle (paste the text the page gives)")
    ap.add_argument("--no-stabilize", action="store_true", help="skip the camera-shake correction (tripod on solid ground)")
    ap.add_argument("--start", type=float, default=0.0, help="start at this second")
    ap.add_argument("--end", type=float, help="stop at this second")
    ap.add_argument("--names", help='player names, near-left, near-right, far-left, far-right: "Ana,Bea,Carla,Dani"')
    ap.add_argument("--no-video", action="store_true", help="numbers and report only, no annotated video")
    ap.add_argument("--check-court", action="store_true", help="only find the court and save calibration.jpg")
    ap.add_argument("--device", help="cpu, cuda:0 or mps (default: the best one found)")
    ap.add_argument("--ball-weights", help="another ball model file")
    ap.add_argument("--version", action="version", version=__version__)
    args = ap.parse_args(argv)

    video = Path(args.video)
    if not video.exists():
        print(f"No such file: {video}", file=sys.stderr)
        return 2
    out = Path(args.out) if args.out else video.with_name(video.stem + "_analysis")
    names = None
    if args.names:
        names = [n.strip() for n in args.names.split(",")]
        if len(names) != 4 or not all(names):
            print("--names needs four names separated by commas.", file=sys.stderr)
            return 2
    try:
        if args.check_court:
            from . import video as V
            info = V.probe(video)
            s = int(args.start * info.fps)
            e = None if args.end is None else int(args.end * info.fps)
            court = pipeline.find_court(info, args.corners, s, e, out, stabilize=not args.no_stabilize)
            print(f"Court found ({court.source}, confidence {court.confidence:.2f}). Check {out / 'calibration.jpg'}: "
                  "the yellow lines should sit on the court's lines.")
            return 0
        a = pipeline.analyze(video, args.quality, args.corners, args.start, args.end, names, args.device, out,
                             args.ball_weights, stabilize=not args.no_stabilize)
        pipeline.write_outputs(a, out, video=not args.no_video)
    except pipeline.CourtNotFound as e:
        print(str(e), file=sys.stderr)
        return 3
    except (ValueError, FileNotFoundError) as e:
        print(str(e), file=sys.stderr)
        return 2
    print(f"Done. Open {out / 'report.html'}" + ("" if args.no_video else f" and {out / 'analysis.mp4'}"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
