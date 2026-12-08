#!/usr/bin/env python3
"""Longboard watch face v2 for Google Pixel Watch 5.

v2 centres the time and the glucose number, keeps a smaller number, and
keeps the logo-style palette ring on the landscape plate.

v2 = v1 hardware + palette ring (imported unchanged from render_watchface.py)
     + faceted landscape (cut-paper sunset bands, sun, layered
       low-poly mountains, a striped winding river, one light source from the
       upper left, so every lit facet is on the left)
     + darkened scrim behind the numbers and behind the curve
     + ink-centred time / number / unit (measured, not guessed)
Renders at 4x, LANCZOS down. v1 files are untouched.
"""
from __future__ import annotations

import json
import math
import random
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

sys.path.insert(0, str(Path(__file__).parent))
import render_watchface as v1  # noqa: E402
from render_watchface import (  # noqa: E402
    AMOLED, CURVE, FACE, GLUCOSE, P, PRES, SS, TIME_TEXT, UNIT, Y_MAX, Y_MIN,
    catmull_rom, draw_arrow, draw_gradient_ring, glucose_color, inter, rgba,
    lerp_rgb,
)

OUT_DIR = Path(__file__).resolve().parent
OUT_PRES = OUT_DIR / "longboard-pixel-watch-5-v2.png"
OUT_FACE = OUT_DIR / "longboard-watchface-450-v2.png"
OUT_MEASURE = OUT_DIR / "v2-centering-report.json"

BAND_LO, BAND_HI = 70, 180
S = SS  # face px -> working px
HORIZON = 306  # face-px y where the distant ridge meets the sun


# --------------------------------------------------------------------------
# tiny helpers (all coordinates in FACE px, scaled by S when drawn)
# --------------------------------------------------------------------------
def sc(pts):
    return [(x * S, y * S) for x, y in pts]


def poly(d, pts, col, a=255):
    d.polygon(sc(pts), fill=rgba(col, a))


def wavy_band(d, y0, y1, col, seed, amp=2.2, w=FACE, bottom_fill=None):
    """Cut-paper band: wavy top edge at y0, extends down to y1."""
    r = random.Random(seed)
    ph = [r.uniform(0, 6.28) for _ in range(3)]
    top = []
    for i in range(0, w + 6, 6):
        y = y0 + amp * (math.sin(i / 47 + ph[0]) * 0.6 + math.sin(i / 19 + ph[1]) * 0.4)
        top.append((i, y))
    pts = top + [(w + 6, y1), (0, y1)]
    poly(d, pts, col)


def peak(d, ax, base, h, hw, lit, dark, mid=None, snow=None, lean=None):
    lean = ((ax * 7 + h * 3) % 11 - 5) / 14.0 if lean is None else lean
    """Faceted peak. Light is from the upper left: the left facet is lit,
    the right facet is dark, a narrow centre facet is the in-between tone."""
    h = h * 1.15
    ay = base - h
    ax2 = ax + lean * hw
    bl, br = ax - hw, ax + hw
    div = ax2 + hw * 0.18  # ridge line foot, slightly right of apex
    mid = mid or lerp_rgb(lit, dark, 0.5)
    poly(d, [(bl, base), (ax2, ay), (div, base)], lit)
    poly(d, [(ax2, ay), (br, base), (div, base)], dark)
    # centre facet: a slim wedge between the two main facets
    poly(d, [(ax2, ay), (div - hw * 0.30, base), (div + hw * 0.05, base)], mid)
    if snow:
        t = 0.30
        sl = (ax2 - (ax2 - bl) * t, ay + h * t)
        sr = (ax2 + (br - ax2) * t, ay + h * t)
        sm = (ax2 + hw * 0.10, ay + h * t * 1.25)
        poly(d, [(ax2, ay), sl, sm], snow)
        poly(d, [(ax2, ay), sm, sr], lerp_rgb(snow, dark, 0.35))


