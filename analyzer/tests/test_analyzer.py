"""Tests that need no video and no model download."""
import sys
from pathlib import Path

import cv2
import numpy as np
import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from padel_analyzer import court as C
from padel_analyzer import events as E
from padel_analyzer import players as P
from padel_analyzer import stats as S
from padel_analyzer import track as TR
from padel_analyzer.ball import Candidate, CandidateFinder, extract_patch, is_duplicate

CORNERS = np.array([[250.0, 940.0], [1680.0, 938.0], [1360.0, 312.0], [560.0, 314.0]])


def synthetic_court(corners=CORNERS, turf=(200, 60, 30), outside=(40, 30, 170), shape=(1080, 1920)):
    """A drawn court: coloured floor, white lines, a net band, some noise."""
    court = C.Court(corners)
    img = np.full((*shape, 3), outside, np.uint8)
    cv2.fillConvexPoly(img, court.corners_px.astype(np.int32), turf)
    for x1, y1, x2, y2 in C.FLOOR_LINES_M:
        a, b = court.to_image([[x1, y1], [x2, y2]])
        cv2.line(img, tuple(a.astype(int)), tuple(b.astype(int)), (245, 245, 245), 5, cv2.LINE_AA)
    a, b = court.to_image([[0, C.NET_Y], [C.WIDTH, C.NET_Y]])
    cv2.line(img, (int(a[0]), int(a[1]) - 80), (int(b[0]), int(b[1]) - 80), (240, 240, 240), 12)
    rng = np.random.default_rng(0)
    return np.clip(img.astype(np.int16) + rng.integers(-6, 7, img.shape), 0, 255).astype(np.uint8), court


def test_homography_round_trip():
    court = C.Court(CORNERS)
    pts = np.array([[0, 0], [10, 20], [5, 10], [2.5, 3.05]])
    assert np.allclose(court.to_court(court.to_image(pts)), pts, atol=1e-6)
    assert np.allclose(court.to_image([[0, 0]])[0], CORNERS[0], atol=1e-3)


def test_parse_corners_any_order_and_scale():
    text = "1360,312;250,940;560,314;1680,938"
    court = C.parse_corners(text, scale=0.5)
    assert np.allclose(court.corners_px, CORNERS * 0.5)
    with pytest.raises(ValueError):
        C.parse_corners("1,2;3,4")


def test_named_points_give_the_same_court_from_any_angle():
    truth = C.Court(CORNERS)
    names = ["snl", "tn", "netr", "sfr", "tf", "nl"]
    px = truth.to_image([C.NAMED_POINTS[n] for n in names])
    text = ";".join(f"{n}:{x:.2f},{y:.2f}" for n, (x, y) in zip(names, px))
    court = C.parse_corners(text)
    assert np.abs(court.corners_px - CORNERS).max() < 0.5
    # a corner view, where "lower in the picture" no longer means "near": names still work
    side = C.Court(np.array([[1500.0, 950.0], [1750.0, 500.0], [700.0, 300.0], [150.0, 600.0]]))
    px = side.to_image([C.NAMED_POINTS[n] for n in ("nl", "nr", "fr", "fl")])
    got = C.parse_corners(";".join(f"{n}:{x:.1f},{y:.1f}" for n, (x, y) in zip(("nl", "nr", "fr", "fl"), px)))
    assert np.abs(got.corners_px - side.corners_px).max() < 0.5
    with pytest.raises(ValueError):
        C.parse_corners("nl:1,2;nr:3,4;zz:5,6;fl:7,8")
    with pytest.raises(ValueError):
        C.parse_corners("nl:0,0;snl:0,10;netl:0,20;fl:0,30")           # all on one line


def test_stabilizer_undoes_a_camera_knock():
    from padel_analyzer.video import Stabilizer
    img, _ = synthetic_court()
    rng = np.random.default_rng(5)
    for _ in range(300):                                               # texture round the court, like a real hall
        x, y = int(rng.integers(0, 1900)), int(rng.integers(0, 1060))
        cv2.rectangle(img, (x, y), (x + int(rng.integers(6, 30)), y + int(rng.integers(6, 30))),
                      tuple(int(v) for v in rng.integers(0, 255, 3)), -1)
    st = Stabilizer(img)
    M = cv2.getRotationMatrix2D((960, 540), 0.5, 1.0)
    M[:, 2] += (11, -7)
    knocked = cv2.warpAffine(img, M, (1920, 1080))
    back = st.align(knocked)
    before = cv2.absdiff(knocked, img)[80:-80, 80:-80].mean()
    after = cv2.absdiff(back, img)[80:-80, 80:-80].mean()
    assert after < 0.25 * before
    assert st.summary()["frames_moved_share"] == 1.0
    assert st.align(img) is img                                        # a still frame is left untouched


