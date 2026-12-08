#!/usr/bin/env python3
"""Longboard watch face v8.3 — IOB raised to the horizon, just under the hour labels.

Copied from v8.2/render_watchface_v82.py. Writes only under v8.3/. Does not
modify v8, v8.1, v8.2, aod-v5, states/, or earlier files.

Everything in v8.2 is unchanged except the IOB chip. The 8 px
nudge in v8.2 still sat under the notification zone. IOB now
sits at (225, 308), radius 33, with its top 8.9 px below the 4am/5am/6am
pills (in the 6–10 px band), on the sun/mountain horizon. A night keyline
under the aqua ring keeps the chip readable against the bright horizon.
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import render_watchface as v1  # noqa: E402
import render_watchface_v2 as v2  # noqa: E402
from render_watchface import (  # noqa: E402
    AMOLED, FACE, P, PRES, SS, UNIT,
    catmull_rom, draw_arrow, draw_gradient_ring, inter, rgba, lerp_rgb,
)
import glucose_style as G  # noqa: E402
_URGENT_DIR = ROOT / "states" / "urgent-v2"
if str(_URGENT_DIR) not in sys.path:
    sys.path.append(str(_URGENT_DIR))
import urgent_v2 as U2  # noqa: E402
from render_watchface_v2 import (  # noqa: E402
    ink_bbox, put_text_centered, sc, poly, wavy_band, peak,
)

OUT_DIR = Path(__file__).resolve().parent
OUT_PRES = OUT_DIR / "longboard-pixel-watch-5-v8.3.png"
OUT_FACE = OUT_DIR / "longboard-watchface-450-v8.3.png"
OUT_MEASURE = OUT_DIR / "v8.3-centering.json"
OUT_WIDE = OUT_DIR / "longboard-watchface-450-v8.3-388.png"

S = SS
HZ = 282                 # horizon (face px)
SUN = (302, HZ, 31)      # right of centre, sitting on the horizon
BAND_LO, BAND_HI = 70, 180
WHITE = (246, 248, 244)  # the thin highlight stripe in the website river

# Live-build mock (photo): 06:40, 151 Flat. Curve is example data only —
# a plausible overnight trace that flattens at 151 so the Flat arrow matches.
TIME_TEXT = "06:40"
TIME_HOUR, TIME_MINUTE = 6, 40
GLUCOSE = 151
TREND = "Flat"          # Nightscout direction; screen angle 0
AGE_TEXT = "3 min"
CURVE = [
    (3.00, 172),
    (2.55, 178),
    (2.15, 170),
    (1.70, 158),
    (1.25, 152),
    (0.85, 149),
    (0.50, 150),
    (0.22, 151),
    (0.00, 151),
]

# sizes carried over from v8 / spec v2 — do not change digit size
NUM_PX, TIME_PX = 78, 62
Y_TIME, Y_NUM, Y_UNIT, Y_LABEL = 55, 119, 167, 419

# Spec v2 §4.3: 12 px gap, +4 px y nudge, length 40, width 6.8.
# v8.2: the digits + gap + arrow are one group, centred at x=225.
ARROW_GAP = 12.0
ARROW_LEN = 40.0
ARROW_W = 6.8
ARROW_Y_NUDGE = 4.0
MIN_CHIP_CLEAR = 6.0
MIN_ROW_CLEAR = 4.0      # min air from the arrow (under-stroke) to mg/dL or the age pill
RING_AIR = 6.0          # min air from a nudged chip's outer edge to the inner ring

# Wear OS persistent-notification indicator (~y 430-445).
# Reserved bottom-centre zone; IOB must clear it.
NOTIF_ZONE = (195, 415, 255, 450)   # left, top, right, bottom (face px)
NOTIF_CLEAR_PX = 12.0               # min air from IOB bottom to zone top
IOB_BOTTOM_MAX = 405.0              # hard cap; also <= zone.top - 12 = 403
IOB_CX, IOB_CY = 225, 308           # r=33 → top 275 (8.9 px under hour pills), bottom 341


# --------------------------------------------------------------------------
# landscape
# --------------------------------------------------------------------------
RIVER_CL = [(302, HZ + 19), (272, HZ + 28), (216, HZ + 44), (166, HZ + 68),
            (134, HZ + 104), (126, HZ + 146), (140, HZ + 196)]


def river(d):
    pts = catmull_rom(RIVER_CL, n_per=60)
    n = len(pts)

    def half(i):
        t = i / (n - 1)
        return 1.6 + 128 * t ** 1.55

    # website stripe order, bank to bank: gold edge, navy, teal, aqua, mint,
    # white, blush, magenta, teal, navy
    bands = [
        (0.000, 0.035, P["gold"]), (0.035, 0.085, P["night"]),
        (0.085, 0.215, P["teal"]), (0.215, 0.290, P["aqua"]),
        (0.290, 0.540, P["mint"]), (0.540, 0.585, WHITE),
        (0.585, 0.750, P["blush"]), (0.750, 0.850, P["magenta"]),
        (0.850, 0.935, P["teal"]), (0.935, 1.000, P["deep"]),
    ]
    nrm = []
    for i, (x, y) in enumerate(pts):
        j0, j1 = max(0, i - 1), min(n - 1, i + 1)
        tx, ty = pts[j1][0] - pts[j0][0], pts[j1][1] - pts[j0][1]
        m = math.hypot(tx, ty) or 1.0
        nrm.append((-ty / m, tx / m))  # +n points up/left of the flow

    def off(i, u):
        x, y = pts[i]
        nx, ny = nrm[i]
        k = half(i) * (1 - 2 * u)
        return (x + nx * k, y + ny * k * 0.72)  # a little foreshortening

    for u0, u1, col in bands:
        A = [off(i, u0) for i in range(n)]
        B = [off(i, u1) for i in range(n - 1, -1, -1)]
        poly(d, A + B, col)
    # a few light streaks in the mint water, like the site
    for t, ln in [(0.42, 20), (0.56, 26), (0.70, 30)]:
        i = int(t * (n - 1))
        x, y = off(i, 0.44)
        poly(d, [(x, y), (x - ln, y + 1.2), (x - ln * 0.2, y + 2.6)], WHITE)


def landscape(N):
    im = Image.new("RGBA", (N, N), rgba(P["crimson"]))
    d = ImageDraw.Draw(im)

    # ---- flat horizontal sky bands ----
    bands = [(0, P["plum"]), (104, P["crimson"]), (152, P["ruby"]), (188, P["verm"]),
             (212, P["rose"]), (231, P["coral"]), (250, P["gold"]), (263, P["sky"])]
    for i, (y, col) in enumerate(bands):
        wavy_band(d, y, FACE, col, seed=40 + i, amp=2.6)

    # ---- sun: big cream disc, gold ring, on the horizon ----
    sx, sy, sr = SUN
    d.ellipse(((sx - sr - 7) * S, (sy - sr - 7) * S, (sx + sr + 7) * S, (sy + sr + 7) * S),
              fill=rgba(P["gold"]))
    d.ellipse(((sx - sr) * S, (sy - sr) * S, (sx + sr) * S, (sy + sr) * S), fill=rgba(P["sky"]))

    # ---- mauve plateau on the horizon ----
    poly(d, [(0, HZ + 6), (FACE, HZ + 6), (FACE, FACE), (0, FACE)], P["mauve"])
    poly(d, [(150, HZ), (FACE, HZ), (FACE, HZ + 20), (150, HZ + 20)], P["mauve"])

    # ---- back peaks (blush / mauve), like the site's far mountains ----
    b = HZ + 22
    for ax, h, hw, lit, dark in [
        (54, 44, 58, P["blush"], P["mauve"]),
        (128, 34, 46, P["mauve"], P["violet"]),
        (214, 26, 72, P["blush"], P["mauve"]),
        (418, 36, 56, P["blush"], P["mauve"]),
    ]:
        peak(d, ax, b, h, hw, lit, dark, mid=P["magenta"], lean=(-0.35 if ax < 200 else 0.3))

    # ---- ground under the plateau, then the mid mountains ----
    poly(d, [(0, HZ + 22), (FACE, HZ + 22), (FACE, FACE), (0, FACE)], P["plum"])
    m = HZ + 52
    for ax, h, hw, lit, dark in [
        (20, 62, 78, P["magenta"], P["violet"]),
        (104, 40, 62, P["violet"], P["plum"]),
        (350, 44, 70, P["magenta"], P["plum"]),
        (432, 56, 62, P["rose"], P["plum"]),
    ]:
        peak(d, ax, m, h, hw, lit, dark, mid=P["violet"], lean=(-0.3 if ax < 200 else 0.25))
    # crimson facet on the big plum hill (site, lower left)
    poly(d, [(30, HZ + 74), (118, HZ + 96), (62, HZ + 128)], P["crimson"])

    # ---- the river ----
    river(d)

    # ---- front right hill with a teal / deep / mint peak (site, lower right) ----
    poly(d, [(330, FACE), (450, HZ + 70), (450, FACE)], P["plum"])
    peak(d, 292, 402, 44, 64, P["crimson"], P["plum"], mid=P["ruby"], lean=-0.2)
    peak(d, 340, 414, 62, 52, P["teal"], P["deep"], mid=P["teal"], snow=P["mint"], lean=0.05)
    return im


def scrims(N):
    """Soft dark scrim behind the time/number block, plus a gentle one behind the curve."""
    a = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(a)
    cx = FACE / 2
    d.ellipse(((cx - 142) * S, (112 - 98) * S, (cx + 142) * S, (112 + 98) * S),
              fill=rgba(P["night"], 0))
    a = a.filter(ImageFilter.GaussianBlur(radius=22 * S))
    b = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(b).rounded_rectangle((52 * S, 180 * S, 398 * S, 258 * S), radius=30 * S,
                                        fill=rgba(P["night"], 0))
    b = b.filter(ImageFilter.GaussianBlur(radius=12 * S))
    return Image.alpha_composite(a, b)


# --------------------------------------------------------------------------
# curve riding on the sky (no box)
# --------------------------------------------------------------------------
CHART = (56, 180, 394, 256)
INSET = 14
INSET_L = 40            # extra left gutter so Y-axis labels clear the curve
YLO, YHI = 60, 195      # local mg/dL span so the rise reads clearly
Y_TICKS = [70, 180]     # xDrip-style range rails; 40 and 250 do not fit this scale


def curve_xy(hours_ago, mgdl, box=CHART):
    x0, y0, x1, y1 = box
    w, h = x1 - x0, y1 - y0
    vi = 10
    x = x0 + INSET_L + (1.0 - hours_ago / 3.0) * (w - INSET_L - INSET)
    t = (mgdl - YLO) / (YHI - YLO)
    return x, (y1 - vi) - t * (h - 2 * vi)


def trend_angle():
    dense = catmull_rom([curve_xy(t, v) for t, v in CURVE], n_per=40)
    i0 = max(0, int(len(dense) * 0.88))
    return math.degrees(math.atan2(dense[-1][1] - dense[i0][1], dense[-1][0] - dense[i0][0]))



# --------------------------------------------------------------------------
# X-axis civil-hour labels (spec v2 §4.4 / §5.7, same rule as axis_label_set)
# --------------------------------------------------------------------------
DIRECTION_ANGLE = {  # screen degrees, y down — spec §5.9
    "DoubleUp": -90, "SingleUp": -90, "FortyFiveUp": -45, "Flat": 0,
    "FortyFiveDown": 45, "SingleDown": 90, "DoubleDown": 90,
}


def hour_label(hour24, mode="12h"):
    """12-hour: '4am', '12pm'; 24-hour: '04', '00'. No space, no leading zero in 12h."""
    h = int(hour24) % 24
    if mode == "24h":
        return f"{h:02d}"
    if h == 0:
        return "12am"
    if h < 12:
        return f"{h}am"
    if h == 12:
        return "12pm"
    return f"{h - 12}pm"


def civil_hour_labels(hour, minute, mode="12h", window=3.0):
    """Whole-hour ticks whose hours-ago is in the inclusive range [0, 3].

    Returns a list of (offset, label) where offset = -(hours ago), matching
    v8's hours list. 'now' is never labelled as a word; the now-dot marks T.
    At exactly HH:00, offsets 0 and -3 are both included.
    """
    now_min = int(hour) * 60 + int(minute)
    out = []
    for k in range(0, 4):
        t_min = (now_min // 60 - k) * 60
        ago = (now_min - t_min) / 60.0
        if 0 <= ago <= window + 1e-9:
            out.append((-ago, hour_label((t_min // 60) % 24, mode)))
    out.sort(key=lambda p: p[0])
    return out


def inner_ring_x(cy, r_in=None):
    """Right-side inner-ring x at face y `cy` (and the left-side counterpart)."""
    r_in = FACE / 2 * 0.952 if r_in is None else r_in
    dy = cy - FACE / 2
    if abs(dy) >= r_in:
        return FACE / 2, FACE / 2
    half = math.sqrt(r_in * r_in - dy * dy)
    return FACE / 2 - half, FACE / 2 + half


def arrow_polygon(origin, length, angle_deg, width):
    """Vertices of draw_arrow (shaft + head + tail radius points), face px."""
    ang = math.radians(angle_deg)
    ux, uy = math.cos(ang), math.sin(ang)
    px, py = -uy, ux
    tip = (origin[0] + ux * length, origin[1] + uy * length)
    head_len = length * 0.52
    head_w = width * 2.15
    base = (tip[0] - ux * head_len, tip[1] - uy * head_len)
    left = (base[0] + px * head_w, base[1] + py * head_w)
    right = (base[0] - px * head_w, base[1] - py * head_w)
    shaft_end = (tip[0] - ux * head_len * 0.55, tip[1] - uy * head_len * 0.55)
    hw = width * 0.55
    s0 = (origin[0] + px * hw, origin[1] + py * hw)
    s1 = (origin[0] - px * hw, origin[1] - py * hw)
    s2 = (shaft_end[0] - px * hw, shaft_end[1] - py * hw)
    s3 = (shaft_end[0] + px * hw, shaft_end[1] + py * hw)
    # tail disc
    r = hw
    tail = [(origin[0] + r * math.cos(a), origin[1] + r * math.sin(a))
            for a in (0, math.pi / 2, math.pi, 3 * math.pi / 2)]
    return [tip, left, right, s0, s1, s2, s3, *tail]


def arrow_chip_clearance(origin, length, angle_deg, width, chip_c, chip_r):
    """Min air from the night under-stroke (width × 1.55) to the steps circle."""
    pts = arrow_polygon(origin, length, angle_deg, width * 1.55)
    return min(math.hypot(p[0] - chip_c[0], p[1] - chip_c[1]) - chip_r for p in pts)



def _pt_box_dist(p, b):
    """Signed distance from point p to axis-aligned box [l,t,r,b].
    Negative means the point is inside (penetration to the nearest edge)."""
    if b is None:
        return 1e9
    dx = max(b[0] - p[0], 0.0, p[0] - b[2])
    dy = max(b[1] - p[1], 0.0, p[1] - b[3])
    if dx == 0.0 and dy == 0.0:
        return -min(p[0] - b[0], b[2] - p[0], p[1] - b[1], b[3] - p[1])
    return math.hypot(dx, dy)


def _sample_arrow_points(origin, length, angle_deg, width, step=0.7):
    """Dense samples of the night under-stroke (width already scaled)."""
    pts = list(arrow_polygon(origin, length, angle_deg, width))
    out = list(pts)
    # edge samples between consecutive polygon vertices (not a single loop)
    for a, b in zip(pts, pts[1:]):
        dist = math.hypot(b[0] - a[0], b[1] - a[1])
        n = max(1, int(dist / step))
        for i in range(1, n):
            tt = i / n
            out.append((a[0] + tt * (b[0] - a[0]), a[1] + tt * (b[1] - a[1])))
    # tail disc
    r = width * 0.55
    for i in range(16):
        a = 2 * math.pi * i / 16
        out.append((origin[0] + r * math.cos(a), origin[1] + r * math.sin(a)))
    return out


def arrow_row_clearance(origin, length, angle_deg, width, unit_box, age_box, low_tag=None):
    """Min air from the night under-stroke to mg/dL ink, the age pill, and the LOW tag."""
    pts = _sample_arrow_points(origin, length, angle_deg, width * 1.55)
    boxes = {"unit": unit_box, "age": age_box}
    if low_tag is not None:
        boxes["low_tag"] = low_tag
    out = {name: min(_pt_box_dist(p, box) for p in pts) for name, box in boxes.items()}
    out["min"] = min(out.values())
    return out


def arrow_tip(origin, length, angle_deg):
    """Tip of draw_arrow, face px (shaft points this way, y down)."""
    ang = math.radians(angle_deg)
    return (origin[0] + math.cos(ang) * length, origin[1] + math.sin(ang) * length)


def place_group(number, angle_deg, steps_c, hr_c, chip_r=33, frame_inset=0.0):
    """Centre (digit ink + 12 px gap + arrow-to-tip) as one group at x=225.

    group_width = ink_w + 2*frame_inset + ARROW_GAP + cos(angle)*length
    digits_left = 225 - group_width/2 + frame_inset
    frame_inset is the hot-rod key/frame overhang past the ink (12 px);
    0 for a plain number. The 12 px intra-group gap is measured from the
    visual block (ink ± inset), and the equal chip gaps are too.

    Then gap(HR right → digits left) equals gap(arrow tip → steps left)
    within ±1 px, because the chips are symmetric about 225.

    Arrow vertical anchor: the shaft is pivoted about mid_y = ink_mid + 4
    so every direction (up, down, diagonal, double) stays inside the
    digits' cap-height band and clears mg/dL and the age pill by >= 4 px.
    Tip x (and therefore the equal chip gaps) is unchanged.

    If that equal gap would fall below 6 px (or the night under-stroke would),
    move both chips outward by the same amount, staying RING_AIR inside the
    inner ring, until the gaps are ≥ 6. Never shrink the digits. If the chips
    cannot move far enough, shorten the arrow slightly and re-centre the
    group. The 12 px intra-group gap is not tightened.
    """
    gap, length, width = ARROW_GAP, ARROW_LEN, ARROW_W
    shortened = False
    steps = list(steps_c)
    hr = list(hr_c)
    f = inter(NUM_PX, 850)
    ink_w = ink_bbox(number, f)[2] - ink_bbox(number, f)[0]

    def layout(L, st, h, W):
        ux = math.cos(math.radians(angle_deg))
        arrow_dx = ux * L
        block_w = ink_w + 2 * frame_inset
        group_width = block_w + gap + arrow_dx
        block_left = FACE / 2 - group_width / 2
        digits_left = block_left + frame_inset
        digits_cx = digits_left + ink_w / 2
        n_ink = number_ink_face(number, digits_cx, Y_NUM)
        # 12 px gap from the visual block's right edge (ink, or hot-rod key).
        # Vertical: pivot the arrow about its midpoint so every direction stays
        # inside the digits' cap-height band. mid_y = ink mid + ARROW_Y_NUDGE
        # (for Flat this is identical to the old origin_y). Down trends no
        # longer drop the tip into the unit / age row.
        ink_mid_y = (n_ink[1] + n_ink[3]) / 2
        mid_y = ink_mid_y + ARROW_Y_NUDGE
        uy = math.sin(math.radians(angle_deg))
        origin = (n_ink[2] + frame_inset + gap, mid_y - uy * L / 2)
        tip = arrow_tip(origin, L, angle_deg)
        gap_left = block_left - (h[0] + chip_r)
        gap_right = (st[0] - chip_r) - tip[0]
        gap_left_ink = n_ink[0] - (h[0] + chip_r)
        cl = arrow_chip_clearance(origin, L, angle_deg, W, st, chip_r)
        return {
            "ink_w": ink_w,
            "arrow_dx": arrow_dx,
            "group_width": group_width,
            "block_left": block_left,
            "block_right": block_left + block_w,
            "frame_inset": frame_inset,
            "digits_left": digits_left,
            "digits_cx": digits_cx,
            "number_ink": n_ink,
            "origin": origin,
            "mid_y": mid_y,
            "tip": tip,
            "gap_left": gap_left,
            "gap_right": gap_right,
            "gap_left_ink": gap_left_ink,
            "clearance_to_steps": cl,
            "length": L,
            "width": W,
        }

    def ok(L):
        return (L["gap_left"] >= MIN_CHIP_CLEAR - 1e-6
                and L["gap_right"] >= MIN_CHIP_CLEAR - 1e-6
                and L["clearance_to_steps"] >= MIN_CHIP_CLEAR - 1e-6)

    lay = layout(length, steps, hr, width)
    if not ok(lay):
        _, ring_r = inner_ring_x(steps[1])
        ring_l, _ = inner_ring_x(hr[1])
        max_steps = ring_r - chip_r - RING_AIR
        min_hr = ring_l + chip_r + RING_AIR
        max_shift = min(max(0.0, max_steps - steps[0]),
                        max(0.0, hr[0] - min_hr))
        # Minimal symmetric outward shift that satisfies both equal-gap and
        # under-stroke clearance, clamped to the bezel.
        lo, hi = 0.0, max_shift
        if ok(layout(length, [steps[0] + max_shift, steps[1]],
                     [hr[0] - max_shift, hr[1]], width)):
            for _ in range(16):
                mid = (lo + hi) / 2
                cand = layout(length,
                              [steps_c[0] + mid, steps[1]],
                              [hr_c[0] - mid, hr[1]], width)
                if ok(cand):
                    hi = mid
                else:
                    lo = mid
            shift = hi
        else:
            shift = max_shift
        steps[0] = steps_c[0] + shift
        hr[0] = hr_c[0] - shift
        lay = layout(length, steps, hr, width)

    if not ok(lay):
        shortened = True
        lo, hi = 22.0, length
        for _ in range(16):
            mid = (lo + hi) / 2
            W = ARROW_W * (mid / ARROW_LEN)
            if ok(layout(mid, steps, hr, W)):
                lo = mid
            else:
                hi = mid
        length = lo
        width = ARROW_W * (length / ARROW_LEN)
        lay = layout(length, steps, hr, width)

    lay.update({
        "gap": gap,
        "angle": angle_deg,
        "gap_tightened": False,
        "arrow_shortened": shortened and abs(length - ARROW_LEN) > 0.05,
        "steps_c": tuple(steps),
        "hr_c": tuple(hr),
        "chip_shift": steps[0] - steps_c[0],
    })
    return lay


def draw_chart(im):
    N = im.size[0]
    x0, y0, x1, y1 = CHART
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    yh, yl = curve_xy(0, BAND_HI)[1], curve_xy(0, BAND_LO)[1]
    bx0, bx1 = (x0 + 6) * S, (x1 - 6) * S
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    # Translucent DeepRiver 70-180 band (opaque would hide the landscape).
    ImageDraw.Draw(wash).rectangle((bx0, yh * S, bx1, yl * S), fill=rgba(G.DEEP_RIVER, 96))
    ov = Image.alpha_composite(ov, wash)
    rails = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rails)
    rw = 1.5 * S
    rd.rectangle((bx0, yh * S, bx1, yh * S + rw), fill=rgba(P["sky"], 150))
    rd.rectangle((bx0, yl * S - rw, bx1, yl * S), fill=rgba(P["sky"], 150))
    ov = Image.alpha_composite(ov, rails.filter(ImageFilter.GaussianBlur(radius=0.4 * S)))

    dense = catmull_rom(list(CURVE), n_per=40)
    xy = [(curve_xy(t, v)[0] * S, curve_xy(t, v)[1] * S) for t, v in dense]
    lw, cw = int(8.2 * S), int(12.8 * S)
    case = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    cd = ImageDraw.Draw(case)
    line = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ld = ImageDraw.Draw(line)
    for i in range(len(xy) - 1):
        cd.line([xy[i], xy[i + 1]], fill=rgba(P["night"]), width=cw)
        cd.ellipse((xy[i][0] - cw / 2, xy[i][1] - cw / 2, xy[i][0] + cw / 2, xy[i][1] + cw / 2),
                   fill=rgba(P["night"]))
    for i in range(len(xy) - 1):
        col = G.plot_stroke_color(dense[i][1])
        ld.line([xy[i], xy[i + 1]], fill=rgba(col), width=lw)
        ld.ellipse((xy[i][0] - lw / 2, xy[i][1] - lw / 2, xy[i][0] + lw / 2, xy[i][1] + lw / 2),
                   fill=rgba(col))
    ov = Image.alpha_composite(ov, case.filter(ImageFilter.GaussianBlur(radius=0.5 * S)))
    ov = Image.alpha_composite(ov, line)
    nx, ny = xy[-1]
    nc = G.plot_stroke_color(dense[-1][1])
    dd = ImageDraw.Draw(ov)
    r0, r1, r2 = 10 * S, 8 * S, 4.6 * S
    dd.ellipse((nx - r0, ny - r0, nx + r0, ny + r0), fill=rgba(P["night"]))
    dd.ellipse((nx - r1 + 1.0 * S, ny - r1 + 1.0 * S, nx + r1 - 1.0 * S, ny + r1 - 1.0 * S),
               fill=rgba(P["sky"]))
    dd.ellipse((nx - r2, ny - r2, nx + r2, ny + r2), fill=rgba(nc))

    # Time axis: clock times on the hour. T = 06:40, so the window is
    # 3:40–6:40. Labels are the whole hours in [0, 3] hours-ago: 4am, 5am,
    # 6am (3:40 is unlabelled). Ticks sit at the true positions. There is
    # no "now" label — the now-dot marks the present (spec v2 §4.4 / §5.7).
    # Labels are 14px with a night outline and a dark pill, same as v5.
    # A label over the sun slides away from the sun, toward the nearer side.
    hours = civil_hour_labels(TIME_HOUR, TIME_MINUTE, mode="12h")
    x0, y0, x1, y1 = CHART
    xs = [x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET) for h, _ in hours]
    yh = curve_xy(0, BAND_HI)[1]
    yl = curve_xy(0, BAND_LO)[1]
    grid = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grid)
    for x in xs:
        gd.line((x * S, yh * S, x * S, yl * S), fill=rgba(P["night"], 70), width=max(1, int(1.0 * S)))
    ov = Image.alpha_composite(ov, grid)
    tick_top, tick_bot = yl + 1.0, yl + 6.0
    td = ImageDraw.Draw(ov)
    x_labels = []
    y_labels = []
    for x in xs:
        td.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(P["night"]), width=int(3.2 * S))
        td.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(P["sky"]), width=int(1.6 * S))

    f_ax = inter(14 * S, 750)
    label_cy = tick_bot + 11.0  # face px, centre of the label row
    sun_x, sun_y, sun_r = SUN
    pad_x, pad_y = 3.5, 2.0
    for x, (h, lab) in zip(xs, hours):
        bb = ink_bbox(lab, f_ax)          # working px, relative to 'la'
        bw, bh = (bb[2] - bb[0]) / S, (bb[3] - bb[1]) / S
        cx_l = x
        def pill_box(c):
            return (c - bw / 2 - pad_x, label_cy - bh / 2 - pad_y,
                    c + bw / 2 + pad_x, label_cy + bh / 2 + pad_y)
        # 10am's tick is to the right of the sun: slide the label right.
        # 8am/9am sit to the left: slide left if needed.
        step = -0.5 if x >= sun_x else 0.5
        for _ in range(160):
            left, top, right, bot = pill_box(cx_l)
            sx = min(max(sun_x, left), right)
            sy = min(max(sun_y, top), bot)
            if (sx - sun_x) ** 2 + (sy - sun_y) ** 2 >= (sun_r + 4) ** 2:
                break
            cx_l -= step
        left, top, right, bot = pill_box(cx_l)
        pill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(pill).rounded_rectangle(
            (left * S, top * S, right * S, bot * S),
            radius=5 * S, fill=rgba(P["night"], 230),
        )
        ov = Image.alpha_composite(ov, pill)
        td = ImageDraw.Draw(ov)
        td.text((cx_l * S - (bb[0] + bb[2]) / 2, label_cy * S - (bb[1] + bb[3]) / 2),
                lab, font=f_ax, fill=rgba(P["sky"]), anchor="la",
                stroke_width=int(1.1 * S), stroke_fill=rgba(P["night"]))
        x_labels.append({
            "label": lab, "hours_ago": round(-h, 4),
            "tick_x": round(x, 2), "pill_cx": round(cx_l, 2),
            "pill": [round(v, 2) for v in (left, top, right, bot)],
            "font_px": 14, "weight": 750,
        })

    # Y axis, xDrip-style: faint horizontal lines and cream labels at 70 and 180.
    f_y = inter(13 * S, 750)
    y_anchor = x0 + 20                   # right edge of the labels, well left of the curve cap
    for mg in Y_TICKS:
        yy = curve_xy(0, mg)[1]
        # a faint full-width gridline (the range rails already mark these;
        # this line is a hair longer into the gutter so the label sits on it)
        gd = ImageDraw.Draw(ov)
        gd.line(((x0 + 4) * S, yy * S, (x1 - 6) * S, yy * S),
                fill=rgba(P["sky"], 80), width=max(1, int(1.0 * S)))
        lab = str(mg)
        bb = ink_bbox(lab, f_y)
        bw, bh = (bb[2] - bb[0]) / S, (bb[3] - bb[1]) / S
        cx_l = y_anchor - bw / 2
        pad_x, pad_y = 3.0, 1.8
        pill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(pill).rounded_rectangle(
            ((cx_l - bw / 2 - pad_x) * S, (yy - bh / 2 - pad_y) * S,
             (cx_l + bw / 2 + pad_x) * S, (yy + bh / 2 + pad_y) * S),
            radius=4.5 * S, fill=rgba(P["night"], 230),
        )
        ov = Image.alpha_composite(ov, pill)
        td = ImageDraw.Draw(ov)
        td.text((cx_l * S - (bb[0] + bb[2]) / 2, yy * S - (bb[1] + bb[3]) / 2),
                lab, font=f_y, fill=rgba(P["sky"]), anchor="la",
                stroke_width=int(1.0 * S), stroke_fill=rgba(P["night"]))
        y_labels.append({
            "label": lab, "y": round(yy, 2), "anchor_x": y_anchor,
            "pill_cx": round(cx_l, 2),
            "pill": [round(cx_l - bw / 2 - pad_x, 2), round(yy - bh / 2 - pad_y, 2),
                     round(cx_l + bw / 2 + pad_x, 2), round(yy + bh / 2 + pad_y, 2)],
            "font_px": 13, "weight": 750,
        })

    draw_chart.x_labels = x_labels
    draw_chart.y_labels = y_labels
    draw_chart.label_cy = label_cy
    draw_chart.tick_top = tick_top
    draw_chart.tick_bot = tick_bot
    return Image.alpha_composite(im, ov)


# --------------------------------------------------------------------------
# complications
# --------------------------------------------------------------------------
def glyph_heart(d, cx, cy, size, col):
    pts = []
    for k in range(120):
        t = 2 * math.pi * k / 120
        x = 16 * math.sin(t) ** 3
        y = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
        pts.append((cx + x * size / 34.0, cy + y * size / 34.0 + size * 0.04))
    d.polygon(pts, fill=col)


def _rot_ellipse(d, cx, cy, rx, ry, ang_deg, col):
    a = math.radians(ang_deg)
    pts = []
    for k in range(48):
        t = 2 * math.pi * k / 48
        x, y = rx * math.cos(t), ry * math.sin(t)
        pts.append((cx + x * math.cos(a) - y * math.sin(a), cy + x * math.sin(a) + y * math.cos(a)))
    d.polygon(pts, fill=col)


def glyph_foot(d, cx, cy, size, col):
    """Two side-by-side footprints in one short row: sole, heel, three toes."""
    k = size / 20.0
    for ox, oy, ang, flip in [(-5.2, 0.2, 18, 1), (5.2, 0.8, 18, 1)]:
        x, y = cx + ox * k, cy + oy * k
        _rot_ellipse(d, x, y + 0.2 * k, 2.8 * k, 4.4 * k, ang, col)         # ball + arch
        _rot_ellipse(d, x - 0.2 * k, y + 5.4 * k, 2.1 * k, 2.2 * k, ang, col)  # heel
        a = math.radians(ang)
        for tx, ty, tr in [(-2.2, -5.0, 1.15), (0.15, -5.6, 1.1), (2.4, -4.8, 1.0)]:
            px = x + (tx * math.cos(a) - ty * math.sin(a)) * k
            py = y + (tx * math.sin(a) + ty * math.cos(a)) * k
            r = tr * k
            d.ellipse((px - r, py - r, px + r, py + r), fill=col)


def glyph_drop(d, cx, cy, size, col):
    k = size / 20.0
    r = 6.4 * k
    cyc = cy + 3.2 * k
    d.ellipse((cx - r, cyc - r, cx + r, cyc + r), fill=col)
    d.polygon([(cx, cy - 10.2 * k), (cx - r * 0.93, cyc - r * 0.35), (cx + r * 0.93, cyc - r * 0.35)],
              fill=col)


CHIPS = [  # centre (face px), glyph, colour, value, label
    dict(c=(80, 132), g=glyph_heart, col=P["rose"], val="90", lab="bpm"),
    dict(c=(IOB_CX, IOB_CY), g=glyph_drop, col=P["aqua"], val="9.1 U", lab="IOB"),
    dict(c=(370, 132), g=glyph_foot, col=P["gold"], val="6,604", lab="steps"),
]
CHIP_R = 33
CHIP_HOME = {ch["lab"]: tuple(ch["c"]) for ch in CHIPS}


def reset_chips():
    for ch in CHIPS:
        ch["c"] = list(CHIP_HOME[ch["lab"]])


def _glyph_ink(fn, size_face, s):
    """Ink bbox of a glyph, in face px, relative to its centre."""
    pad = int(size_face * s * 3)
    tmp = Image.new("L", (max(8, pad * 2), max(8, pad * 2)), 0)
    fn(ImageDraw.Draw(tmp), pad, pad, size_face * s, 255)
    b = tmp.getbbox()
    if not b:
        return (-size_face / 2, -size_face / 2, size_face / 2, size_face / 2)
    return ((b[0] - pad) / s, (b[1] - pad) / s, (b[2] - pad) / s, (b[3] - pad) / s)


def draw_chips(im):
    """Three consistent chips: glyph, value, label in separate rows.

    At 450px there is at least 4px of air between each row, and nothing
    touches the ring. The glyph is scaled down if it would collide.
    """
    N = im.size[0]
    s = S
    GAP = 4.0          # face px, minimum gap
    RING = 2.2
    PAD = 5.0          # air from the inner edge of the ring
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    # One value size for all three chips, small enough that "6,412" fits
    # the width and the three-row stack fits the height.
    f_val = inter(17 * s, 830)
    f_lab = inter(13 * s, 780)
    chip_layout = {}
    for ch in CHIPS:
        cx, cy = ch["c"][0] * s, ch["c"][1] * s
        r = CHIP_R * s
        sh = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(sh).ellipse((cx - r, cy - r + 2 * s, cx + r, cy + r + 2 * s), fill=(6, 5, 20, 120))
        ov = Image.alpha_composite(ov, sh.filter(ImageFilter.GaussianBlur(radius=3 * s)))
        od = ImageDraw.Draw(ov)
        # IOB sits on the bright horizon: opaque night fill + a night keyline
        # under the colour ring so the chip edge and the sky text stay readable
        # (sky on night is 13.3:1). Other chips keep the v8.2 treatment.
        fill_a = 255 if ch["lab"] == "IOB" else 218
        od.ellipse((cx - r, cy - r, cx + r, cy + r), fill=rgba(P["night"], fill_a))
        if ch["lab"] == "IOB":
            od.ellipse((cx - r, cy - r, cx + r, cy + r),
                       outline=rgba(P["night"], 255), width=int(3.4 * s))
        od.ellipse((cx - r, cy - r, cx + r, cy + r), outline=rgba(ch["col"], 255), width=int(RING * s))

        vb = ink_bbox(ch["val"], f_val)
        lb = ink_bbox(ch["lab"], f_lab)
        vh, lh = (vb[3] - vb[1]), (lb[3] - lb[1])
        # usable column, in face px
        inner = CHIP_R - RING - PAD
        top, bot = ch["c"][1] - inner, ch["c"][1] + inner
        # stack from the bottom: label, gap, value, gap, glyph
        lab_bot = bot
        lab_top = lab_bot - lh / s
        val_bot = lab_top - GAP
        val_top = val_bot - vh / s
        gly_bot = val_top - GAP
        # leftover height for the glyph
        room = gly_bot - top
        # pick a glyph size that fits that height (and the chip width)
        gsize = 16.0
        gb = _glyph_ink(ch["g"], gsize, s)
        gh, gw = (gb[3] - gb[1]), (gb[2] - gb[0])
        fit = min(room / max(gh, 0.1), (2 * inner - 2) / max(gw, 0.1))
        gsize *= fit
        gb = _glyph_ink(ch["g"], gsize, s)
        gh = gb[3] - gb[1]
        # if rounding left the glyph a hair over, shrink once more
        if gh > room:
            gsize *= (room / gh) * 0.98
            gb = _glyph_ink(ch["g"], gsize, s)
            gh = gb[3] - gb[1]
        # centre the glyph in the leftover space above the value
        gly_top = top + max(0, (room - gh) / 2)
        gcx = ch["c"][0]
        gcy = gly_top - gb[1]   # so ink top sits at gly_top
        # draw
        ch["g"](od, gcx * s, gcy * s, gsize * s, rgba(ch["col"]))
        # value and label, ink-centred on the axis of the chip
        val_cy = (val_top + val_bot) / 2
        lab_cy = (lab_top + lab_bot) / 2
        od.text((cx - (vb[0] + vb[2]) / 2, val_cy * s - (vb[1] + vb[3]) / 2),
                ch["val"], font=f_val, fill=rgba(P["sky"]), anchor="la")
        od.text((cx - (lb[0] + lb[2]) / 2, lab_cy * s - (lb[1] + lb[3]) / 2),
                ch["lab"], font=f_lab, fill=rgba(P["sky"]), anchor="la")
        vw, vh_f = (vb[2] - vb[0]) / s, (vb[3] - vb[1]) / s
        lw, lh_f = (lb[2] - lb[0]) / s, (lb[3] - lb[1]) / s
        chip_layout[ch["lab"]] = {
            "glyph_ink": [round(gcx + gb[0], 2), round(gcy + gb[1], 2),
                          round(gcx + gb[2], 2), round(gcy + gb[3], 2)],
            "value_ink": [round(ch["c"][0] - vw / 2, 2), round(val_cy - vh_f / 2, 2),
                          round(ch["c"][0] + vw / 2, 2), round(val_cy + vh_f / 2, 2)],
            "label_ink": [round(ch["c"][0] - lw / 2, 2), round(lab_cy - lh_f / 2, 2),
                          round(ch["c"][0] + lw / 2, 2), round(lab_cy + lh_f / 2, 2)],
        }
        g_bot = chip_layout[ch["lab"]]["glyph_ink"][3]
        v_top = chip_layout[ch["lab"]]["value_ink"][1]
        v_bot = chip_layout[ch["lab"]]["value_ink"][3]
        l_top = chip_layout[ch["lab"]]["label_ink"][1]
        chip_layout[ch["lab"]]["gap_glyph_to_value"] = round(v_top - g_bot, 2)
        chip_layout[ch["lab"]]["gap_value_to_label"] = round(l_top - v_bot, 2)
        chip_layout[ch["lab"]]["glyph_size"] = round(gsize, 2)
    draw_chips.layout = chip_layout
    return Image.alpha_composite(im, ov)



# --------------------------------------------------------------------------
# age tag ("2 min"), to the right of centred mg/dL on the unit line
# --------------------------------------------------------------------------
AGE_PX = 14
AGE_WT = 750
AGE_PAD_X = 6.0
AGE_PAD_Y = 3.2
AGE_GAP = 6.0
AGE_MIN_CLEAR = 3.0


def age_tag_layout(text, unit_ink, unit_cy, s, font=None):
    """Place a capsule just to the right of `unit_ink` (face px), centred on
    `unit_cy`. Shrink gap/pad/type only if the steps chip would be hit.
    Returns a dict in face px (and the font used at working scale)."""
    steps_x = next((ch["c"][0] for ch in CHIPS if ch["lab"] == "steps"), 370)
    chip_left = steps_x - CHIP_R
    px, gap, pad_x, pad_y = AGE_PX, AGE_GAP, AGE_PAD_X, AGE_PAD_Y
    for _ in range(6):
        f = font or inter(px * s, AGE_WT)
        tb = ink_bbox(text, f)
        tw, th = (tb[2] - tb[0]) / s, (tb[3] - tb[1]) / s
        pw, ph = tw + 2 * pad_x, th + 2 * pad_y
        left = unit_ink[2] + gap
        right = left + pw
        if right <= chip_left - AGE_MIN_CLEAR or (px <= 12 and gap <= 4 and pad_x <= 4.5):
            top, bot = unit_cy - ph / 2, unit_cy + ph / 2
            tx = (left + pad_x) * s - tb[0]
            ty = unit_cy * s - (tb[1] + tb[3]) / 2
            return {
                "pill": (left, top, right, bot),
                "ph": ph, "pw": pw, "font_px": px,
                "text_xy": (tx, ty), "font": f,
                "clearance_to_chip": chip_left - right,
            }
        # tighten, then drop a point of type
        if gap > 4:
            gap = 4.0
        elif pad_x > 4.5:
            pad_x = 4.5
            pad_y = 2.8
        else:
            px -= 1
            font = None
    raise RuntimeError("age tag could not be placed")


def draw_age_tag(im, text, unit_ink, unit_cy, s, style="active", col=None):
    """Active: cream on a night capsule. AOD: dim-cream text, no pill (a night
    fill would count as lit pixels on black)."""
    N = im.size[0]
    lay = age_tag_layout(text, unit_ink, unit_cy, s)
    left, top, right, bot = lay["pill"]
    f = lay["font"]
    if style == "active":
        ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        od = ImageDraw.Draw(ov)
        rad = lay["ph"] / 2 * s
        od.rounded_rectangle((left * s, top * s, right * s, bot * s),
                             radius=rad, fill=rgba(P["night"], 236))
        od.rounded_rectangle((left * s, top * s, right * s, bot * s),
                             radius=rad, outline=rgba(P["sky"], 255), width=max(1, int(1.2 * s)))
        od.text(lay["text_xy"], text, font=f, fill=rgba(P["sky"]), anchor="la")
        im = Image.alpha_composite(im, ov)
    else:
        # AOD: same typographic centre, cream (or supplied) fill, black stroke
        d = ImageDraw.Draw(im)
        fill = col or dim_sky_cream()
        # stroke first via a tiny helper: fill black + cream stroke, then fill
        d.text(lay["text_xy"], text, font=f, fill=rgba((0, 0, 0)),
               stroke_width=max(1, int(1.4 * s)), stroke_fill=fill, anchor="la")
        d.text(lay["text_xy"], text, font=f, fill=fill, anchor="la")
    return im, lay


def dim_sky_cream():
    """Same cream as AOD typography, dim(sky, 0.74). Defined here so v7
    does not import the AOD module."""
    return tuple(max(0, min(255, int(round(c * 0.74)))) for c in P["sky"][:3])


# --------------------------------------------------------------------------
# face
# --------------------------------------------------------------------------
def number_ink_face(text, cx=FACE / 2, cy=Y_NUM):
    """Ink box of the 78 px number, in face px, ink-centred on (cx, cy)."""
    f = inter(NUM_PX, 850)
    nb = ink_bbox(text, f)
    ox = cx - (nb[0] + nb[2]) / 2
    oy = cy - (nb[1] + nb[3]) / 2
    return [ox + nb[0], oy + nb[1], ox + nb[2], oy + nb[3]]


def render_face_v83(px, number=None, trend=None, age=None, time_text=None,
                   urgent_design=None):
    """v8.3 face. Defaults are the live-build mock (151 Flat at 06:40).
    Readings under 55 must be drawn with urgent_design='hotrod', never as
    plain LOW."""
    N = px
    s = N / FACE
    cx = R = N / 2
    number = str(GLUCOSE if number is None else number)
    trend = TREND if trend is None else trend
    age = AGE_TEXT if age is None else age
    time_text = TIME_TEXT if time_text is None else time_text
    reset_chips()

    # Place the number+arrow group (and maybe nudge chips) BEFORE drawing
    # chips. The group is centred at x=225; digits never shrink. Clock / unit
    # stay at x=225.
    ang = DIRECTION_ANGLE.get(trend, 0.0)
    steps0 = next(ch["c"] for ch in CHIPS if ch["lab"] == "steps")
    hr0 = next(ch["c"] for ch in CHIPS if ch["lab"] == "bpm")
    # Clinical: under 55 is urgent low (hot-rod). Never paint it as plain LOW.
    if number.isdigit() and int(number) < 55 and urgent_design is None:
        raise ValueError(
            f"{number} mg/dL is under the urgent-low cutoff of 55; "
            "pass urgent_design='hotrod', not plain LOW"
        )
    frame_inset = 0.0
    if urgent_design == "hotrod":
        g = U2.DESIGNS["hotrod"]
        frame_inset = g["pad_x"] + g["w"] + g["key"]  # 5 + 5.5 + 1.5 = 12
    alay = place_group(number, ang, steps0, hr0, CHIP_R, frame_inset=frame_inset)
    n_ink = alay["number_ink"]
    num_cx = alay["digits_cx"]
    for ch in CHIPS:
        if ch["lab"] == "steps":
            ch["c"] = list(alay["steps_c"])
        elif ch["lab"] == "bpm":
            ch["c"] = list(alay["hr_c"])

    im = Image.new("RGBA", (N, N), rgba(AMOLED))
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wash)
    for rad, col, a in [(0.98, P["night"], 90), (0.86, P["dusk"], 50), (0.62, P["night"], 0)]:
        rr = R * rad
        wd.ellipse((cx - rr, cx - rr, cx + rr, cx + rr), fill=rgba(col, a))
    im = Image.alpha_composite(im, wash.filter(ImageFilter.GaussianBlur(radius=SS * 8)))

    r_in = R * 0.952
    land = Image.alpha_composite(landscape(N), scrims(N))
    m = Image.new("L", (N, N), 0)
    ImageDraw.Draw(m).ellipse((cx - r_in, cx - r_in, cx + r_in, cx + r_in), fill=255)
    im.paste(land, (0, 0), m)

    im = draw_chart(im)
    im = draw_gradient_ring(im, cx, cx, R * 0.985, R * 0.952, alpha=150)
    im = draw_chips(im)

    f_time = inter(TIME_PX * s, 760)
    f_num = inter(NUM_PX * s, 850)
    f_unit = inter(21 * s, 760)
    f_label = inter(14 * s, 800)

    t_bb, _ = put_text_centered(im, cx, Y_TIME * s, time_text, f_time, rgba(P["sky"]),
                                stroke=int(1.3 * s), stroke_fill=rgba(P["night"]))

    num_cx_s = num_cx * s
    origin = (num_cx_s - (ink_bbox(number, f_num)[0] + ink_bbox(number, f_num)[2]) / 2,
              Y_NUM * s - (ink_bbox(number, f_num)[1] + ink_bbox(number, f_num)[3]) / 2)
    geo = None
    low_tag = None
    if urgent_design == "hotrod":
        # Candy-red octagon plate, silver frame, light digits/arrow, LOW tag.
        # Kind is urgent-low (opt-in). Arrow fill is the light digit colour,
        # never plain LOW #FF6B6B.
        kind = "urgent-low"
        ncol = U2.DIGIT
        n_bb_work = [v * s for v in n_ink]
        im, geo = U2.draw_active_badge(im, n_bb_work, s, "hotrod", dim=1.0)
        n_bb = U2.digits_active(im, num_cx_s, Y_NUM * s, number, f_num, s, "hotrod",
                                put_text_centered, rgba, dim=1.0, n_bb_work=n_bb_work)
        arrow_fill = U2.DIGIT
        ink = None
    elif False:
        pass
    else:
        kind = G.number_kind(number, trend=trend)
        ncol = G.solid_color(kind)  # None for tie-dye
    if urgent_design == "hotrod":
        pass
    elif kind == "tiedye":
        n_bb, _ = put_text_centered(im, num_cx_s, Y_NUM * s, number, f_num, rgba(P["night"]),
                                    stroke=int(1.3 * s), stroke_fill=rgba(P["night"]))
        fill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(fill).text(origin, number, font=f_num, fill=(255, 255, 255, 255), anchor="la")
        ink = G.ink_bbox_of(fill)
        dyed = G.paint_tiedye(fill, ink)
        soft = dyed.copy()
        soft.putalpha(soft.split()[-1].point(lambda a: int(a * 0.45)))
        im = Image.alpha_composite(im, soft.filter(ImageFilter.GaussianBlur(radius=4 * s)))
        im = Image.alpha_composite(im, dyed)
        arrow_fill = None  # tie-dye the arrow
    else:
        # in-range / high / low: night outline, solid kind colour, soft glow
        # (same treatment as states/lib_states.py for a non-tie-dye number)
        gl = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(gl).text(origin, number, font=f_num, fill=rgba(ncol, 110), anchor="la")
        im = Image.alpha_composite(im, gl.filter(ImageFilter.GaussianBlur(radius=4 * s)))
        n_bb, _ = put_text_centered(im, num_cx_s, Y_NUM * s, number, f_num, rgba(ncol),
                                    stroke=int(1.3 * s), stroke_fill=rgba(P["night"]))
        arrow_fill = ncol
        ink = None

    # Number is ink-centred on the group (num_cx); clock and unit stay at 225.
    a_origin = (alay["origin"][0] * s, alay["origin"][1] * s)
    a_len, a_w = alay["length"] * s, alay["width"] * s
    under = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    draw_arrow(ImageDraw.Draw(under), a_origin, a_len, ang, a_w * 1.55, rgba(P["night"]))
    im = Image.alpha_composite(im, under)
    arr = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    if arrow_fill is None:
        draw_arrow(ImageDraw.Draw(arr), a_origin, a_len, ang, a_w, (255, 255, 255, 255))
        im = Image.alpha_composite(im, G.paint_tiedye(arr, ink))
    else:
        draw_arrow(ImageDraw.Draw(arr), a_origin, a_len, ang, a_w, rgba(arrow_fill))
        im = Image.alpha_composite(im, arr)

    u_bb, _ = put_text_centered(im, cx, Y_UNIT * s, UNIT, f_unit, rgba(P["sky"]),
                                stroke=int(1.1 * s), stroke_fill=rgba(P["night"]))
    unit_ink = [v / s for v in u_bb]
    im, age_lay = draw_age_tag(im, age, unit_ink, Y_UNIT, s, style="active")
    if urgent_design == "hotrod":
        im, low_tag = U2.draw_low_tag(im, s, unit_ink, Y_UNIT, "hotrod", False,
                                      inter, put_text_centered, rgba, ink_bbox)

    row_clear = arrow_row_clearance(
        alay["origin"], alay["length"], ang, alay["width"],
        unit_ink, age_lay["pill"], low_tag,
    )

    label = "EXAMPLE DATA"
    track = 1.4 * s
    adv = [f_label.getlength(c) for c in label]
    total = sum(adv) + track * (len(label) - 1)
    eb = ink_bbox("E", f_label)
    pill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(pill).rounded_rectangle((cx - total / 2 - 10 * s, Y_LABEL * s - 10.5 * s,
                                            cx + total / 2 + 10 * s, Y_LABEL * s + 10.5 * s),
                                           radius=10.5 * s, fill=rgba(P["night"], 225))
    im = Image.alpha_composite(im, pill)
    d = ImageDraw.Draw(im)
    x = cx - total / 2
    ys = Y_LABEL * s - (eb[1] + eb[3]) / 2
    lb0 = lb1 = None
    for c, w in zip(label, adv):
        d.text((x, ys), c, font=f_label, fill=rgba(P["sky"]), anchor="la")
        if c != " ":
            bb = ink_bbox(c, f_label)
            lb0 = x + bb[0] if lb0 is None else lb0
            lb1 = x + bb[2]
        x += w + track

    mask = Image.new("L", (N, N), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, N - 1, N - 1), fill=255)
    out = im.copy()
    out.putalpha(ImageChops.multiply(out.split()[-1], mask))
    info = {
        "face_cx_px": FACE / 2,
        "time_text": time_text,
        "time_ink_center_x": round((t_bb[0] + t_bb[2]) / 2 / s, 2),
        "time_ink": [round(v / s, 2) for v in t_bb],
        "number": number,
        "number_ink": [round(v, 2) for v in n_ink],
        "number_ink_drawn": [round(v / s, 2) for v in n_bb],
        "number_ink_center_x": round((n_bb[0] + n_bb[2]) / 2 / s, 2),
        "number_ink_center_y": round((n_bb[1] + n_bb[3]) / 2 / s, 2),
        "unit_ink_center_x": round((u_bb[0] + u_bb[2]) / 2 / s, 2),
        "age_pill": [round(v, 2) for v in age_lay["pill"]],
        "age_clearance_to_chip": round(age_lay["clearance_to_chip"], 2),
        "age_font_px": age_lay["font_px"],
        "age_text": age,
        "label_ink_center_x": round((lb0 + lb1) / 2 / s, 2),
        "arrow": trend,
        "arrow_angle_deg_screen": round(ang, 1),
        "arrow_origin": [round(v, 2) for v in alay["origin"]],
        "arrow_tip": [round(v, 2) for v in alay["tip"]],
        "arrow_gap_px": round(alay["gap"], 2),
        "arrow_length_px": round(alay["length"], 2),
        "arrow_width_px": round(alay["width"], 2),
        "arrow_y_nudge_px": ARROW_Y_NUDGE,
        "arrow_mid_y_px": round(alay["mid_y"], 2),
        "arrow_clearance_to_steps_px": round(alay["clearance_to_steps"], 2),
        "arrow_clearance_to_unit_px": round(row_clear["unit"], 2),
        "arrow_clearance_to_age_px": round(row_clear["age"], 2),
        "arrow_clearance_to_low_tag_px": None if "low_tag" not in row_clear else round(row_clear["low_tag"], 2),
        "arrow_row_clearance_px": round(row_clear["min"], 2),
        "min_row_clearance_px": MIN_ROW_CLEAR,
        "unit_ink": [round(v, 2) for v in unit_ink],
        "arrow_gap_tightened_below_spec": alay["gap_tightened"],
        "arrow_shortened": alay["arrow_shortened"],
        "spec_arrow_gap_px": ARROW_GAP,
        "min_chip_clearance_px": MIN_CHIP_CLEAR,
        "group_width_px": round(alay["group_width"], 2),
        "group_ink_w_px": round(alay["ink_w"], 2),
        "group_arrow_dx_px": round(alay["arrow_dx"], 2),
        "digits_left_px": round(alay["digits_left"], 2),
        "digits_cx_px": round(alay["digits_cx"], 2),
        "gap_hr_to_digits_px": round(alay["gap_left"], 2),
        "gap_arrow_to_steps_px": round(alay["gap_right"], 2),
        "gap_delta_px": round(alay["gap_left"] - alay["gap_right"], 2),
        "gap_hr_to_ink_px": round(alay["gap_left_ink"], 2),
        "frame_inset_px": round(alay["frame_inset"], 2),
        "block_left_px": round(alay["block_left"], 2),
        "block_right_px": round(alay["block_right"], 2),
        "chip_shift_px": round(alay["chip_shift"], 2),
        "urgent_design": urgent_design,
        "urgent_low_cutoff": 55,
        "low_tag": None if low_tag is None else [round(v, 2) for v in low_tag],
        "hotrod_key": None if geo is None else [round(v, 2) for v in geo["key"]],
        "hotrod_outer": None if geo is None else [round(v, 2) for v in geo["outer"]],
        "hotrod_plate": None if geo is None else [round(v, 2) for v in geo["plate"]],
        "iob_c": [IOB_CX, IOB_CY],
        "iob_r": CHIP_R,
        "iob_top_px": IOB_CY - CHIP_R,
        "iob_bottom_px": IOB_CY + CHIP_R,
        "iob_clearance_to_hour_pills_px": round((IOB_CY - CHIP_R) - 266.1, 2),
        "iob_clearance_to_notif_px": round(NOTIF_ZONE[1] - (IOB_CY + CHIP_R), 2),
        "iob_bottom_third_line_px": 300,
        "iob_top_vs_bottom_third_px": round(300 - (IOB_CY - CHIP_R), 2),  # >0: top is above y=300
        "iob_bottom_vs_bottom_third_px": round((IOB_CY + CHIP_R) - 300, 2),  # >0: bottom is below y=300
        "iob_center_vs_bottom_third_px": round(IOB_CY - 300, 2),
        "iob_sun_gap_px": round(math.hypot(SUN[0] - IOB_CX, SUN[1] - IOB_CY) - (SUN[2] + CHIP_R), 2),
        "notif_zone": list(NOTIF_ZONE),
        "horizon_y": HZ,
        "chips": {ch["lab"]: {"c": [round(ch["c"][0], 2), round(ch["c"][1], 2)],
                              "home": list(CHIP_HOME[ch["lab"]]),
                              "val": ch["val"]} for ch in CHIPS},
        "glucose_kind": kind,
        "glucose_color": None if ncol is None else "#{:02X}{:02X}{:02X}".format(*ncol),
        "glucose_value": int(number) if number.isdigit() else number,
        "number_font_px": NUM_PX, "time_font_px": TIME_PX,
        "y_time": Y_TIME, "y_num": Y_NUM, "y_unit": Y_UNIT,
        "x_labels": getattr(draw_chart, "x_labels", []),
        "y_labels": getattr(draw_chart, "y_labels", []),
        "label_cy": getattr(draw_chart, "label_cy", None),
        "chart_box": list(CHART),
        "chip_layout": getattr(draw_chips, "layout", {}),
    }
    return out, info


def annotate_notif_zone(im):
    """Faint dashed reserved-zone outline. For the annotated variant only."""
    s = im.size[0] / FACE
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    l, t0, r, b = NOTIF_ZONE
    box = (l * s, t0 * s, r * s, b * s)
    col = (248, 234, 176, 200)
    # dashed rectangle, 4 px dashes, 3 px gaps, 1.25 px stroke (face)
    dash, gap, w = 4 * s, 3 * s, max(1, int(1.25 * s))
    x0, y0, x1, y1 = box

    def dashed(p0, p1):
        dx, dy = p1[0] - p0[0], p1[1] - p0[1]
        dist = math.hypot(dx, dy) or 1
        ux, uy = dx / dist, dy / dist
        pos = 0.0
        on = True
        while pos < dist:
            take = dash if on else gap
            a, z = pos, min(dist, pos + take)
            if on:
                d.line((p0[0] + ux * a, p0[1] + uy * a,
                        p0[0] + ux * z, p0[1] + uy * z), fill=col, width=w)
            pos = z
            on = not on

    dashed((x0, y0), (x1, y0))
    dashed((x1, y0), (x1, y1))
    dashed((x1, y1), (x0, y1))
    dashed((x0, y1), (x0, y0))
    out = Image.alpha_composite(im.convert("RGBA"), ov)
    return out


def _save_face(hi, path):
    hi.resize((FACE, FACE), Image.LANCZOS).save(path)
    return path


def _report(tag, info):
    print(f"{tag}: digits_cx={info['digits_cx_px']}  "
          f"gap_L={info['gap_hr_to_digits_px']}  gap_R={info['gap_arrow_to_steps_px']}  "
          f"delta={info['gap_delta_px']}  len={info['arrow_length_px']}  "
          f"chip_shift={info['chip_shift_px']}  shortened={info['arrow_shortened']}  "
          f"kind={info['glucose_kind']}  "
          f"row_clear={info['arrow_row_clearance_px']}  "
          f"age={info['arrow_clearance_to_age_px']}  "
          f"unit={info['arrow_clearance_to_unit_px']}")


def main():
    variants = [
        ("151", "Flat", None, OUT_FACE, OUT_MEASURE),
        ("388", "FortyFiveUp", None, OUT_WIDE, OUT_DIR / "v8.3-388.json"),
        ("62", "FortyFiveDown", None,
         OUT_DIR / "longboard-watchface-450-v8.3-62.png", OUT_DIR / "v8.3-62.json"),
        ("100", "Flat", None, OUT_DIR / "longboard-watchface-450-v8.3-100.png",
         OUT_DIR / "v8.3-100.json"),
        ("48", "FortyFiveDown", "hotrod",
         OUT_DIR / "longboard-watchface-450-v8.3-48-hotrod.png",
         OUT_DIR / "v8.3-48-hotrod.json"),
    ]
    faces = {}
    infos = {}
    for number, trend, design, png, js in variants:
        hi, info = render_face_v83(FACE * SS, number=number, trend=trend,
                                   urgent_design=design)
        _save_face(hi, png)
        js.write_text(json.dumps(info, indent=2))
        faces[number] = hi
        infos[number] = info
        _report(f"{number} {trend}", info)
        if number == "151":
            pres = v1.render_presentation(hi).resize((PRES, PRES), Image.LANCZOS).convert("RGB")
            pres.save(OUT_PRES)
            print("wrote", OUT_PRES)

    # Annotated 151: reserved-zone outline only, not on the hero.
    ann = annotate_notif_zone(faces["151"].resize((FACE, FACE), Image.LANCZOS))
    ann_path = OUT_DIR / "longboard-watchface-450-v8.3-annotated.png"
    ann.save(ann_path)
    print("wrote", ann_path)
    print("wrote", OUT_FACE)
    print("IOB", infos["151"]["iob_c"], "r", infos["151"]["iob_r"],
          "bottom", infos["151"]["iob_bottom_px"],
          "notif_clearance", infos["151"]["iob_clearance_to_notif_px"])


if __name__ == "__main__":
    main()