def stars(d, seed, keep_clear):
    r = random.Random(seed)
    for _ in range(120):
        x, y = r.uniform(18, FACE - 18), r.uniform(10, 168)
        if any(abs(x - bx) < bw and abs(y - by) < bh for bx, by, bw, bh in keep_clear):
            continue
        # keep inside the ring
        if math.hypot(x - FACE / 2, y - FACE / 2) > FACE / 2 * 0.90:
            continue
        rad = r.choice([0.9, 1.1, 1.4])
        col = r.choice([P["sky"], P["sky"], P["gold"], P["blush"], P["aqua"]])
        d.ellipse(((x - rad) * S, (y - rad) * S, (x + rad) * S, (y + rad) * S), fill=rgba(col))


def river(d):
    """Winding striped river from the horizon down toward the viewer."""
    # centreline control points (face px): starts narrow at the horizon,
    # swings right, then left, widening toward the bottom.
    cl = [(236, HORIZON + 4), (252, HORIZON + 24), (212, HORIZON + 46),
          (150, HORIZON + 66), (118, HORIZON + 100)]
    pts = catmull_rom(cl, n_per=40)
    n = len(pts)
    # widths grow with depth (perspective); lights/darks nested like the site
    def width(i):
        t = i / (n - 1)
        return 4 + 70 * t ** 1.35
    stripes = [  # (colour, fraction of half-width, centre shift)
        (P["gold"], 1.00, 0.0),
        (P["night"], 0.94, 0.0),
        (P["deep"], 0.88, 0.0),
        (P["teal"], 0.80, 0.0),
        (P["aqua"], 0.64, -0.04),
        (P["mint"], 0.50, -0.07),
        (P["sky"], 0.38, -0.10),
        (P["blush"], 0.28, -0.04),
        (P["magenta"], 0.17, 0.02),
        (P["teal"], 0.07, 0.06),
    ]
    for col, frac, shift in stripes:
        L, R = [], []
        for i, (x, y) in enumerate(pts):
            # tangent -> normal
            j0, j1 = max(0, i - 1), min(n - 1, i + 1)
            tx, ty = pts[j1][0] - pts[j0][0], pts[j1][1] - pts[j0][1]
            m = math.hypot(tx, ty) or 1.0
            nx, ny = -ty / m, tx / m
            hw = width(i) * frac
            cxs = x + nx * width(i) * shift
            cys = y + ny * width(i) * shift
            # perspective: flatten horizontally-oriented normals a touch
            L.append((cxs + nx * hw, cys + ny * hw * 0.55))
            R.append((cxs - nx * hw, cys - ny * hw * 0.55))
        poly(d, L + R[::-1], col)