@pytest.mark.parametrize("turf", [(200, 60, 30), (60, 150, 40), (60, 70, 190)])   # blue, green, red-brown courts
def test_court_found_automatically(turf):
    outside = (90, 90, 90)
    img, truth = synthetic_court(turf=turf, outside=outside)
    found = C.detect_court(img)
    assert found is not None and found.confidence > 0.6
    assert np.abs(found.corners_px - truth.corners_px).max() < 6


def test_no_court_in_a_grey_picture():
    assert C.detect_court(np.full((720, 1280, 3), 120, np.uint8)) is None


def test_play_region_covers_floor_and_air_above():
    court = C.Court(CORNERS)
    m = court.play_region_mask((1080, 1920))
    assert m[600, 960] == 255 and m[50, 960] == 255      # floor, and high above it (a lob)
    assert m[1070, 960] == 0 and m[600, 20] == 0


def test_duplicate_frames():
    rng = np.random.default_rng(1)
    a = rng.integers(0, 255, (360, 640, 3), dtype=np.uint8)
    b = np.clip(a.astype(np.int16) + rng.integers(-3, 4, a.shape), 0, 255).astype(np.uint8)   # same picture, re-encoded
    c = a.copy()
    cv2.circle(c, (300, 200), 30, (255, 255, 255), -1)                                        # something moved
    assert is_duplicate(a, b)
    assert not is_duplicate(a, c)


def test_candidate_finder_sees_a_small_moving_ball():
    frames = []
    for x in (100, 130, 160):
        f = np.full((400, 600, 3), (180, 60, 30), np.uint8)
        cv2.circle(f, (x, 200), 5, (60, 240, 230), -1)
        frames.append(f)
    cs = CandidateFinder().find(*frames)
    assert len(cs) == 1
    assert abs(cs[0].x - 130) < 2 and abs(cs[0].y - 200) < 2


def test_patch_at_the_picture_edge():
    f = np.full((100, 100, 3), 255, np.uint8)
    p = extract_patch((f, f, f), 2, 2)
    assert p.shape == (32, 32, 9)
    assert p[0, 0].sum() == 0 and p[-1, -1].sum() == 255 * 9


def _path(n=60):
    """A ball flying in an arc, then hit back."""
    pts, x, y, vx, vy = [], 300.0, 600.0, 14.0, -16.0
    for t in range(n):
        if t == 30:
            vx, vy = -18.0, -12.0
        pts.append((x, y))
        x += vx
        y += vy
        vy += 0.6
    return np.array(pts)


def test_tracker_follows_the_ball_through_noise_and_holes():
    truth = _path()
    rng = np.random.default_rng(3)
    cands = []
    for t, (x, y) in enumerate(truth):
        row = [Candidate(float(rng.uniform(0, 1900)), float(rng.uniform(0, 1000)), 20, 30, 6, 6, float(rng.uniform(0.2, 0.75)))
               for _ in range(12)]
        if t not in (10, 11, 40):                                   # the ball is hidden in three frames
            row.append(Candidate(x + rng.normal(0, 1), y + rng.normal(0, 1), 30, 60, 8, 8, 0.9))
        cands.append(row)
    xy, conf = TR.link(cands)
    seen = ~np.isnan(xy[:, 0])
    assert seen[3:-3].mean() > 0.95
    err = np.linalg.norm(xy[seen] - truth[seen], axis=1)
    assert np.median(err) < 3 and (err < 15).mean() > 0.95
    assert not np.isnan(xy[10, 0]) and conf[10] == 0                 # hole filled, marked as filled


def test_tracker_ignores_things_that_do_not_move():
    cands = [[Candidate(500.0, 500.0, 20, 30, 6, 6, 0.95)] for _ in range(40)]
    xy, _ = TR.link(cands)
    assert np.isnan(xy[:, 0]).all()


def test_no_candidates_no_ball():
    xy, conf = TR.link([[] for _ in range(10)])
    assert np.isnan(xy).all() and (conf == 0).all()


def test_hit_is_given_to_the_player_next_to_the_ball():
    court = C.Court(CORNERS)
    ball = _path()
    T = len(ball)
    boxes = np.full((T, 4, 4), np.nan, np.float32)
    feet = np.full((T, 4, 2), np.nan)
    hx, hy = ball[30]
    boxes[:, 2] = [hx - 40, hy - 30, hx + 20, hy + 120]              # far-left player stands where the ball turns
    feet[:, 2] = [3.0, 15.0]
    boxes[:, 0] = [300, 700, 380, 900]
    feet[:, 0] = [2.0, 2.0]
    ev = E.detect_events(ball, np.arange(T), boxes, feet, court, 30.0)
    hits = [e for e in ev if e.kind == "hit" and abs(e.frame - 30) <= 2]
    assert len(hits) == 1 and hits[0].player == 2


