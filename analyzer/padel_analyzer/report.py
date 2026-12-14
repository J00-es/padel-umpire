"""A one-file HTML summary with the heatmaps inside it."""
from __future__ import annotations

import base64
import html
from pathlib import Path

import cv2
import numpy as np

from . import render as R
from . import stats as S


def _png(img: np.ndarray) -> str:
    ok, buf = cv2.imencode(".png", img)
    return "data:image/png;base64," + base64.b64encode(buf.tobytes()).decode()


def _fmt(v, unit=""):
    return "–" if v is None else f"{v}{unit}"


def write_report(a, out_dir: Path) -> None:
    maps = [R.heatmap_image(S.heatmap(a.pos[:, p])) for p in range(4)]
    cv2.imwrite(str(out_dir / "heatmaps.png"), np.hstack([cv2.copyMakeBorder(m, 8, 8, 8, 8, cv2.BORDER_CONSTANT, value=R.PANEL_BG) for m in maps]))
    m = a.match
    cards = []
    for p, st in enumerate(a.players):
        b, g, r = R.PLAYER_COLORS[p]
        z = st["zone_share"]
        cards.append(f"""
<section class="card" style="--c: rgb({r},{g},{b})">
  <h2>{html.escape(st['name'])}</h2>
  <img src="{_png(maps[p])}" alt="Where {html.escape(st['name'])} stood">
  <dl>
    <dt>Distance</dt><dd>{st['distance_m']:.0f} m</dd>
    <dt>Average speed</dt><dd>{st['avg_speed_kmh']} km/h</dd>
    <dt>Top speed</dt><dd>{st['top_speed_kmh']} km/h</dd>
    <dt>Shots</dt><dd>{st['shots']}</dd>
    <dt>Average shot speed</dt><dd>{_fmt(st['avg_shot_speed_kmh'], ' km/h')}</dd>
    <dt>Fastest shot</dt><dd>{_fmt(st['max_shot_speed_kmh'], ' km/h')}</dd>
    <dt>At the net</dt><dd>{100 * z['net']:.0f}%</dd>
    <dt>Mid court</dt><dd>{100 * z['mid']:.0f}%</dd>
    <dt>At the back</dt><dd>{100 * z['back']:.0f}%</dd>
  </dl>
</section>""")
    teams = "".join(
        f"<tr><td>{'Near' if k == 'near' else 'Far'} team</td><td>{t['shots']}</td>"
        f"<td>{_fmt(None if t['both_at_net_share'] is None else round(100 * t['both_at_net_share']), '%')}</td>"
        f"<td>{_fmt(t['avg_gap_between_partners_m'], ' m')}</td></tr>" for k, t in m["teams"].items())
    doc = f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Padel analysis: {html.escape(Path(a.info.path).name)}</title>
<style>
body {{ margin: 0; padding: 24px; background: #14181c; color: #f2f2f2; font: 16px/1.45 system-ui, sans-serif; }}
h1 {{ font-size: 1.5rem; margin: 0 0 4px; }} .sub {{ color: #9aa4ad; margin: 0 0 20px; }}
.tiles {{ display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 24px; }}
.tile {{ background: #1e252b; border-radius: 10px; padding: 12px 16px; min-width: 120px; }}
.tile b {{ display: block; font-size: 1.5rem; }} .tile span {{ color: #9aa4ad; font-size: .85rem; }}
.grid {{ display: grid; grid-template-columns: repeat(auto-fit, minmax(230px, 1fr)); gap: 16px; }}
.card {{ background: #1e252b; border-radius: 10px; padding: 16px; border-top: 4px solid var(--c); }}
.card h2 {{ margin: 0 0 10px; font-size: 1.1rem; }} .card img {{ width: 100%; max-width: 220px; display: block; margin: 0 auto 12px; border-radius: 4px; }}
dl {{ display: grid; grid-template-columns: 1fr auto; gap: 4px 12px; margin: 0; }} dt {{ color: #9aa4ad; }} dd {{ margin: 0; text-align: right; font-variant-numeric: tabular-nums; }}
table {{ border-collapse: collapse; margin: 24px 0; }} td, th {{ padding: 6px 14px; text-align: left; border-bottom: 1px solid #2c353d; }}
.note {{ color: #9aa4ad; font-size: .85rem; max-width: 70ch; }}
</style></head><body>
<h1>Padel analysis</h1>
<p class="sub">{html.escape(Path(a.info.path).name)} · {m['duration_s'] / 60:.1f} min analysed</p>
<div class="tiles">
  <div class="tile"><b>{m['shots']}</b><span>shots</span></div>
  <div class="tile"><b>{m['rallies']}</b><span>rallies</span></div>
  <div class="tile"><b>{_fmt(m['avg_rally_shots'])}</b><span>shots per rally</span></div>
  <div class="tile"><b>{_fmt(m['longest_rally_shots'])}</b><span>longest rally (shots)</span></div>
  <div class="tile"><b>{100 * m['ball_tracked_share']:.0f}%</b><span>of the time the ball was in view</span></div>
</div>
<div class="grid">{''.join(cards)}</div>
<table><tr><th></th><th>Shots</th><th>Both at the net</th><th>Gap between partners</th></tr>{teams}</table>
<p class="note">Heatmaps show where each player stood (the camera end is at the bottom). Distances come from the
players' feet mapped to the court floor. Shot speed is an estimate: the average ground speed from the hitter to
where the ball is next hit or bounces, since one camera cannot measure the ball's height.</p>
</body></html>"""
    (out_dir / "report.html").write_text(doc, encoding="utf-8")