def landscape(size):
    """Full landscape layer (RGBA, size x size at working res)."""
    N = size
    im = Image.new("RGBA", (N, N), rgba(P["night"]))
    d = ImageDraw.Draw(im)

    # ---- sky: night, then cut-paper sunset bands (top -> horizon) ----
    stars(d, 7, keep_clear=[(225, 58, 100, 32), (225, 120, 112, 38), (225, 168, 48, 18)])
    bands = [  # (top y, colour)
        (172, P["violet"]), (183, P["plum"]), (195, P["crimson"]),
        (210, P["ruby"]), (225, P["verm"]), (240, P["rose"]),
        (255, P["coral"]), (270, P["gold"]), (286, P["sky"]),
    ]
    for i, (y, col) in enumerate(bands):
        wavy_band(d, y, FACE, col, seed=100 + i)

    # ---- sun on the horizon, left of centre (the one light source) ----
    sx, sy, sr = 150, HORIZON + 4, 30
    glow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse(((sx - 80) * S, (sy - 80) * S, (sx + 80) * S, (sy + 80) * S),
                                 fill=rgba(P["gold"], 90))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=22 * S))
    im = Image.alpha_composite(im, glow)
    d = ImageDraw.Draw(im)
    d.ellipse(((sx - sr - 5) * S, (sy - sr - 5) * S, (sx + sr + 5) * S, (sy + sr + 5) * S),
              fill=rgba(P["gold"]))
    d.ellipse(((sx - sr) * S, (sy - sr) * S, (sx + sr) * S, (sy + sr) * S), fill=rgba(P["sky"]))
    # horizon haze strip under the sun
    poly(d, [(0, HORIZON + 10), (FACE, HORIZON + 10), (FACE, HORIZON + 24), (0, HORIZON + 24)], P["mauve"])

    # ---- back range: pale pink / mauve (like the site's far peaks) ----
    b = HORIZON + 18
    poly(d, [(0, b), (FACE, b), (FACE, FACE), (0, FACE)], P["mauve"])
    for ax, h, hw in [(14, 54, 46), (82, 40, 40), (140, 22, 34), (312, 24, 36),
                      (372, 44, 44), (440, 56, 46)]:
        peak(d, ax, b, h, hw, P["blush"], P["mauve"], mid=P["magenta"])

    # ---- mid range: magenta / rose / violet / plum with a coral-lit peak ----
    m = HORIZON + 40
    poly(d, [(0, m), (FACE, m), (FACE, FACE), (0, FACE)], P["plum"])
    for ax, h, hw, lit, dark in [
        (4, 62, 48, P["magenta"], P["violet"]),
        (66, 46, 42, P["coral"], P["crimson"]),
        (128, 28, 36, P["rose"], P["plum"]),
        (338, 34, 40, P["magenta"], P["violet"]),
        (398, 58, 46, P["rose"], P["plum"]),
        (452, 40, 40, P["blush"], P["violet"]),
    ]:
        peak(d, ax, m, h, hw, lit, dark)

    # ---- river, between the mid and front ranges ----
    river(d)

    # ---- front range: left plum/crimson hills, right teal / deep / mint ----
    f = HORIZON + 74
    for ax, h, hw, lit, dark, snow in [
        (28, 50, 56, P["crimson"], P["plum"], None),
        (96, 28, 44, P["ruby"], P["crimson"], None),
        (322, 40, 46, P["teal"], P["deep"], P["mint"]),
        (388, 54, 50, P["teal"], P["deep"], P["mint"]),
        (446, 34, 40, P["aqua"], P["deep"], None),
        (284, 22, 46, P["violet"], P["plum"], None),
    ]:
        # solid foot so no gaps show under the facets
        poly(d, [(ax - hw, f), (ax + hw, f), (ax + hw, FACE), (ax - hw, FACE)],
             dark if lit in (P["teal"], P["aqua"]) else P["plum"])
        peak(d, ax, f, h, hw, lit, dark, snow=snow)

    # ---- foreground ridge (dark, faceted top) carries the label ----
    fg_y = 392
    zig = [(0, fg_y + 8), (40, fg_y - 4), (95, fg_y + 6), (150, fg_y - 3), (205, fg_y + 7),
           (260, fg_y - 2), (320, fg_y + 6), (380, fg_y - 5), (450, fg_y + 4),
           (FACE, fg_y + 4), (FACE, FACE), (0, FACE)]
    poly(d, zig, P["night"])
    # lit left facets along the ridge (same light direction)
    for x0, x1 in [(40, 95), (150, 205), (260, 320), (380, 450)]:
        yt = [p for p in zig if p[0] == x0][0][1]
        poly(d, [(x0, yt), (x1, yt + 10 if x1 != 450 else yt + 9), (x0, yt + 12)], P["dusk"])
    for ax, h, hw in [(66, 14, 40), (178, 12, 44), (292, 14, 44), (410, 13, 46)]:
        peak(d, ax, fg_y + 16, h, hw, P["dusk"], P["night"], mid=P["dusk"], lean=0.0)
    d.line(sc(zig[:-3]), fill=rgba(P["gold"]), width=int(1.6 * S), joint="curve")
    return im


def scrims(size):
    """Dark scrims: behind the numbers, and behind the curve panel."""
    N = size
    a = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(a)
    cx = FACE / 2
    d.ellipse(((cx - 150) * S, (120 - 92) * S, (cx + 150) * S, (120 + 92) * S),
              fill=rgba(P["night"], 150))
    return a.filter(ImageFilter.GaussianBlur(radius=15 * S))


# --------------------------------------------------------------------------
# chart (keeps v1's 14px inset from the panel edges)
# --------------------------------------------------------------------------
CHART = (60, 188, 390, 284)  # face px
INSET = 14