def test_rallies_split_on_a_long_pause():
    ev = [E.Event(f, "hit", 0, 0, p) for f, p in [(10, 0), (40, 2), (70, 1), (400, 3), (430, 0)]]
    r = E.find_rallies(ev, np.ones(500, bool), 30.0)
    assert [(x.start, x.hits) for x in r] == [(10, 3), (400, 2)]


def test_shot_speed_between_two_hits():
    a = E.Event(0, "hit", 0, 0, 0, 5.0, 2.0)
    b = E.Event(30, "hit", 0, 0, 2, 5.0, 17.0)                        # 15 m in one second
    E._shot_speeds([a, b], 30.0)
    assert a.speed_kmh == pytest.approx(54.0)


def test_player_distance_and_zones():
    T, fps = 301, 30.0
    pos = np.full((T, 4, 2), np.nan)
    pos[:, 0, 0] = np.linspace(2, 8, T)                               # 6 m across in 10 s
    pos[:, 0, 1] = 8.0                                                # 2 m from the net
    st = S.player_stats(pos, fps, [], ["A", "B", "C", "D"])
    assert st[0]["distance_m"] == pytest.approx(6.0, abs=0.05)
    assert st[0]["zone_share"]["net"] == 1.0
    assert st[1]["distance_m"] == 0.0 and st[1]["tracked_share"] == 0.0
    assert S.zone_of(1.0) == "back" and S.zone_of(15.0) == "mid"


def test_a_teleporting_detection_adds_no_distance():
    pos = np.full((60, 4, 2), np.nan)
    pos[:, 0] = [5.0, 5.0]
    pos[30, 0] = [9.0, 9.0]                                           # one bad frame
    st = S.player_stats(pos, 30.0, [], ["A", "B", "C", "D"])
    assert st[0]["distance_m"] < 0.01


def _det(x, y, conf=0.9):
    return P.Detection(np.array([0, 0, 10, 30.0]), conf, np.zeros(2), np.array([x, y], float))


def test_players_keep_their_identity_when_partners_cross():
    tr = P.PlayerTracker()
    ids = []
    for t in range(41):
        w = t / 40
        a = _det(2 + 6 * w, 4.0 + 1.0 * np.sin(np.pi * w))            # left player runs right, passing behind
        b = _det(8 - 6 * w, 6.0)                                      # right player runs left
        far = [_det(3, 15), _det(7, 16)]
        out = tr.update([b, a] + far if t % 2 else [a, b] + far)
        ids.append((out[0] is a, out[1] is b, out[2].court[0] == 3))
    assert all(all(i) for i in ids)


def test_a_missing_player_leaves_a_hole_not_a_swap():
    tr = P.PlayerTracker()
    a, b = _det(2, 4), _det(8, 5)
    tr.update([a, b])
    out = tr.update([_det(8.1, 5.1)])
    assert out[0] is None and out[1] is not None


def test_smoothing_fills_short_holes_only():
    T = 120
    pos = np.full((T, 4, 2), np.nan)
    pos[:, 0] = np.c_[np.linspace(0, 10, T), np.full(T, 5.0)]
    pos[20:30, 0] = np.nan                                            # a third of a second
    pos[60:120, 0] = np.nan
    pos[119, 0] = [10, 5]                                             # two seconds: too long to guess
    out = P.smooth_tracks(pos, 30.0)
    assert not np.isnan(out[20:30, 0]).any()
    assert np.isnan(out[70:110, 0]).all()
    assert abs(out[25, 0, 0] - 10 * 25 / (T - 1)) < 0.1


def test_shipped_ball_model_loads_and_scores():
    torch = pytest.importorskip("torch")
    from padel_analyzer.ball import BallClassifier, WEIGHTS
    assert WEIGHTS.exists(), "the ball model file must ship with the package"
    clf = BallClassifier()
    assert clf.learned
    # a bright ball flying over plain turf, against a patch of plain turf
    frames = []
    for x in (100, 130, 160):
        f = np.full((400, 600, 3), (200, 60, 30), np.uint8)
        cv2.circle(f, (x, 200), 5, (60, 240, 230), -1)
        frames.append(cv2.GaussianBlur(f, (5, 5), 0))
    cands = [Candidate(130.0, 200.0, 80, 100, 10, 10), Candidate(400.0, 300.0, 80, 100, 10, 10)]
    clf.score(tuple(frames), cands)
    assert cands[0].score > 0.5 > cands[1].score
