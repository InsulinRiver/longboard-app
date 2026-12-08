#!/usr/bin/env python3
"""Longboard watch face v8 for Google Pixel Watch 5.

v8 is v7, with glucose colours matching the Longboard app (wt-r49-verify @
5388dcf). The hero is a tie-dye example (98 Flat, in the 75-105 band). The
curve uses plotStrokeColor hard stops; a translucent DeepRiver fill marks
the 70-180 band. Landscape, ring, chips, axes, clock labels and the age tag
are unchanged from v7.
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

sys.path.insert(0, str(Path(__file__).parent))
import render_watchface as v1  # noqa: E402
import render_watchface_v2 as v2  # noqa: E402
from render_watchface import (  # noqa: E402
    AMOLED, FACE, P, PRES, SS, TIME_TEXT, UNIT,
    catmull_rom, draw_arrow, draw_gradient_ring, inter, rgba, lerp_rgb,
)
import glucose_style as G  # noqa: E402
from render_watchface_v2 import (  # noqa: E402
    ink_bbox, put_text_centered, sc, poly, wavy_band, peak,
)

OUT_DIR = Path(__file__).resolve().parent
OUT_PRES = OUT_DIR / "longboard-pixel-watch-5-v8.png"
OUT_FACE = OUT_DIR / "longboard-watchface-450-v8.png"
OUT_MEASURE = OUT_DIR / "v8-centering-report.json"

S = SS
HZ = 282                 # horizon (face px)
SUN = (302, HZ, 31)      # right of centre, sitting on the horizon
BAND_LO, BAND_HI = 70, 180
WHITE = (246, 248, 244)  # the thin highlight stripe in the website river

# Hero is a tie-dye example: 98 mg/dL, Flat. Same 3-hour shape as v1, landed at 98.
GLUCOSE = 98
CURVE = [
    (3.00, 165),
    (2.50, 176),
    (2.10, 160),
    (1.65, 132),
    (1.20, 108),
    (0.80, 94),
    (0.42, 82),
    (0.20, 90),
    (0.00, 98),
]

# sizes carried over from v2
NUM_PX, TIME_PX = 78, 62
Y_TIME, Y_NUM, Y_UNIT, Y_LABEL = 55, 119, 167, 419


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

    # Time axis: clock times on the hour. Face time is 10:24, so the window
    # is 7:24–10:24. Labels are 8am, 9am, 10am (7:24 is unlabelled). Ticks
    # sit at the true positions. "now" is dropped — it would collide with 10am.
    # Labels are 14px with a night outline and a dark pill, same as v5.
    # A label over the sun slides away from the sun, toward the nearer side.
    hours = [(-2.4, "8am"), (-1.4, "9am"), (-0.4, "10am")]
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
    for x in xs:
        td.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(P["night"]), width=int(3.2 * S))
        td.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(P["sky"]), width=int(1.6 * S))

    f_ax = inter(14 * S, 750)
    label_cy = tick_bot + 11.0  # face px, centre of the label row
    sun_x, sun_y, sun_r = SUN
    pad_x, pad_y = 3.5, 2.0
    for x, (_, lab) in zip(xs, hours):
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
    dict(c=(80, 132), g=glyph_heart, col=P["rose"], val="72", lab="bpm"),
    dict(c=(225, 366), g=glyph_drop, col=P["aqua"], val="1.4 U", lab="IOB"),
    dict(c=(370, 132), g=glyph_foot, col=P["gold"], val="6,412", lab="steps"),
]
CHIP_R = 33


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
        od.ellipse((cx - r, cy - r, cx + r, cy + r), fill=rgba(P["night"], 218))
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
    chip_left = 370 - CHIP_R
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
def render_face_v8(px):
    N = px
    s = N / FACE
    cx = R = N / 2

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
    im = draw_gradient_ring(im, cx, cx, R * 0.985, R * 0.952, alpha=150)  # unchanged from v1/v2
    im = draw_chips(im)

    f_time = inter(TIME_PX * s, 760)
    f_num = inter(NUM_PX * s, 850)
    f_unit = inter(21 * s, 760)
    f_label = inter(14 * s, 800)

    t_bb, _ = put_text_centered(im, cx, Y_TIME * s, TIME_TEXT, f_time, rgba(P["sky"]),
                                stroke=int(1.3 * s), stroke_fill=rgba(P["night"]))
    num = str(GLUCOSE)
    nb = ink_bbox(num, f_num)
    origin = (cx - (nb[0] + nb[2]) / 2, Y_NUM * s - (nb[1] + nb[3]) / 2)
    # night outline, then tie-dye fill on top (same ink box as TieDyeMath)
    n_bb, _ = put_text_centered(im, cx, Y_NUM * s, num, f_num, rgba(P["night"]),
                                stroke=int(1.3 * s), stroke_fill=rgba(P["night"]))
    fill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(fill).text(origin, num, font=f_num, fill=(255, 255, 255, 255), anchor="la")
    ink = G.ink_bbox_of(fill)
    dyed = G.paint_tiedye(fill, ink)
    soft = dyed.copy()
    soft.putalpha(soft.split()[-1].point(lambda a: int(a * 0.45)))
    im = Image.alpha_composite(im, soft.filter(ImageFilter.GaussianBlur(radius=4 * s)))
    im = Image.alpha_composite(im, dyed)

    ang = 0.0  # Flat, per the tie-dye example
    a_len, a_w, gap = 40 * s, 6.8 * s, 12 * s
    a_origin = (n_bb[2] + gap, (n_bb[1] + n_bb[3]) / 2 + 4 * s)
    under = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    draw_arrow(ImageDraw.Draw(under), a_origin, a_len, ang, a_w * 1.55, rgba(P["night"]))
    im = Image.alpha_composite(im, under)
    arr = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    draw_arrow(ImageDraw.Draw(arr), a_origin, a_len, ang, a_w, (255, 255, 255, 255))
    im = Image.alpha_composite(im, G.paint_tiedye(arr, ink))

    u_bb, _ = put_text_centered(im, cx, Y_UNIT * s, UNIT, f_unit, rgba(P["sky"]),
                                stroke=int(1.1 * s), stroke_fill=rgba(P["night"]))
    unit_ink = [v / s for v in u_bb]
    im, age_lay = draw_age_tag(im, "2 min", unit_ink, Y_UNIT, s, style="active")

    # EXAMPLE DATA on a slim dark pill so it holds against the river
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
        "time_ink_center_x": round((t_bb[0] + t_bb[2]) / 2 / s, 2),
        "number_ink_center_x": round((n_bb[0] + n_bb[2]) / 2 / s, 2),
        "unit_ink_center_x": round((u_bb[0] + u_bb[2]) / 2 / s, 2),
        "age_pill": [round(v, 2) for v in age_lay["pill"]],
        "age_clearance_to_chip": round(age_lay["clearance_to_chip"], 2),
        "label_ink_center_x": round((lb0 + lb1) / 2 / s, 2),
        "arrow_angle_deg_screen": round(ang, 1),
        "glucose_kind": "tiedye",
        "glucose_value": GLUCOSE,
        "number_font_px": NUM_PX, "time_font_px": TIME_PX,
        "chip_layout": getattr(draw_chips, "layout", {}),
    }
    return out, info


def main():
    face_hi, info = render_face_v8(FACE * SS)
    face_hi.resize((FACE, FACE), Image.LANCZOS).save(OUT_FACE)
    pres = v1.render_presentation(face_hi).resize((PRES, PRES), Image.LANCZOS).convert("RGB")
    pres.save(OUT_PRES)
    OUT_MEASURE.write_text(json.dumps(info, indent=2))
    print(json.dumps(info, indent=2))


if __name__ == "__main__":
    main()