def curve_xy(hours_ago, mgdl, box=CHART):
    x0, y0, x1, y1 = box
    w, h = x1 - x0, y1 - y0
    # 14px inset left/right, plus a vertical inset so the line never kisses
    # the panel edge
    vi = 12
    x = x0 + INSET + (1.0 - hours_ago / 3.0) * (w - 2 * INSET)
    t = (mgdl - Y_MIN) / (Y_MAX - Y_MIN)
    y = (y1 - vi) - t * (h - 2 * vi)
    return x, y


def trend_angle():
    dense = catmull_rom([curve_xy(t, v) for t, v in CURVE], n_per=40)
    i0 = max(0, int(len(dense) * 0.88))
    dx = dense[-1][0] - dense[i0][0]
    dy = dense[-1][1] - dense[i0][1]
    return math.degrees(math.atan2(dy, dx))


def draw_chart(im, box=CHART):
    x0, y0, x1, y1 = box
    N = im.size[0]
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    # panel scrim: dark enough for contrast, light enough to show the sunset
    panel = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(panel).rounded_rectangle(
        (x0 * S, y0 * S, x1 * S, y1 * S), radius=16 * S, fill=rgba(P["night"], 218))
    panel = panel.filter(ImageFilter.GaussianBlur(radius=0.5 * S))
    ov = Image.alpha_composite(ov, panel)

    # target band 70-180: teal wash + mint rails
    yh = curve_xy(0, BAND_HI)[1]
    yl = curve_xy(0, BAND_LO)[1]
    bx0, bx1 = (x0 + 4) * S, (x1 - 4) * S
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(wash).rectangle((bx0, yh * S, bx1, yl * S), fill=rgba(P["teal"], 95))
    wash = wash.filter(ImageFilter.GaussianBlur(radius=1.0 * S))
    ov = Image.alpha_composite(ov, wash)
    rails = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rails)
    rw = 1.8 * S
    rd.rectangle((bx0, yh * S, bx1, yh * S + rw), fill=rgba(P["mint"], 210))
    rd.rectangle((bx0, yl * S - rw, bx1, yl * S), fill=rgba(P["mint"], 210))
    ov = Image.alpha_composite(ov, rails.filter(ImageFilter.GaussianBlur(radius=0.4 * S)))

    dense_t = catmull_rom(list(CURVE), n_per=40)
    xy = [(curve_xy(t, v)[0] * S, curve_xy(t, v)[1] * S) for t, v in dense_t]

    glow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    for i in range(len(xy) - 1):
        gd.line([xy[i], xy[i + 1]], fill=rgba(glucose_color(dense_t[i][1]), 120), width=int(13 * S))
    ov = Image.alpha_composite(ov, glow.filter(ImageFilter.GaussianBlur(radius=2.6 * S)))

    # night casing keeps the line crisp on any background, then the river line
    case = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    cd = ImageDraw.Draw(case)
    line = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ld = ImageDraw.Draw(line)
    lw, cw = int(8.4 * S), int(12.4 * S)
    for i in range(len(xy) - 1):
        cd.line([xy[i], xy[i + 1]], fill=rgba(P["night"], 255), width=cw)
        cd.ellipse((xy[i][0] - cw / 2, xy[i][1] - cw / 2, xy[i][0] + cw / 2, xy[i][1] + cw / 2),
                   fill=rgba(P["night"], 255))
    for i in range(len(xy) - 1):
        col = glucose_color(dense_t[i][1])
        ld.line([xy[i], xy[i + 1]], fill=rgba(col), width=lw)
        ld.ellipse((xy[i][0] - lw / 2, xy[i][1] - lw / 2, xy[i][0] + lw / 2, xy[i][1] + lw / 2),
                   fill=rgba(col))
    ov = Image.alpha_composite(ov, case)
    ov = Image.alpha_composite(ov, line)

    # now dot
    nx, ny = xy[-1]
    nc = glucose_color(dense_t[-1][1])
    ng = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(ng).ellipse((nx - 12 * S, ny - 12 * S, nx + 12 * S, ny + 12 * S), fill=rgba(nc, 170))
    ov = Image.alpha_composite(ov, ng.filter(ImageFilter.GaussianBlur(radius=2.4 * S)))
    dd = ImageDraw.Draw(ov)
    r1, r2 = 8 * S, 4.6 * S
    dd.ellipse((nx - r1, ny - r1, nx + r1, ny + r1), fill=rgba(P["night"]))
    dd.ellipse((nx - r1 + 1.6 * S, ny - r1 + 1.6 * S, nx + r1 - 1.6 * S, ny + r1 - 1.6 * S), fill=rgba(P["sky"]))
    dd.ellipse((nx - r2, ny - r2, nx + r2, ny + r2), fill=rgba(nc))
    return Image.alpha_composite(im, ov)


