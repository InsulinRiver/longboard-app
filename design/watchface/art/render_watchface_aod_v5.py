#!/usr/bin/env python3
"""Longboard watch face — always-on / ambient display v5 for Pixel Watch 5.

AOD-v4 plus app-matched glucose colours (wt-r49-verify @ 5388dcf). The hero
is a tie-dye example (98 Flat): a gradient stroke on a black fill. Curve
uses plotStrokeColor hard stops, dimmed for AOD. No solid DeepRiver band
(it would blow the 15% lit budget); the 70/180 cream rails remain. Chip
rings, typography, age tag and EXAMPLE DATA are unchanged from v4.
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, str(Path(__file__).parent))
import render_watchface as v1  # noqa: E402
import render_watchface_v6 as v6  # noqa: E402
import render_watchface_v7 as v7  # noqa: E402
import render_watchface_v8 as v8  # noqa: E402
import glucose_style as G  # noqa: E402
from render_watchface import (  # noqa: E402
    FACE, P, PRES, SS, TIME_TEXT, UNIT,
    catmull_rom, inter, rgba,
)
from render_watchface_v8 import CURVE, GLUCOSE  # noqa: E402
from render_watchface_v2 import ink_bbox, put_text_centered  # noqa: E402
from render_watchface_v6 import (  # noqa: E402
    BAND_LO, BAND_HI, CHART, CHIP_R, HZ, INSET, INSET_L, NUM_PX, RIVER_CL, SUN,
    TIME_PX, Y_LABEL, Y_NUM, Y_TICKS, Y_TIME, Y_UNIT, YLO, YHI,
    curve_xy, trend_angle,
)

OUT_DIR = Path(__file__).resolve().parent
OUT_PRES = OUT_DIR / "longboard-pixel-watch-5-aod-v5.png"
OUT_FACE = OUT_DIR / "longboard-watchface-450-aod-v5.png"
OUT_VS = OUT_DIR / "longboard-watch-v8-vs-aod-v5.png"
OUT_MEASURE = OUT_DIR / "aod-v5-centering-report.json"

S = SS
BLACK = (0, 0, 0)


def dim(rgb, t):
    return tuple(max(0, min(255, int(round(c * t)))) for c in rgb[:3])


# Dimmed IR palette — bright enough to read on black, dim enough for AOD
CREAM = dim(P["sky"], 0.74)
CHIP_LAB = CREAM               # 9.34:1; was sky x0.58, 5.90:1
AQUA = dim(P["aqua"], 0.78)   # 7.55:1 on black (was x0.70, 6.16:1)
GOLD = dim(P["gold"], 0.62)
TEAL = dim(P["teal"], 0.62)
ROSE = dim(P["rose"], 0.68)
MAUVE = dim(P["mauve"], 0.78)
PLUM = dim(P["plum"], 0.80)
BLUSH = dim(P["blush"], 0.58)
MINT = dim(P["mint"], 0.55)


def stroke_poly(d, pts, col, w, holes=None):
    """Stroke a polyline, dropping segments that enter a keep-out disc."""
    if len(pts) < 2:
        return
    holes = holes or []

    def in_hole(p):
        for hx, hy, hr in holes:
            if (p[0] - hx) ** 2 + (p[1] - hy) ** 2 < hr * hr:
                return True
        return False

    seg = []
    for p in pts:
        if in_hole(p):
            if len(seg) >= 2:
                d.line(seg, fill=col, width=w, joint="curve")
            seg = []
        else:
            seg.append(p)
    if len(seg) >= 2:
        d.line(seg, fill=col, width=w, joint="curve")


def peak_outline(d, ax, base, h, hw, col, w, lean):
    """Silhouette of a v5 peak: left foot, apex, right foot."""
    h = h * 1.15
    ay = base - h
    ax2 = ax + lean * hw
    bl, br = ax - hw, ax + hw
    pts = [(bl * S, base * S), (ax2 * S, ay * S), (br * S, base * S)]
    stroke_poly(d, pts, col, w)


# --------------------------------------------------------------------------
# landscape as thin line art
# --------------------------------------------------------------------------
def river_banks():
    pts = catmull_rom(RIVER_CL, n_per=60)
    n = len(pts)

    def half(i):
        t = i / (n - 1)
        return 1.6 + 128 * t ** 1.55

    nrm = []
    for i, (x, y) in enumerate(pts):
        j0, j1 = max(0, i - 1), min(n - 1, i + 1)
        tx, ty = pts[j1][0] - pts[j0][0], pts[j1][1] - pts[j0][1]
        m = math.hypot(tx, ty) or 1.0
        nrm.append((-ty / m, tx / m))

    def bank(u):
        out = []
        for i, (x, y) in enumerate(pts):
            nx, ny = nrm[i]
            k = half(i) * (1 - 2 * u)
            out.append(((x + nx * k) * S, (y + ny * k * 0.72) * S))
        return out

    return bank(0.02), bank(0.98)


# keep-out discs in working pixels (IOB chip, EXAMPLE DATA)
HOLE_IOB = (225 * S, 366 * S, 38 * S)
HOLE_LABEL = (225 * S, 419 * S, 28 * S)


def draw_landscape(d, sw):
    """Horizon, sun outline, mountain silhouettes, river banks. Thin strokes only."""
    holes = [HOLE_IOB, HOLE_LABEL]
    # horizon, broken so it doesn't run through the sun disc
    sx, sy, sr = SUN
    d.line((8 * S, HZ * S, (sx - sr - 4) * S, HZ * S), fill=rgba(MAUVE), width=sw)
    d.line(((sx + sr + 4) * S, HZ * S, (FACE - 8) * S, HZ * S), fill=rgba(MAUVE), width=sw)
    # sun — gold arc sitting on the horizon
    d.arc(((sx - sr) * S, (sy - sr) * S, (sx + sr) * S, (sy + sr) * S),
          start=190, end=350, fill=rgba(GOLD), width=sw + 1)
    d.arc(((sx - sr + 3) * S, (sy - sr + 3) * S, (sx + sr - 3) * S, (sy + sr - 3) * S),
          start=200, end=340, fill=rgba(dim(P["sky"], 0.50)), width=max(1, sw - 1))

    # back range — inverted-V silhouettes along the plateau, modest width
    b = HZ + 22
    for ax, h, hw, col, lean in [
        (50, 38, 40, BLUSH, -0.2),
        (118, 30, 34, MAUVE, -0.15),
        (200, 22, 44, BLUSH, 0.15),
        (400, 32, 38, MAUVE, 0.2),
    ]:
        peak_outline(d, ax, b, h, hw, rgba(col), sw, lean)
    # mid range, kept out of the river's mouth and the IOB chip
    m = HZ + 48
    for ax, h, hw, col, lean in [
        (36, 48, 42, ROSE, -0.2),
        (100, 34, 36, PLUM, -0.15),
        (360, 36, 40, ROSE, 0.15),
        (424, 44, 36, ROSE, 0.2),
    ]:
        peak_outline(d, ax, m, h, hw, rgba(col), sw, lean)
    # front-right peaks only, to the right of the IOB chip
    peak_outline(d, 355, 410, 48, 36, rgba(TEAL), sw, 0.05)
    peak_outline(d, 410, 400, 36, 32, rgba(ROSE), sw, 0.1)

    # river — two thin edge lines from the horizon, off the bottom edge
    left, right = river_banks()
    stroke_poly(d, left, rgba(TEAL), sw + 1, holes)
    stroke_poly(d, right, rgba(AQUA), sw + 1, holes)


# --------------------------------------------------------------------------
# thin dim palette ring (same midline as the v5 ring)
# --------------------------------------------------------------------------
def draw_ring(im, cx, cy, r, width, alpha_scale=0.42):
    stops = [
        P["teal"], P["aqua"], P["mint"], P["sky"], P["gold"], P["coral"],
        P["rose"], P["magenta"], P["plum"], P["violet"], P["deep"], P["teal"],
    ]
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    steps = 180
    for i in range(steps):
        t0 = i / steps
        t1 = (i + 1) / steps + 0.003
        pos = t0 * (len(stops) - 1)
        k = int(pos)
        frac = pos - k
        col = tuple(int(stops[k][j] + (stops[min(k + 1, len(stops) - 1)][j] - stops[k][j]) * frac)
                    for j in range(3))
        col = dim(col, alpha_scale / 0.42 * 0.55)  # keep the ring visibly dim
        a0, a1 = 360 * t0 - 90, 360 * t1 - 90
        d.arc((cx - r, cy - r, cx + r, cy + r), start=a0, end=a1, fill=rgba(col), width=width)
    return Image.alpha_composite(im, ov)


# --------------------------------------------------------------------------
# curve + axes
# --------------------------------------------------------------------------
def draw_chart(im):
    N = im.size[0]
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    x0, y0, x1, y1 = CHART
    yh, yl = curve_xy(0, BAND_HI)[1], curve_xy(0, BAND_LO)[1]

    # faint horizontal gridlines at 70 and 180
    for mg in Y_TICKS:
        yy = curve_xy(0, mg)[1]
        d.line(((x0 + 4) * S, yy * S, (x1 - 6) * S, yy * S),
               fill=rgba(CREAM, 70), width=max(1, int(1.0 * S)))

    dense = catmull_rom(list(CURVE), n_per=40)
    xy = [(curve_xy(t, v)[0] * S, curve_xy(t, v)[1] * S) for t, v in dense]
    lw = max(2, int(2.2 * S))
    for i in range(len(xy) - 1):
        col = dim(G.plot_stroke_color(dense[i][1]), 0.88)
        d.line([xy[i], xy[i + 1]], fill=rgba(col), width=lw)
        r = lw / 2
        d.ellipse((xy[i][0] - r, xy[i][1] - r, xy[i][0] + r, xy[i][1] + r), fill=rgba(col))
    # now-dot: outline ring, tiny dim fill (small, not a large area)
    nx, ny = xy[-1]
    nc = dim(G.plot_stroke_color(dense[-1][1]), 0.90)
    r1, r2 = 6.0 * S, 2.2 * S
    d.ellipse((nx - r1, ny - r1, nx + r1, ny + r1), outline=rgba(CREAM), width=max(1, int(1.5 * S)))
    d.ellipse((nx - r2, ny - r2, nx + r2, ny + r2), fill=rgba(nc))

    # X axis: clock times on the hour (8am, 9am, 10am). Face time is 10:24.
    # 7:24 at the left is unlabelled; "now" is omitted so it does not hit 10am.
    hours = [(-2.4, "8am"), (-1.4, "9am"), (-0.4, "10am")]
    xs = [x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET) for h, _ in hours]
    tick_top, tick_bot = yl + 1.0, yl + 6.0
    for x in xs:
        d.line((x * S, yh * S, x * S, yl * S), fill=rgba(CREAM, 50), width=max(1, int(1.0 * S)))
        d.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(CREAM), width=max(1, int(1.4 * S)))

    f_ax = inter(14 * S, 750)
    label_cy = tick_bot + 11.0
    sun_x, sun_y, sun_r = SUN
    for x, (_, lab) in zip(xs, hours):
        bb = ink_bbox(lab, f_ax)
        bw, bh = (bb[2] - bb[0]) / S, (bb[3] - bb[1]) / S
        cx_l = x
        step = -0.5 if x >= sun_x else 0.5
        for _ in range(160):
            left, top, right, bot = cx_l - bw / 2, label_cy - bh / 2, cx_l + bw / 2, label_cy + bh / 2
            sx = min(max(sun_x, left), right)
            sy = min(max(sun_y, top), bot)
            if (sx - sun_x) ** 2 + (sy - sun_y) ** 2 >= (sun_r + 10) ** 2:
                break
            cx_l -= step
        d.text((cx_l * S - (bb[0] + bb[2]) / 2, label_cy * S - (bb[1] + bb[3]) / 2),
               lab, font=f_ax, fill=rgba(CREAM), anchor="la")

    # Y axis labels at 70 and 180, left gutter, no pills
    f_y = inter(13 * S, 750)
    y_anchor = x0 + 20
    for mg in Y_TICKS:
        yy = curve_xy(0, mg)[1]
        lab = str(mg)
        bb = ink_bbox(lab, f_y)
        bw = (bb[2] - bb[0]) / S
        cx_l = y_anchor - bw / 2
        d.text((cx_l * S - (bb[0] + bb[2]) / 2, yy * S - (bb[1] + bb[3]) / 2),
               lab, font=f_y, fill=rgba(CREAM), anchor="la")
    return Image.alpha_composite(im, ov)


# --------------------------------------------------------------------------
# outline glyphs + outline chips
# --------------------------------------------------------------------------
def glyph_heart_outline(d, cx, cy, size, col, w):
    pts = []
    for k in range(120):
        t = 2 * math.pi * k / 120
        x = 16 * math.sin(t) ** 3
        y = -(13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))
        pts.append((cx + x * size / 34.0, cy + y * size / 34.0 + size * 0.04))
    pts.append(pts[0])
    d.line(pts, fill=col, width=w, joint="curve")


def _rot_ellipse_outline(d, cx, cy, rx, ry, ang_deg, col, w):
    a = math.radians(ang_deg)
    pts = []
    for k in range(48):
        t = 2 * math.pi * k / 48
        x, y = rx * math.cos(t), ry * math.sin(t)
        pts.append((cx + x * math.cos(a) - y * math.sin(a), cy + x * math.sin(a) + y * math.cos(a)))
    pts.append(pts[0])
    d.line(pts, fill=col, width=w, joint="curve")


def glyph_foot_outline(d, cx, cy, size, col, w):
    k = size / 20.0
    for ox, oy, ang in [(-5.2, 0.2, 18), (5.2, 0.8, 18)]:
        x, y = cx + ox * k, cy + oy * k
        _rot_ellipse_outline(d, x, y + 0.2 * k, 2.8 * k, 4.4 * k, ang, col, w)
        _rot_ellipse_outline(d, x - 0.2 * k, y + 5.4 * k, 2.1 * k, 2.2 * k, ang, col, w)
        a = math.radians(ang)
        for tx, ty, tr in [(-2.2, -5.0, 1.15), (0.15, -5.6, 1.1), (2.4, -4.8, 1.0)]:
            px = x + (tx * math.cos(a) - ty * math.sin(a)) * k
            py = y + (tx * math.sin(a) + ty * math.cos(a)) * k
            r = tr * k
            d.ellipse((px - r, py - r, px + r, py + r), outline=col, width=w)


def glyph_drop_outline(d, cx, cy, size, col, w):
    k = size / 20.0
    r = 6.4 * k
    cyc = cy + 3.2 * k
    d.ellipse((cx - r, cyc - r, cx + r, cyc + r), outline=col, width=w)
    tip = (cx, cy - 10.2 * k)
    d.line([tip, (cx - r * 0.93, cyc - r * 0.35)], fill=col, width=w)
    d.line([tip, (cx + r * 0.93, cyc - r * 0.35)], fill=col, width=w)


def _glyph_ink(fn, size_face, s, w_face=1.5):
    pad = int(size_face * s * 3)
    tmp = Image.new("L", (max(8, pad * 2), max(8, pad * 2)), 0)
    fn(ImageDraw.Draw(tmp), pad, pad, size_face * s, 255, max(1, int(w_face * s)))
    b = tmp.getbbox()
    if not b:
        return (-size_face / 2, -size_face / 2, size_face / 2, size_face / 2)
    return ((b[0] - pad) / s, (b[1] - pad) / s, (b[2] - pad) / s, (b[3] - pad) / s)


# v3: chip rings/glyphs lifted to >= 7:1 on black; v4 leaves these tints unchanged
from render_watchface import lerp_rgb  # noqa: E402
CHIP_BLUSH = dim(P["blush"], 0.85)                              # (207,139,160)  7.85:1
PALE_GOLD = dim(lerp_rgb(P["gold"], P["sky"], 0.45), 0.78)      # pale gold
CHIPS = [
    dict(c=(80, 132), g=glyph_heart_outline, col=CHIP_BLUSH, val="72", lab="bpm"),
    dict(c=(225, 366), g=glyph_drop_outline, col=AQUA, val="1.4 U", lab="IOB"),
    dict(c=(370, 132), g=glyph_foot_outline, col=PALE_GOLD, val="6,412", lab="steps"),
]


def draw_chips(im):
    """Outline chips, same centres and stacking as v5, dim solid values."""
    N = im.size[0]
    s = S
    GAP, RING, PAD = 4.0, 1.5, 5.0
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    f_val = inter(17 * s, 830)
    f_lab = inter(13 * s, 780)
    gw = 1.8  # glyph stroke, face px
    layout = {}
    for ch in CHIPS:
        cx, cy = ch["c"][0] * s, ch["c"][1] * s
        r = CHIP_R * s
        # unlit black disc first, so landscape strokes don't cross the chip
        od.ellipse((cx - r, cy - r, cx + r, cy + r), fill=rgba(BLACK))
        od.ellipse((cx - r, cy - r, cx + r, cy + r), outline=rgba(ch["col"]), width=int(RING * s))
        vb = ink_bbox(ch["val"], f_val)
        lb = ink_bbox(ch["lab"], f_lab)
        vh, lh = (vb[3] - vb[1]), (lb[3] - lb[1])
        inner = CHIP_R - RING - PAD
        top, bot = ch["c"][1] - inner, ch["c"][1] + inner
        lab_bot = bot
        lab_top = lab_bot - lh / s
        val_bot = lab_top - GAP
        val_top = val_bot - vh / s
        gly_bot = val_top - GAP
        room = gly_bot - top
        gsize = 16.0
        gb = _glyph_ink(ch["g"], gsize, s, gw)
        gh, gww = (gb[3] - gb[1]), (gb[2] - gb[0])
        fit = min(room / max(gh, 0.1), (2 * inner - 2) / max(gww, 0.1))
        gsize *= fit
        gb = _glyph_ink(ch["g"], gsize, s, gw)
        gh = gb[3] - gb[1]
        if gh > room:
            gsize *= (room / gh) * 0.98
            gb = _glyph_ink(ch["g"], gsize, s, gw)
            gh = gb[3] - gb[1]
        gly_top = top + max(0, (room - gh) / 2)
        gcx, gcy = ch["c"][0], gly_top - gb[1]
        ch["g"](od, gcx * s, gcy * s, gsize * s, rgba(ch["col"]), max(1, int(gw * s)))
        val_cy = (val_top + val_bot) / 2
        lab_cy = (lab_top + lab_bot) / 2
        od.text((cx - (vb[0] + vb[2]) / 2, val_cy * s - (vb[1] + vb[3]) / 2),
                ch["val"], font=f_val, fill=rgba(CREAM), anchor="la")
        od.text((cx - (lb[0] + lb[2]) / 2, lab_cy * s - (lb[1] + lb[3]) / 2),
                ch["lab"], font=f_lab, fill=rgba(CHIP_LAB), anchor="la")
        vw, vh_f = (vb[2] - vb[0]) / s, (vb[3] - vb[1]) / s
        lw, lh_f = (lb[2] - lb[0]) / s, (lb[3] - lb[1]) / s
        layout[ch["lab"]] = {
            "gap_glyph_to_value": round(val_cy - vh_f / 2 - (gcy + gb[3]), 2),
            "gap_value_to_label": round((lab_cy - lh_f / 2) - (val_cy + vh_f / 2), 2),
        }
    draw_chips.layout = layout
    return Image.alpha_composite(im, ov)


def thin_arrow(d, origin, length, angle_deg, width, color):
    """Open chevron + shaft, strokes only."""
    ang = math.radians(angle_deg)
    ux, uy = math.cos(ang), math.sin(ang)
    px, py = -uy, ux
    tip = (origin[0] + ux * length, origin[1] + uy * length)
    head_len = length * 0.52
    head_w = width * 2.15
    base = (tip[0] - ux * head_len, tip[1] - uy * head_len)
    left = (base[0] + px * head_w, base[1] + py * head_w)
    right = (base[0] - px * head_w, base[1] - py * head_w)
    d.line([origin, base], fill=color, width=max(1, int(width)))
    d.line([left, tip, right], fill=color, width=max(1, int(width)), joint="curve")


# --------------------------------------------------------------------------
# face
# --------------------------------------------------------------------------
def render_face_aod(px):
    N = px
    s = N / FACE
    cx = R = N / 2
    im = Image.new("RGBA", (N, N), rgba(BLACK, 255))
    d = ImageDraw.Draw(im)

    sw = max(2, int(1.35 * s))
    # landscape, clipped inside the ring
    land = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    draw_landscape(ImageDraw.Draw(land), sw)
    r_in = R * 0.968
    m = Image.new("L", (N, N), 0)
    ImageDraw.Draw(m).ellipse((cx - r_in, cx - r_in, cx + r_in, cx + r_in), fill=255)
    land.putalpha(ImageChops.multiply(land.split()[-1], m))
    im = Image.alpha_composite(im, land)

    im = draw_chart(im)
    im = draw_ring(im, cx, cx, R * 0.968, max(2, int(1.6 * s)))
    im = draw_chips(im)

    # typography — same sizes and y positions as v5, outline (black fill + cream/aqua stroke)
    f_time = inter(TIME_PX * s, 760)
    f_num = inter(NUM_PX * s, 850)
    f_unit = inter(21 * s, 760)
    f_label = inter(14 * s, 800)
    stroke_t = max(2, int(2.1 * s))
    stroke_n = max(2, int(2.3 * s))

    t_bb, _ = put_text_centered(im, cx, Y_TIME * s, TIME_TEXT, f_time, rgba(BLACK),
                                stroke=stroke_t, stroke_fill=rgba(CREAM))
    num = str(GLUCOSE)
    # AOD typography: black fill, tie-dye stroke (gradient on the outline)
    n_bb, _ = put_text_centered(im, cx, Y_NUM * s, num, f_num, rgba(BLACK),
                                stroke=stroke_n, stroke_fill=rgba((255, 255, 255)))
    # Recolour the white stroke with the tie-dye gradient; leave black fill unlit.
    arr = np.array(im)
    # rebuild from a stroke-only pass
    stroke_im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    put_text_centered(stroke_im, cx, Y_NUM * s, num, f_num, (0, 0, 0, 0),
                      stroke=stroke_n, stroke_fill=(255, 255, 255, 255))
    fill_im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    put_text_centered(fill_im, cx, Y_NUM * s, num, f_num, (255, 255, 255, 255))
    # ink box from the fill (the number itself), as TieDyeMath does
    ink = G.ink_bbox_of(fill_im)
    # pixels that are stroke but not fill
    st_a = np.array(stroke_im.split()[-1])
    fi_a = np.array(fill_im.split()[-1])
    ring = (st_a > 16) & (fi_a <= 16)
    dyed = G.paint_tiedye(stroke_im, ink, mask=Image.fromarray((ring * 255).astype("uint8")))
    # start from current im (has white stroke + black fill + everything else)
    # punch the white stroke back to the gradient:
    base = np.array(im)
    src = np.array(dyed)
    m = ring
    base[m, :3] = src[m, :3]
    base[m, 3] = np.maximum(base[m, 3], src[m, 3])
    # keep fill black
    fm = fi_a > 16
    base[fm, :3] = 0
    im = Image.fromarray(base)

    ang = 0.0  # Flat
    a_len, a_w, gap = 40 * s, 2.4 * s, 12 * s
    a_origin = (n_bb[2] + gap, (n_bb[1] + n_bb[3]) / 2 + 4 * s)
    arrw = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    thin_arrow(ImageDraw.Draw(arrw), a_origin, a_len, ang, a_w, (255, 255, 255, 255))
    im = Image.alpha_composite(im, G.paint_tiedye(arrw, ink))
    u_bb, _ = put_text_centered(im, cx, Y_UNIT * s, UNIT, f_unit, rgba(BLACK),
                                stroke=max(1, int(1.4 * s)), stroke_fill=rgba(CREAM))
    unit_ink = [v / s for v in u_bb]
    im, age_lay = v7.draw_age_tag(im, "2 min", unit_ink, Y_UNIT, s, style="aod", col=CREAM)

    # EXAMPLE DATA — small, dim, no pill
    label = "EXAMPLE DATA"
    track = 1.4 * s
    adv = [f_label.getlength(c) for c in label]
    total = sum(adv) + track * (len(label) - 1)
    eb = ink_bbox("E", f_label)
    d = ImageDraw.Draw(im)
    x = cx - total / 2
    ys = Y_LABEL * s - (eb[1] + eb[3]) / 2
    lb0 = lb1 = None
    for c, w in zip(label, adv):
        d.text((x, ys), c, font=f_label, fill=rgba(dim(P["sky"], 0.52)), anchor="la")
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
        "chip_layout": getattr(draw_chips, "layout", {}),
    }
    return out, info


def lit_percent(face):
    """Share of pixels inside the circle that are visibly on (max RGB >= 16)."""
    arr = np.array(face.convert("RGBA"))
    N = arr.shape[0]
    yy, xx = np.ogrid[:N, :N]
    cx = (N - 1) / 2
    inside = (xx - cx) ** 2 + (yy - cx) ** 2 <= (cx - 0.5) ** 2
    lit = inside & (arr[..., 3] > 16) & (arr[..., :3].max(axis=2) >= 16)
    return 100.0 * lit.sum() / inside.sum(), int(inside.sum()), int(lit.sum())


def side_by_side(v5_pres, aod_pres):
    """1080 presentations of v8 and AOD-v5, labelled, on the same cream paper."""
    paper = (0xFC, 0xF6, 0xDE)
    night = (0x1C, 0x19, 0x51)
    gap, margin, label_h = 48, 40, 64
    w = margin + v5_pres.width + gap + aod_pres.width + margin
    h = margin + v5_pres.height + label_h + margin
    im = Image.new("RGB", (w, h), paper)
    im.paste(v5_pres, (margin, margin))
    im.paste(aod_pres, (margin + v5_pres.width + gap, margin))
    d = ImageDraw.Draw(im)
    font = inter(28, 650)
    for text, xmid in (("Active", margin + v5_pres.width / 2),
                       ("Always on", margin + v5_pres.width + gap + aod_pres.width / 2)):
        bb = ink_bbox(text, font)
        d.text((xmid - (bb[0] + bb[2]) / 2, margin + v5_pres.height + 18 - (bb[1] + bb[3]) / 2),
               text, font=font, fill=night, anchor="la")
    return im


def main():
    face_hi, info = render_face_aod(FACE * SS)
    face = face_hi.resize((FACE, FACE), Image.LANCZOS)
    face.save(OUT_FACE)
    pct, total, lit = lit_percent(face)
    info["lit_percent"] = round(pct, 2)
    info["lit_pixels"] = lit
    info["circle_pixels"] = total
    pres = v1.render_presentation(face_hi).resize((PRES, PRES), Image.LANCZOS).convert("RGB")
    pres.save(OUT_PRES)
    v5_pres = Image.open(OUT_DIR / "longboard-pixel-watch-5-v8.png").convert("RGB")
    side_by_side(v5_pres, pres).save(OUT_VS)
    OUT_MEASURE.write_text(json.dumps(info, indent=2))
    print(json.dumps(info, indent=2))
    print(f"lit {pct:.2f}%  ({lit} / {total})")
    print("wrote", OUT_FACE, OUT_PRES, OUT_VS)


if __name__ == "__main__":
    main()
