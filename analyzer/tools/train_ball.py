"""Train the small ball model on patches made by build_ball_dataset.py.

    python tools/train_ball.py --train m1.npz f1_a.npz --val f1_b.npz --out padel_analyzer/weights/ball_patch.pt

Runs on a laptop processor in minutes; no GPU needed.
"""
from __future__ import annotations

import argparse
import sys
import time
from pathlib import Path

import numpy as np
import torch
import torch.nn as nn

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from padel_analyzer import ball as B  # noqa: E402


def load(paths):
    xs, ys = [], []
    for p in paths:
        d = np.load(p)
        xs.append(d["x"])
        ys.append(d["y"])
    return np.concatenate(xs), np.concatenate(ys)


def augment(x: torch.Tensor, rng: torch.Generator) -> torch.Tensor:
    """x: N x 9 x 32 x 32 in 0..1. The same change is applied to the three frames of a patch."""
    n = x.shape[0]
    flip = torch.rand(n, generator=rng) < 0.5
    x = torch.where(flip[:, None, None, None], x.flip(3), x)
    vflip = torch.rand(n, generator=rng) < 0.15
    x = torch.where(vflip[:, None, None, None], x.flip(2), x)
    # time runs backwards just as well: swap previous and next frame
    rev = torch.rand(n, generator=rng) < 0.5
    x = torch.where(rev[:, None, None, None], torch.cat([x[:, 6:9], x[:, 3:6], x[:, 0:3]], 1), x)
    # other courts, other light: gain per colour channel, shared by the three frames
    gain = 0.75 + 0.5 * torch.rand(n, 3, 1, 1, generator=rng)
    x = x * gain.repeat(1, 3, 1, 1)
    # other court colours: sometimes swap the colour channels round
    perm = torch.rand(n, generator=rng) < 0.25
    if perm.any():
        order = torch.randperm(3, generator=rng)
        idx = torch.cat([order, order + 3, order + 6])
        x = torch.where(perm[:, None, None, None], x[:, idx], x)
    bright = 0.15 * (torch.rand(n, 1, 1, 1, generator=rng) - 0.5)
    x = (x + bright).clamp_(0, 1)
    # a few pixels of shift
    dx, dy = int(torch.randint(-2, 3, (1,), generator=rng)), int(torch.randint(-2, 3, (1,), generator=rng))
    x = torch.roll(x, (dy, dx), (2, 3))
    return x


def evaluate(net, x, y, bs=4096):
    net.eval()
    out = []
    with torch.inference_mode():
        for i in range(0, len(x), bs):
            t = torch.from_numpy(x[i:i + bs]).permute(0, 3, 1, 2).float().div_(255)
            out.append(torch.sigmoid(net(t)).squeeze(1).numpy())
    p = np.concatenate(out)
    res = {}
    for thr in (0.3, 0.5, 0.7):
        tp = ((p >= thr) & (y == 1)).sum()
        res[thr] = (tp / max((p >= thr).sum(), 1), tp / max((y == 1).sum(), 1))
    return p, res


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--train", nargs="+", required=True)
    ap.add_argument("--val", nargs="*", default=[])
    ap.add_argument("--out", default=str(B.WEIGHTS))
    ap.add_argument("--epochs", type=int, default=8)
    ap.add_argument("--batch", type=int, default=512)
    ap.add_argument("--lr", type=float, default=2e-3)
    args = ap.parse_args()

    torch.manual_seed(0)
    x, y = load(args.train)
    print(f"train: {len(x)} patches, {int(y.sum())} positives")
    xv = yv = None
    if args.val:
        xv, yv = load(args.val)
        print(f"val: {len(xv)} patches, {int(yv.sum())} positives")
    net = B.build_net()
    opt = torch.optim.AdamW(net.parameters(), lr=args.lr, weight_decay=1e-4)
    steps = args.epochs * (len(x) // args.batch)
    sched = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=args.lr, total_steps=steps)
    pos_w = torch.tensor(min(4.0, float((y == 0).sum()) / max(float(y.sum()), 1)))
    lossf = nn.BCEWithLogitsLoss(pos_weight=pos_w)
    rng = torch.Generator().manual_seed(0)
    for ep in range(args.epochs):
        net.train()
        order = np.random.default_rng(ep).permutation(len(x))
        t0, tot, n = time.time(), 0.0, 0
        for i in range(0, len(order) - args.batch + 1, args.batch):
            idx = np.sort(order[i:i + args.batch])
            xb = torch.from_numpy(x[idx]).permute(0, 3, 1, 2).float().div_(255)
            yb = torch.from_numpy(y[idx].astype(np.float32))
            xb = augment(xb, rng)
            loss = lossf(net(xb).squeeze(1), yb)
            opt.zero_grad(set_to_none=True)
            loss.backward()
            opt.step()
            sched.step()
            tot += float(loss) * len(idx)
            n += len(idx)
        msg = f"epoch {ep + 1}/{args.epochs}: loss {tot / n:.4f}, {time.time() - t0:.0f}s"
        if xv is not None:
            _, res = evaluate(net, xv, yv)
            msg += "  val " + "  ".join(f"@{t}: precision {p:.3f} recall {r:.3f}" for t, (p, r) in res.items())
        print(msg, flush=True)
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    torch.save({"model": net.state_dict(), "patch": B.PATCH}, args.out)
    print("saved", args.out, f"({Path(args.out).stat().st_size / 1024:.0f} KB)")


if __name__ == "__main__":
    main()