# --------------------------------------------------------------------------
# text, ink-centred
# --------------------------------------------------------------------------
def ink_bbox(text, font, stroke=0):
    """Ink bbox of text relative to its 'la' origin."""
    pad = 40 * S
    t = Image.new("L", (int(font.size * len(text) * 1.2) + 2 * pad, int(font.size * 2) + 2 * pad), 0)
    ImageDraw.Draw(t).text((pad, pad), text, font=font, fill=255, anchor="la", stroke_width=stroke)
    b = t.getbbox()
    return (b[0] - pad, b[1] - pad, b[2] - pad, b[3] - pad)


def put_text_centered(im, cx_s, cy_s, text, font, fill, stroke=0, stroke_fill=None):
    """Draw text so its INK box is centred on (cx_s, cy_s). Returns ink bbox (working px)."""
    b = ink_bbox(text, font)  # no stroke: measure the glyph itself
    ox = cx_s - (b[0] + b[2]) / 2
    oy = cy_s - (b[1] + b[3]) / 2
    d = ImageDraw.Draw(im)
    d.text((ox, oy), text, font=font, fill=fill, anchor="la",
           stroke_width=stroke, stroke_fill=stroke_fill)
    return (ox + b[0], oy + b[1], ox + b[2], oy + b[3]), (ox, oy)


# --------------------------------------------------------------------------
# face
# --------------------------------------------------------------------------
V1_NUM_PX = 110  # v1 hero font size
NUM_PX = 78      # ~71% of v1
TIME_PX = 62     # about equal, slightly lighter in weight
Y_TIME, Y_NUM, Y_UNIT, Y_LABEL = 55, 119, 167, 413


def render_face_v2(px):
    N = px
    s = N / FACE
    assert abs(s - S) < 1e-9
    cx = N / 2
    R = N / 2

    # base: AMOLED + the same faint night wash v1 had, so the ring reads identically
    im = Image.new("RGBA", (N, N), rgba(AMOLED))
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wash)
    for rad, col, a in [(0.98, P["night"], 90), (0.86, P["dusk"], 50), (0.62, P["night"], 0)]:
        rr = R * rad
        wd.ellipse((cx - rr, cx - rr, cx + rr, cx + rr), fill=rgba(col, a))
    im = Image.alpha_composite(im, wash.filter(ImageFilter.GaussianBlur(radius=SS * 8)))

    # landscape clipped to the area inside the ring
    r_in = R * 0.952
    land = landscape(N)
    land = Image.alpha_composite(land, scrims(N))
    m = Image.new("L", (N, N), 0)
    ImageDraw.Draw(m).ellipse((cx - r_in, cx - r_in, cx + r_in, cx + r_in), fill=255)
    im.paste(land, (0, 0), m)

    # curve panel
    im = draw_chart(im)

    # the palette ring: same call and values as v1
    im = draw_gradient_ring(im, cx, cx, R * 0.985, R * 0.952, alpha=150)

    # ---- typography ----
    f_time = inter(TIME_PX * s, 760)
    f_num = inter(NUM_PX * s, 850)
    f_unit = inter(21 * s, 760)
    f_label = inter(16 * s, 800)

    # time (night outline so it holds on any band)
    t_bb, t_org = put_text_centered(im, cx, Y_TIME * s, TIME_TEXT, f_time, rgba(P["sky"]),
                                    stroke=int(1.2 * s), stroke_fill=rgba(P["night"]))
    # number: ink centred on the axis, with a soft glow
    num = str(GLUCOSE)
    nb = ink_bbox(num, f_num)
    gl = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ox = cx - (nb[0] + nb[2]) / 2
    oy = Y_NUM * s - (nb[1] + nb[3]) / 2
    ImageDraw.Draw(gl).text((ox, oy), num, font=f_num, fill=rgba(P["aqua"], 120), anchor="la")
    im = Image.alpha_composite(im, gl.filter(ImageFilter.GaussianBlur(radius=4 * s)))
    n_bb, n_org = put_text_centered(im, cx, Y_NUM * s, num, f_num, rgba(P["aqua"]),
                                    stroke=int(1.2 * s), stroke_fill=rgba(P["night"]))

    # arrow sits to the right of the number so the NUMBER stays on the axis
    ang = trend_angle()
    a_len, a_w, gap = 40 * s, 6.8 * s, 12 * s
    a_origin = (n_bb[2] + gap, (n_bb[1] + n_bb[3]) / 2 + 4 * s)
    # night under-stroke for the arrow, then the arrow
    under = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    draw_arrow(ImageDraw.Draw(under), a_origin, a_len, ang, a_w * 1.55, rgba(P["night"]))
    im = Image.alpha_composite(im, under)
    draw_arrow(ImageDraw.Draw(im), a_origin, a_len, ang, a_w, rgba(P["aqua"]))

    # unit, centred under the number
    u_bb, u_org = put_text_centered(im, cx, Y_UNIT * s, UNIT, f_unit, rgba(P["sky"]),
                                    stroke=int(1.0 * s), stroke_fill=rgba(P["night"]))

    # EXAMPLE DATA: letter-spaced, centred, on the dark foreground ridge
    label = "EXAMPLE DATA"
    track = 1.6 * s
    adv = [f_label.getlength(c) for c in label]
    total = sum(adv) + track * (len(label) - 1)
    # centre the INK of the whole label on the axis
    eb = ink_bbox("E", f_label)
    d = ImageDraw.Draw(im)
    x = cx - total / 2
    ys = Y_LABEL * s - (eb[1] + eb[3]) / 2
    lb0, lb1 = None, None
    for c, w in zip(label, adv):
        d.text((x, ys), c, font=f_label, fill=rgba(P["sky"]), anchor="la")
        if c != " ":
            bb = ink_bbox(c, f_label)
            lb0 = x + bb[0] if lb0 is None else lb0
            lb1 = x + bb[2]
        x += w + track
    l_center = (lb0 + lb1) / 2 / s

    # circular alpha
    mask = Image.new("L", (N, N), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, N - 1, N - 1), fill=255)
    out = im.copy()
    out.putalpha(ImageChops.multiply(out.split()[-1], mask))

    info = {
        "face_cx_px": FACE / 2,
        "time_ink_center_x": round((t_bb[0] + t_bb[2]) / 2 / s, 2),
        "number_ink_center_x": round((n_bb[0] + n_bb[2]) / 2 / s, 2),
        "unit_ink_center_x": round((u_bb[0] + u_bb[2]) / 2 / s, 2),
        "label_ink_center_x": round(l_center, 2),
        "arrow_angle_deg_screen": round(ang, 1),
        "arrow_origin": [round(a_origin[0] / s, 1), round(a_origin[1] / s, 1)],
        "number_font_px": NUM_PX, "v1_number_font_px": V1_NUM_PX,
        "number_ratio": round(NUM_PX / V1_NUM_PX, 3), "time_font_px": TIME_PX,
        "time_ink_box": [round(v / s, 1) for v in t_bb],
        "number_ink_box": [round(v / s, 1) for v in n_bb],
        "unit_ink_box": [round(v / s, 1) for v in u_bb],
    }
    return out, info


def main():
    face_hi, info = render_face_v2(FACE * SS)
    face = face_hi.resize((FACE, FACE), Image.LANCZOS)
    face.save(OUT_FACE)
    pres = v1.render_presentation(face_hi).resize((PRES, PRES), Image.LANCZOS).convert("RGB")
    pres.save(OUT_PRES)
    OUT_MEASURE.write_text(json.dumps(info, indent=2))
    print(json.dumps(info, indent=2))
    print("wrote", OUT_FACE, OUT_PRES)


if __name__ == "__main__":
    main()
