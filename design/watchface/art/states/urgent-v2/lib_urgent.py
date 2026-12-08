#!/usr/bin/env python3
"""Longboard watch face: state renderer.

Built on render_watchface_v8.py (active) and render_watchface_aod_v5.py (AOD).
`render_active(State())` and `render_aod(State())` with default State
reproduce v8 and aod-v5 pixel for pixel (checked in render_states.py).
Every other state changes only what that state needs.

All geometry is in 450-px face space; drawing is at 4x and downsampled.
"""
from __future__ import annotations

import math
import sys
from dataclasses import dataclass, field, replace
from pathlib import Path
from typing import Optional

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent.parent))
sys.path.insert(0, str(HERE))

import render_watchface as v1                       # noqa: E402
import render_watchface_v8 as V                      # noqa: E402
import render_watchface_aod_v5 as A                  # noqa: E402
from render_watchface import (                       # noqa: E402
    AMOLED, FACE, P, SS, TIME_TEXT, UNIT, catmull_rom,
    draw_arrow, draw_gradient_ring, inter, lerp_rgb, rgba,
)
from render_watchface_v2 import ink_bbox, put_text_centered   # noqa: E402
import glucose_style as G                                    # noqa: E402
import urgent_v2 as U                                        # noqa: E402

S = SS
CHART, INSET, INSET_L = V.CHART, V.INSET, V.INSET_L
BAND_LO, BAND_HI = V.BAND_LO, V.BAND_HI
YLO, YHI = V.YLO, V.YHI                              # fixed 60-195 window, never rescaled
SUN = V.SUN
curve_xy = V.curve_xy
CURVE = V.CURVE
GLUCOSE = V.GLUCOSE

# ------------------------------------------------------------------ contrast
def _lin(c):
    c /= 255.0
    return c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4


def lum(rgb):
    return 0.2126 * _lin(rgb[0]) + 0.7152 * _lin(rgb[1]) + 0.0722 * _lin(rgb[2])


def contrast(a, b):
    la, lb = lum(a), lum(b)
    if la < lb:
        la, lb = lb, la
    return (la + 0.05) / (lb + 0.05)


# ------------------------------------------------------------------- colours
NIGHT = P["night"]
# Number colours follow the phone hero in OverviewScreen. Curve colours
# follow plotStrokeColor. Chevron colours follow the curve.
STALE_CURVE = lerp_rgb(P["mauve"], P["sky"], 0.55)  # dim curve only
STALE = G.STALE                                  # Pale Sky, per the app hero
HIGH_COL = G.HIGH                                # Pale Sky, number / underline
CHEV_HIGH = G.AMBER_GOLD                         # plotStrokeColor high, chevrons
LOW_COL = G.LOW                                  # #FF6B6B exact, active and AOD
NUM_IN_RANGE = G.IN_RANGE                        # #3EE8C8
NUM_HIGH = G.HIGH                                # Pale Sky #F8EAB0
NUM_LOW = G.LOW
PILL_RUBY = G.PILL_RUBY
PILL_DIGITS = G.PILL_DIGITS
PILL_BG = G.PILL_BG
ROSE_PURE = P["rose"]
dim = A.dim
AOD_CREAM = A.CREAM
AOD_AQUA = A.AQUA                                # chips / IOB, not the glucose number
AOD_AQUA_B = dim(P["aqua"], 0.85)
AOD_STALE = G.STALE                              # Pale Sky, same as active
AOD_HIGH = G.HIGH
AOD_LOW = G.LOW                                  # exact #FF6B6B (7.57:1 on black)
AOD_CHIP_LAB = A.CHIP_LAB

DIRECTION_ANGLE = {   # screen degrees, y down
    "DoubleUp": -90, "SingleUp": -90, "FortyFiveUp": -45, "Flat": 0,
    "FortyFiveDown": 45, "SingleDown": 90, "DoubleDown": 90, "NONE": None,
}
DOUBLE = {"DoubleUp", "DoubleDown"}
EXAMPLE_ANGLE = V.trend_angle()   # the v6 mockup arrow (gentle rise from the example curve), -21.7 deg

# ------------------------------------------------------------------- state
X_DEFAULT = [(-2.4, "8am"), (-1.4, "9am"), (-0.4, "10am")]


@dataclass
class State:
    name: str = "normal"
    time_text: str = TIME_TEXT
    number: Optional[str] = str(V.GLUCOSE)    # hero text (None hides); default 98
    num_col: tuple = G.IN_RANGE              # fallback; renderer uses the gate
    num_stroke: float = 1.3                   # night stroke, face px
    num_glow: bool = True
    underline: Optional[tuple] = None         # accent bar colour under the number
    arrow: Optional[str] = "Flat"             # Nightscout direction | 'example' | None
    unit: str = UNIT                          # unit text under the number
    status: Optional[str] = None              # pill word replacing the unit
    status_glyph: Optional[str] = None        # 'link-broken'
    curve: Optional[list] = field(default_factory=lambda: list(V.CURVE))
    curve_col: str = "glucose"                # 'glucose' | 'low' | 'stale'
    dot: str = "normal"                       # 'normal' | 'hollow' | 'none'
    chev_col: Optional[tuple] = None          # chevron colour for out-of-window points
    xlabels: list = field(default_factory=lambda: list(X_DEFAULT))
    ax_px: int = 14
    ay_px: int = 13
    iob_val: str = "1.4 U"
    chip_labels: bool = True
    unit_dy: float = 0.0                      # nudge the unit line down when an accent underline sits above it
    chip_val_px: int = 17
    unit_px: int = 21
    ring: Optional[float] = None              # None palette ring; else progress fraction
    extra_ticks: list = field(default_factory=list)   # unlabelled hour ticks (large-font layout)
    age: Optional[str] = "2 min"              # tag on the unit line; None hides it
    num_scale: float = 1.0                    # 1 = NUM_PX; shrink only as a last resort
    stale: bool = False                       # drop the arrow, Pale Sky number
    urgent_low: bool = False                  # opt-in urgent badge; no cutoff is encoded
    urgent_design: str = "gem"                # gem | hotrod (open is retired from further work)
    fit_pad: float = 0.0                      # arrow keeps clear of this much padding around the number
    age_min: Optional[int] = 2                # reading age in minutes (safety gate); <0 = future
    future: bool = False                      # reading time later than now: plate never shows
    sensor_min: Optional[float] = None        # sensor-provided display-range min (not a fixed cutoff)
    sensor_max: Optional[float] = None        # sensor-provided display-range max (not a fixed cutoff)
    sensor_low_limit: Optional[float] = None  # optional; if set, unit row may show "below N". None = no such caption
    # AOD colour overrides
    aod_num_col: Optional[tuple] = None
    aod_chev_col: Optional[tuple] = None
    aod_underline: Optional[tuple] = None


# ================================================================== helpers
def lowcol(v):
    """Kept as a name for callers; the curve now uses plotStrokeColor."""
    return G.plot_stroke_color(v)


def seg_color(st, v, aod=False):
    if st.curve_col == "stale":
        return dim(STALE_CURVE, 0.88) if aod else STALE_CURVE
    col = G.plot_stroke_color(v)
    if aod:
        # Graphic, 3:1 minimum. Slight dim for AOD, not below ~3:1.
        return dim(col, 0.90)
    return col


def clip_runs(dense, lo=YLO - 5, hi=YHI + 5):
    """Runs of dense samples beyond the window by more than 5 mg/dL."""
    runs, cur, side = [], [], None
    for i, (t, v) in enumerate(dense):
        sd = "top" if v > hi else "bot" if v < lo else None
        if sd and sd == side:
            cur.append(i)
        else:
            if cur:
                runs.append((side, cur))
            cur, side = ([i], sd) if sd else ([], None)
    if cur:
        runs.append((side, cur))
    return runs


def chevron_positions(run_xs, spacing=36.0):
    x_a, x_b = min(run_xs), max(run_xs)
    w = x_b - x_a
    if w < spacing * 0.8:
        return [(x_a + x_b) / 2]
    n = int(w // spacing) + 1
    pad = (w - (n - 1) * spacing) / 2
    return [x_a + pad + k * spacing for k in range(n)]


EDGE_TOP = curve_xy(0, YHI)[1]          # window edge, mg/dL 195
EDGE_BOT = curve_xy(0, YLO)[1]          # window edge, mg/dL 60
RAIL_TOP = curve_xy(0, BAND_HI)[1]
RAIL_BOT = curve_xy(0, BAND_LO)[1]
CHEV_HALF, CHEV_H = 7.0, 6.5


def strip_mask(N):
    m = Image.new("L", (N, N), 0)
    ImageDraw.Draw(m).rectangle((0, EDGE_TOP * S, N, EDGE_BOT * S), fill=255)
    return m


def chevron_pts(cx, side):
    """Marker just outside the window edge, apex pointing out (away from the data)."""
    if side == "top":
        return [(cx - CHEV_HALF, EDGE_TOP - 0.5), (cx, EDGE_TOP - 0.5 - CHEV_H), (cx + CHEV_HALF, EDGE_TOP - 0.5)]
    return [(cx - CHEV_HALF, EDGE_BOT + 0.5), (cx, EDGE_BOT + 0.5 + CHEV_H), (cx + CHEV_HALF, EDGE_BOT + 0.5)]


def chevron_box(cx, side, pad=3.2):
    pts = chevron_pts(cx, side)
    ys = [p[1] for p in pts]
    return (cx - CHEV_HALF - pad, min(ys) - pad, cx + CHEV_HALF + pad, max(ys) + pad)


def _boxes_hit(a, b, gap=0.0):
    return not (a[2] + gap <= b[0] or b[2] + gap <= a[0] or a[3] + gap <= b[1] or b[3] + gap <= a[1])


def place_chevrons(runs_xy, obstacles, tick_xs, dot):
    """Chevrons for clipped history. Each candidate is nudged sideways inside its
    run (+/-12 px) to clear x-label pills, ticks, the sun and the pinned now-dot;
    if nothing is clear it is dropped. Returns [(x, side)]."""
    out = []
    sun = SUN
    for side, xs_run in runs_xy:
        for cxp in chevron_positions(xs_run):
            for off in [0, 4, -4, 8, -8, 12, -12]:
                cx_c = cxp + off
                if cx_c < min(xs_run) - 12 or cx_c > max(xs_run) + 12:
                    continue
                bx = chevron_box(cx_c, side)
                if any(_boxes_hit(bx, ob) for ob in obstacles):
                    continue
                if side == "bot" and any(abs(cx_c - tx) < CHEV_HALF + 5 for tx in tick_xs):
                    continue
                # sun disc (bottom chevrons only reach y~254, the sun top is 251)
                sx = min(max(sun[0], bx[0]), bx[2]); sy = min(max(sun[1], bx[1]), bx[3])
                if (sx - sun[0]) ** 2 + (sy - sun[1]) ** 2 < (sun[2] + 3) ** 2:
                    continue
                if dot is not None:
                    dx_, dy_, dr = dot
                    px_ = min(max(dx_, bx[0]), bx[2]); py_ = min(max(dy_, bx[1]), bx[3])
                    if (px_ - dx_) ** 2 + (py_ - dy_) ** 2 < (dr + 1.5) ** 2:
                        continue
                out.append((cx_c, side))
                break
    return out


def xlabel_geometry(st, aod=False):
    """Pure geometry of the x labels: [(label, cx_slid, (l,t,r,b), ink_bb)], tick xs."""
    x0, y0, x1, y1 = CHART
    f_ax = inter(st.ax_px * S, 750)
    tick_top, tick_bot = RAIL_BOT + 1.0, RAIL_BOT + 6.0
    label_cy = tick_bot + (11.0 if st.ax_px <= 14 else 12.5)
    sun_x, sun_y, sun_r = SUN
    pad_x, pad_y = (0.0, 0.0) if aod else (3.5, 2.0)
    clear = (sun_r + 10) if aod else (sun_r + 4)
    res, xs_all = [], []
    for h, lab in st.xlabels:
        x = x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET)
        xs_all.append(x)
        bb = ink_bbox(lab, f_ax)
        bw, bh = (bb[2] - bb[0]) / S, (bb[3] - bb[1]) / S
        cx_l = x
        step = -0.5 if x >= sun_x else 0.5
        for _ in range(240):
            left, top, right, bot = (cx_l - bw / 2 - pad_x, label_cy - bh / 2 - pad_y,
                                     cx_l + bw / 2 + pad_x, label_cy + bh / 2 + pad_y)
            sx = min(max(sun_x, left), right)
            sy = min(max(sun_y, top), bot)
            if (sx - sun_x) ** 2 + (sy - sun_y) ** 2 >= clear ** 2:
                break
            cx_l -= step
        left, top, right, bot = (cx_l - bw / 2 - pad_x, label_cy - bh / 2 - pad_y,
                                 cx_l + bw / 2 + pad_x, label_cy + bh / 2 + pad_y)
        res.append((lab, cx_l, (left, top, right, bot), bb))
    for h in st.extra_ticks:
        xs_all.append(x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET))
    return res, xs_all, label_cy


def chevron_obstacles(st, aod=False):
    geo, xs_all, _ = xlabel_geometry(st, aod)
    obs = [g[2] for g in geo]
    # y-axis label pills
    x0 = CHART[0]
    f_y = inter(st.ay_px * S, 750)
    for mg in V.Y_TICKS:
        yy = curve_xy(0, mg)[1]
        bb = ink_bbox(str(mg), f_y)
        bw, bh = (bb[2] - bb[0]) / S, (bb[3] - bb[1]) / S
        cxl = x0 + 20 - bw / 2
        obs.append((cxl - bw / 2 - 3.0, yy - bh / 2 - 1.8, cxl + bw / 2 + 3.0, yy + bh / 2 + 1.8))
    return obs, xs_all


# ============================================================ ACTIVE: chart
def a_chart(im, st, info):
    N = im.size[0]
    x0, y0, x1, y1 = CHART
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    yh, yl = RAIL_TOP, RAIL_BOT
    bx0, bx1 = (x0 + 6) * S, (x1 - 6) * S
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(wash).rectangle((bx0, yh * S, bx1, yl * S), fill=rgba(G.DEEP_RIVER, 96))
    ov = Image.alpha_composite(ov, wash)
    rails = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rails)
    rw = 1.5 * S
    rd.rectangle((bx0, yh * S, bx1, yh * S + rw), fill=rgba(P["sky"], 150))
    rd.rectangle((bx0, yl * S - rw, bx1, yl * S), fill=rgba(P["sky"], 150))
    ov = Image.alpha_composite(ov, rails.filter(ImageFilter.GaussianBlur(radius=0.4 * S)))

    chevs, dot_xy = [], None
    if st.curve:
        dense = catmull_rom(list(st.curve), n_per=40)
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
            col = seg_color(st, dense[i][1])
            ld.line([xy[i], xy[i + 1]], fill=rgba(col), width=lw)
            ld.ellipse((xy[i][0] - lw / 2, xy[i][1] - lw / 2, xy[i][0] + lw / 2, xy[i][1] + lw / 2),
                       fill=rgba(col))
        case = case.filter(ImageFilter.GaussianBlur(radius=0.5 * S))
        # fixed window: the line is cut at the 195 / 60 edges, never rescaled
        sm = strip_mask(N)
        case.putalpha(ImageChops.multiply(case.split()[-1], sm))
        line.putalpha(ImageChops.multiply(line.split()[-1], sm))
        ov = Image.alpha_composite(ov, case)
        ov = Image.alpha_composite(ov, line)

        nx, ny = xy[-1]
        nv = dense[-1][1]
        ny = min(max(ny, EDGE_TOP * S), EDGE_BOT * S)
        nc = seg_color(st, nv)
        dd = ImageDraw.Draw(ov)
        r0, r1, r2 = 10 * S, 8 * S, 4.6 * S
        if st.dot == "normal":
            dd.ellipse((nx - r0, ny - r0, nx + r0, ny + r0), fill=rgba(P["night"]))
            dd.ellipse((nx - r1 + 1.0 * S, ny - r1 + 1.0 * S, nx + r1 - 1.0 * S, ny + r1 - 1.0 * S),
                       fill=rgba(P["sky"]))
            dd.ellipse((nx - r2, ny - r2, nx + r2, ny + r2), fill=rgba(nc))
            dot_xy = (nx / S, ny / S, 10.0)
        elif st.dot == "hollow":     # a reading that is no longer current: ring, no fill
            dd.ellipse((nx - r0, ny - r0, nx + r0, ny + r0), fill=rgba(P["night"]))
            dd.ellipse((nx - 7.4 * S, ny - 7.4 * S, nx + 7.4 * S, ny + 7.4 * S), fill=rgba(STALE_CURVE))
            dd.ellipse((nx - 4.4 * S, ny - 4.4 * S, nx + 4.4 * S, ny + 4.4 * S), fill=rgba(P["night"]))
            dot_xy = (nx / S, ny / S, 10.0)
        # chevrons for history beyond the window (the pinned now-dot marks a clipped latest reading)
        if st.chev_col is not None:
            runs_xy = [(side, [xy[i][0] / S for i in idxs]) for side, idxs in clip_runs(dense)]
            obs, tick_xs = chevron_obstacles(st)
            chevs = place_chevrons(runs_xy, obs, tick_xs, dot_xy)
        cl = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        cdr = ImageDraw.Draw(cl)
        for cxp, side in chevs:
            pts = [(a * S, b * S) for a, b in chevron_pts(cxp, side)]
            cdr.line(pts, fill=rgba(P["night"]), width=int(6.4 * S), joint="curve")
            for p in (pts[0], pts[2]):
                cdr.ellipse((p[0] - 3.2 * S, p[1] - 3.2 * S, p[0] + 3.2 * S, p[1] + 3.2 * S), fill=rgba(P["night"]))
        for cxp, side in chevs:
            pts = [(a * S, b * S) for a, b in chevron_pts(cxp, side)]
            cdr.line(pts, fill=rgba(st.chev_col), width=int(3.0 * S), joint="curve")
            for p in (pts[0], pts[2]):
                cdr.ellipse((p[0] - 1.5 * S, p[1] - 1.5 * S, p[0] + 1.5 * S, p[1] + 1.5 * S), fill=rgba(st.chev_col))
        ov = Image.alpha_composite(ov, cl)
    info["chevrons"] = [{"x": round(c, 1), "side": s_} for c, s_ in chevs]

    # time axis
    hours = st.xlabels
    xs = [x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET) for h, _ in hours]
    grid = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grid)
    tick_x = list(xs)
    for h in st.extra_ticks:
        tick_x.append(x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET))
    for x in tick_x:
        gd.line((x * S, yh * S, x * S, yl * S), fill=rgba(P["night"], 70), width=max(1, int(1.0 * S)))
    ov = Image.alpha_composite(ov, grid)
    tick_top, tick_bot = yl + 1.0, yl + 6.0
    td = ImageDraw.Draw(ov)
    for x in tick_x:
        td.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(P["night"]), width=int(3.2 * S))
        td.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(P["sky"]), width=int(1.6 * S))

    f_ax = inter(st.ax_px * S, 750)
    geo, _, label_cy = xlabel_geometry(st)
    boxes = []
    for lab, cx_l, (left, top, right, bot), bb in geo:
        boxes.append((lab, (left, top, right, bot)))
        pill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(pill).rounded_rectangle((left * S, top * S, right * S, bot * S),
                                               radius=5 * S, fill=rgba(P["night"], 230))
        ov = Image.alpha_composite(ov, pill)
        td = ImageDraw.Draw(ov)
        td.text((cx_l * S - (bb[0] + bb[2]) / 2, label_cy * S - (bb[1] + bb[3]) / 2),
                lab, font=f_ax, fill=rgba(P["sky"]), anchor="la",
                stroke_width=int(1.1 * S), stroke_fill=rgba(P["night"]))
    info["xlabel_boxes"] = [(l, [round(v, 1) for v in b]) for l, b in boxes]

    # y axis
    f_y = inter(st.ay_px * S, 750)
    y_anchor = x0 + 20
    ybox = []
    for mg in V.Y_TICKS:
        yy = curve_xy(0, mg)[1]
        gd = ImageDraw.Draw(ov)
        gd.line(((x0 + 4) * S, yy * S, (x1 - 6) * S, yy * S), fill=rgba(P["sky"], 80), width=max(1, int(1.0 * S)))
        lab = str(mg)
        bb = ink_bbox(lab, f_y)
        bw, bh = (bb[2] - bb[0]) / S, (bb[3] - bb[1]) / S
        cx_l = y_anchor - bw / 2
        pad_x2, pad_y2 = 3.0, 1.8
        pill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(pill).rounded_rectangle(
            ((cx_l - bw / 2 - pad_x2) * S, (yy - bh / 2 - pad_y2) * S,
             (cx_l + bw / 2 + pad_x2) * S, (yy + bh / 2 + pad_y2) * S),
            radius=4.5 * S, fill=rgba(P["night"], 230))
        ov = Image.alpha_composite(ov, pill)
        td = ImageDraw.Draw(ov)
        td.text((cx_l * S - (bb[0] + bb[2]) / 2, yy * S - (bb[1] + bb[3]) / 2),
                lab, font=f_y, fill=rgba(P["sky"]), anchor="la",
                stroke_width=int(1.0 * S), stroke_fill=rgba(P["night"]))
        ybox.append((lab, [round(cx_l - bw / 2 - pad_x2, 1), round(yy - bh / 2 - pad_y2, 1),
                           round(cx_l + bw / 2 + pad_x2, 1), round(yy + bh / 2 + pad_y2, 1)]))
    info["ylabel_boxes"] = ybox
    return Image.alpha_composite(im, ov)


# ============================================================ ACTIVE: chips
def a_chips(im, st, info):
    N = im.size[0]
    s = S
    GAP, RING, PAD = 4.0, 2.2, 5.0
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    f_val = inter(st.chip_val_px * s, 830)
    f_lab = inter(13 * s, 780)
    layout = {}
    for ch in V.CHIPS:
        val = st.iob_val if ch["lab"] == "IOB" else ch["val"]
        cx, cy = ch["c"][0] * s, ch["c"][1] * s
        r = V.CHIP_R * s
        sh = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(sh).ellipse((cx - r, cy - r + 2 * s, cx + r, cy + r + 2 * s), fill=(6, 5, 20, 120))
        ov = Image.alpha_composite(ov, sh.filter(ImageFilter.GaussianBlur(radius=3 * s)))
        od = ImageDraw.Draw(ov)
        od.ellipse((cx - r, cy - r, cx + r, cy + r), fill=rgba(P["night"], 218))
        od.ellipse((cx - r, cy - r, cx + r, cy + r), outline=rgba(ch["col"], 255), width=int(RING * s))
        vb = ink_bbox(val, f_val)
        lb = ink_bbox(ch["lab"], f_lab)
        vh, lh = (vb[3] - vb[1]), (lb[3] - lb[1])
        inner = V.CHIP_R - RING - PAD
        top, bot = ch["c"][1] - inner, ch["c"][1] + inner
        if st.chip_labels:
            lab_bot = bot
            lab_top = lab_bot - lh / s
            val_bot = lab_top - GAP
            val_top = val_bot - vh / s
            gly_bot = val_top - GAP
            room = gly_bot - top
            cap = None
        else:       # large-font layout: no label row, value gets the room
            cap = 24.0
            gh_target_room = (bot - top) - GAP - vh / s
            room = min(gh_target_room, cap)
        gsize = 16.0
        gb = V._glyph_ink(ch["g"], gsize, s)
        gh, gw = gb[3] - gb[1], gb[2] - gb[0]
        fit = min(room / max(gh, 0.1), (2 * inner - 2) / max(gw, 0.1))
        gsize *= fit
        gb = V._glyph_ink(ch["g"], gsize, s)
        gh = gb[3] - gb[1]
        if gh > room:
            gsize *= (room / gh) * 0.98
            gb = V._glyph_ink(ch["g"], gsize, s)
            gh = gb[3] - gb[1]
        if st.chip_labels:
            gly_top = top + max(0, (room - gh) / 2)
        else:
            stack = gh + GAP + vh / s
            gly_top = top + ((bot - top) - stack) / 2
            val_top = gly_top + gh + GAP
            val_bot = val_top + vh / s
        gcx = ch["c"][0]
        gcy = gly_top - gb[1]
        ch["g"](od, gcx * s, gcy * s, gsize * s, rgba(ch["col"]))
        val_cy = (val_top + val_bot) / 2
        od.text((cx - (vb[0] + vb[2]) / 2, val_cy * s - (vb[1] + vb[3]) / 2),
                val, font=f_val, fill=rgba(P["sky"]), anchor="la")
        rec = {"glyph_ink": [round(gcx + gb[0], 2), round(gcy + gb[1], 2), round(gcx + gb[2], 2), round(gcy + gb[3], 2)],
               "value_ink": [round(ch["c"][0] - (vb[2] - vb[0]) / s / 2, 2), round(val_cy - vh / s / 2, 2),
                             round(ch["c"][0] + (vb[2] - vb[0]) / s / 2, 2), round(val_cy + vh / s / 2, 2)]}
        if st.chip_labels:
            lab_cy = (lab_top + lab_bot) / 2
            od.text((cx - (lb[0] + lb[2]) / 2, lab_cy * s - (lb[1] + lb[3]) / 2),
                    ch["lab"], font=f_lab, fill=rgba(P["sky"]), anchor="la")
        rec["gap_glyph_to_value"] = round(rec["value_ink"][1] - rec["glyph_ink"][3], 2)
        rec["value_width"] = round(rec["value_ink"][2] - rec["value_ink"][0], 2)
        rec["column_width"] = round(2 * inner, 2)
        layout[ch["lab"]] = rec
    info["chips"] = layout
    return Image.alpha_composite(im, ov)


# ============================================================ glyph: broken link
def link_broken(d, cx, cy, size, col, w, fill_mode=False):
    """Broken chain link: two open links on a diagonal with a clear gap, and two spark ticks.
    `size` is the glyph's overall extent (px)."""
    k = size / 22.0
    ang = math.radians(-45)
    ux, uy = math.cos(ang), math.sin(ang)
    px, py = -uy, ux

    def stadium(c, ln, wd, a):
        ca, sa = math.cos(a), math.sin(a)
        pts = []
        rr = wd / 2
        for t in np.linspace(-math.pi / 2, math.pi / 2, 16):
            pts.append((ln / 2 - rr + rr * math.cos(t), rr * math.sin(t)))
        for t in np.linspace(math.pi / 2, 3 * math.pi / 2, 16):
            pts.append((-(ln / 2 - rr) + rr * math.cos(t), rr * math.sin(t)))
        pts.append(pts[0])
        return [(c[0] + x * ca - y * sa, c[1] + x * sa + y * ca) for x, y in pts]
    off = 8.2 * k           # centre of each link from the glyph centre, along the diagonal
    for sgn in (-1, 1):
        c = (cx + sgn * off * ux, cy + sgn * off * uy)
        d.line(stadium(c, 10.0 * k, 6.0 * k, ang), fill=col, width=w, joint="curve")
    # spark ticks in the gap, perpendicular to the chain axis
    for sgn in (-1, 1):
        a0 = (cx + sgn * px * 2.6 * k, cy + sgn * py * 2.6 * k)
        b0 = (cx + sgn * px * 6.4 * k, cy + sgn * py * 6.4 * k)
        d.line([a0, b0], fill=col, width=w)


def status_pill(im, st, info):
    N = im.size[0]
    s = S
    cx = FACE * s / 2
    f = inter(24 * s, 800)
    tb = ink_bbox(st.status, f)
    tw, th = (tb[2] - tb[0]) / s, (tb[3] - tb[1]) / s
    gw = 24.0 if st.status_glyph else 0.0
    gap = 8.0 if st.status_glyph else 0.0
    inner_w = tw + gw + gap
    ph = 27.0
    YC = V.Y_UNIT + 2.0       # pill sits 2px lower than the unit baseline: air above for the number
    pw = inner_w + 24.0
    left, right = FACE / 2 - pw / 2, FACE / 2 + pw / 2
    top, bot = YC - ph / 2, YC + ph / 2
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    od.rounded_rectangle((left * s, top * s, right * s, bot * s), radius=ph / 2 * s, fill=rgba(P["night"], 236))
    od.rounded_rectangle((left * s, top * s, right * s, bot * s), radius=ph / 2 * s,
                         outline=rgba(P["sky"], 255), width=int(1.6 * s))
    x = left + 12.0
    if st.status_glyph:
        link_broken(od, (x + gw / 2) * s, YC * s, 18.5 * s, rgba(P["sky"]), int(2.2 * s))
        x += gw + gap
    od.text((x * s - tb[0], YC * s - (tb[1] + tb[3]) / 2), st.status, font=f, fill=rgba(P["sky"]), anchor="la")
    info["status_pill"] = [round(left, 1), round(top, 1), round(right, 1), round(bot, 1)]
    info["status_text_px"] = 24
    return Image.alpha_composite(im, ov)


# ===================================================================== arrows
def head_poly(tip, u, hl, hw):
    px, py = -u[1], u[0]
    base = (tip[0] - u[0] * hl, tip[1] - u[1] * hl)
    return [tip, (base[0] + px * hw, base[1] + py * hw), (base[0] - px * hw, base[1] - py * hw)], base


KEYLINE = 3.0     # face px of night around the aqua arrow (family arrows)


def arrow_shapes(origin, length, ang_deg, width, double=False):
    """v6 arrow geometry (shaft + chevron head + round tail). `double` stacks a 2nd head.
    Returns (shaft_poly, tail_circle, [head polys back->front])."""
    ang = math.radians(ang_deg)
    u = (math.cos(ang), math.sin(ang))
    px, py = -u[1], u[0]
    tip = (origin[0] + u[0] * length, origin[1] + u[1] * length)
    shw = width * 0.55
    if not double:
        hl, hw = length * 0.52, width * 2.15
        head, base = head_poly(tip, u, hl, hw)
        shaft_end = (tip[0] - u[0] * hl * 0.55, tip[1] - u[1] * hl * 0.55)
        heads = [head]
    else:
        hl, hw = length * 0.34, width * 1.62
        f_poly, f_base = head_poly(tip, u, hl, hw)
        back_tip = (tip[0] - u[0] * length * 0.37, tip[1] - u[1] * length * 0.37)
        b_poly, b_base = head_poly(back_tip, u, hl, hw)
        shaft_end = (b_base[0] + u[0] * hl * 0.5, b_base[1] + u[1] * hl * 0.5)
        heads = [b_poly, f_poly]
    shaft = [(origin[0] + px * shw, origin[1] + py * shw), (shaft_end[0] + px * shw, shaft_end[1] + py * shw),
             (shaft_end[0] - px * shw, shaft_end[1] - py * shw), (origin[0] - px * shw, origin[1] - py * shw)]
    return shaft, (origin[0], origin[1], shw), heads


def _fill_shapes(d, shape, col, grow=0.0, keyline_front=None):
    shaft, (tx, ty, tr), heads = shape
    lw = max(1, int(round(grow * 2)))
    def poly(p):
        d.polygon(p, fill=col)
        if grow > 0:
            d.line(p + [p[0]], fill=col, width=lw, joint="curve")
    poly(shaft)
    d.ellipse((tx - tr - grow, ty - tr - grow, tx + tr + grow, ty + tr + grow), fill=col)
    for i, h in enumerate(heads):
        if keyline_front is not None and i == len(heads) - 1 and len(heads) > 1:
            d.line(h + [h[0]], fill=keyline_front[0], width=int(keyline_front[1]), joint="curve")
        poly(h)


def arrow_sample_points(shape, grow, step=0.7):
    shaft, (tx, ty, tr), heads = shape
    pts = []
    for p in [shaft] + heads:
        for i in range(len(p)):
            a, b = p[i], p[(i + 1) % len(p)]
            n = max(1, int(math.hypot(b[0] - a[0], b[1] - a[1]) / step))
            for k in range(n):
                t = k / n
                pts.append((a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t))
    return pts, grow


def shape_at(direction, mid, s, example=False, scale=1.0):
    L_, W_ = 40.0 * scale, 6.8 * scale
    ang = EXAMPLE_ANGLE if example else DIRECTION_ANGLE[direction]
    a = math.radians(ang)
    u = (math.cos(a), math.sin(a))
    origin = (mid[0] - u[0] * L_ / 2, mid[1] - u[1] * L_ / 2)
    return arrow_shapes(origin, L_, ang, W_, double=direction in DOUBLE)


def _pt_box_dist(p, b):
    dx = max(b[0] - p[0], 0, p[0] - b[2])
    dy = max(b[1] - p[1], 0, p[1] - b[3])
    return math.hypot(dx, dy)


def arrow_clearances(shape, grow, number_ink, time_ink):
    pts, _ = arrow_sample_points(shape, grow)
    out = {"chip": 1e9, "number": 1e9, "time": 1e9}
    for p in pts:
        for ch in V.CHIPS:
            dc = math.hypot(p[0] - ch["c"][0], p[1] - ch["c"][1]) - V.CHIP_R - grow
            out["chip"] = min(out["chip"], dc)
        out["number"] = min(out["number"], _pt_box_dist(p, number_ink) - grow - 1.3)
        out["time"] = min(out["time"], _pt_box_dist(p, time_ink) - grow - 1.3)
    return out


def fit_arrow(direction, number_ink, time_ink):
    """Rotate the arrow about its axis midpoint; keep >= 3 px of air to the steps chip,
    the number and the time. First nudge the midpoint (cheap, <= ~8 px); if a 3-digit
    number leaves too little room, scale the arrow down in 8% steps (cost 2500*(1-k)^2)
    rather than lifting it off the number's centre line.
    Returns (mid, clearances, scale)."""
    a0 = math.radians(EXAMPLE_ANGLE)
    mid0 = (number_ink[2] + 12 + 20 * math.cos(a0), (number_ink[1] + number_ink[3]) / 2 + 4 + 20 * math.sin(a0))
    if direction == "NONE":      # the 'no direction' ring: fixed spot, same anchor as the example arrow
        return (mid0[0], mid0[1]), {}, 1.0
    best, best_cost = None, 1e18
    want = 3.0
    for scale in (1.0, 0.92, 0.84, 0.76):
        for dx in range(-14, 7):
            for dy in range(-10, 11):
                mid = (mid0[0] + dx, mid0[1] + dy)
                sh = shape_at(direction, mid, S, scale=scale)
                cl = arrow_clearances(sh, KEYLINE, number_ink, time_ink)
                worst = min(cl.values())
                cost = (dx * dx + dy * dy) + 2500 * (1 - scale) ** 2 + (0 if worst >= want else 1e6 * (want - worst))
                if cost < best_cost:
                    best, best_cost = (mid, cl, scale), cost
    return best


def draw_active_dir(im, mid, direction, s, example=False, scale=1.0, col=None, keyline=True, fill=True):
    """Draw one Nightscout direction as the v6 arrow about axis midpoint `mid` (face px)."""
    N = im.size[0]
    fill_c = col if col is not None else G.IN_RANGE
    if direction == "NONE":
        c = (mid[0] * s, mid[1] * s)
        r = 9.0 * s
        if keyline:
            under = Image.new("RGBA", (N, N), (0, 0, 0, 0))
            ImageDraw.Draw(under).ellipse((c[0] - r - 0.5 * s, c[1] - r - 0.5 * s, c[0] + r + 0.5 * s, c[1] + r + 0.5 * s), outline=rgba(P["night"]), width=int((3.6 + 2 * KEYLINE) * s))
            im = Image.alpha_composite(im, under)
        if fill:
            ImageDraw.Draw(im).ellipse((c[0] - r, c[1] - r, c[0] + r, c[1] + r), outline=rgba(fill_c), width=int(3.6 * s))
        return im
    L_, W_ = 40 * s * scale, 6.8 * s * scale
    ang = EXAMPLE_ANGLE if example else DIRECTION_ANGLE[direction]
    a = math.radians(ang)
    u = (math.cos(a), math.sin(a))
    origin = (mid[0] * s - u[0] * L_ / 2, mid[1] * s - u[1] * L_ / 2)
    if example:    # the v6 mockup arrow, drawn exactly as v6 draws it
        if keyline:
            under = Image.new("RGBA", (N, N), (0, 0, 0, 0))
            draw_arrow(ImageDraw.Draw(under), origin, L_, ang, W_ * 1.55, rgba(P["night"]))
            im = Image.alpha_composite(im, under)
        if fill:
            draw_arrow(ImageDraw.Draw(im), origin, L_, ang, W_, rgba(fill_c))
        return im
    sh = arrow_shapes(origin, L_, ang, W_, double=direction in DOUBLE)
    if keyline:
        under = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        _fill_shapes(ImageDraw.Draw(under), sh, rgba(P["night"]), grow=KEYLINE * s)
        im = Image.alpha_composite(im, under)
    if fill:
        _fill_shapes(ImageDraw.Draw(im), sh, rgba(fill_c), keyline_front=(rgba(P["night"]), 2.0 * s) if keyline else None)
    return im


def aod_chevron_arrow(d, origin, length, ang_deg, width, col, double=False):
    ang = math.radians(ang_deg)
    ux, uy = math.cos(ang), math.sin(ang)
    px, py = -uy, ux
    tip = (origin[0] + ux * length, origin[1] + uy * length)
    head_len = length * 0.52
    head_w = width * 2.15
    w = max(1, int(width))

    def chev(t, hl):
        base = (t[0] - ux * hl, t[1] - uy * hl)
        left = (base[0] + px * head_w, base[1] + py * head_w)
        right = (base[0] - px * head_w, base[1] - py * head_w)
        d.line([left, t, right], fill=col, width=w, joint="curve")
        return base
    if not double:
        base = (tip[0] - ux * head_len, tip[1] - uy * head_len)
        d.line([origin, base], fill=col, width=w)
        chev(tip, head_len)
    else:
        hl = length * 0.30
        back = (tip[0] - ux * length * 0.34, tip[1] - uy * length * 0.34)
        b2 = (back[0] - ux * hl, back[1] - uy * hl)
        d.line([origin, back], fill=col, width=w)
        chev(tip, hl)
        chev(back, hl)


def draw_aod_dir(im, mid, direction, s, col, example=False, scale=1.0):
    d = ImageDraw.Draw(im)
    L, W = 40 * s * scale, 2.4 * s
    if direction == "NONE":
        r = 9.0 * s
        d.ellipse((mid[0] - r, mid[1] - r, mid[0] + r, mid[1] + r), outline=col, width=max(1, int(W)))
        return im
    ang = EXAMPLE_ANGLE if example else DIRECTION_ANGLE[direction]
    a = math.radians(ang)
    u = (math.cos(a), math.sin(a))
    origin = (mid[0] - u[0] * L / 2, mid[1] - u[1] * L / 2)
    aod_chevron_arrow(d, origin, L, ang, W, col, double=direction in DOUBLE)
    return im


# ============================================================ ACTIVE: ring
def progress_ring(im, frac):
    N = im.size[0]
    cx = (N - 1) / 2.0
    yy, xx = np.mgrid[0:N, 0:N]
    dx, dy = xx - cx, yy - cx
    dist = np.hypot(dx, dy)
    R = N / 2
    r_o, r_i = R * 0.985, R * 0.952
    ann = (dist <= r_o) & (dist >= r_i)
    theta = np.mod(np.arctan2(dx, -dy), 2 * np.pi)
    done = ann & (theta <= frac * 2 * np.pi)
    track = np.zeros((N, N, 4), np.uint8)
    track[ann] = (*P["night"], 235)
    fill = np.zeros((N, N, 4), np.uint8)
    fill[done] = (*P["aqua"], 255)
    ov = Image.alpha_composite(Image.fromarray(track), Image.fromarray(fill))
    # night keylines on both edges of the progress band keep it crisp on the landscape
    d = ImageDraw.Draw(ov)
    rm = (r_o + r_i) / 2
    a = frac * 2 * math.pi
    ex, ey = cx + rm * math.sin(a), cx - rm * math.cos(a)
    cap = 5.4 * S
    d.ellipse((ex - cap - 1.5 * S, ey - cap - 1.5 * S, ex + cap + 1.5 * S, ey + cap + 1.5 * S), fill=rgba(P["night"]))
    d.ellipse((ex - cap, ey - cap, ex + cap, ey + cap), fill=rgba(P["sky"]))
    return Image.alpha_composite(im, ov)



def _centered_number_ink(text, font, s, cx_work, y_face):
    """Ink bbox of `text` when ink-centred at (cx_work, y_face * s), in face px."""
    nb = ink_bbox(text, font)
    x = cx_work - (nb[0] + nb[2]) / 2
    y = y_face * s - (nb[1] + nb[3]) / 2
    return [ (x + nb[0]) / s, (y + nb[1]) / s, (x + nb[2]) / s, (y + nb[3]) / s ]


def _padded(nink, st):
    p = st.fit_pad
    if not p:
        return nink
    return [nink[0] - p, nink[1] - 8.0, nink[2] + p, nink[3] + 8.0]


def _fit_number(st, t_bb, s, cx):
    """Pick a number scale. Stay at NUM_PX (or st.num_scale if already < 1)
    unless an arrow cannot keep a 3 px clearance even at arrow scale 0.76.
    Returns (num_scale, font, dummy_n_bb_work, arrow_fit_or_None)."""
    tink = [v / s for v in t_bb]
    # If the caller already chose a scale below 1, honour it as a ceiling.
    start = st.num_scale if st.num_scale < 1.0 else 1.0
    scales = [start] if start < 1.0 else [1.0, 0.96, 0.92, 0.88, 0.84]
    if st.fit_pad:
        scales = [1.0]          # the number never shrinks; the arrow may
    chosen = None
    for ns in scales:
        f_num = inter(V.NUM_PX * ns * s, 850)
        nink = _centered_number_ink(st.number, f_num, s, cx, V.Y_NUM)
        fit = None
        if st.arrow and st.arrow != "example":
            fit = fit_arrow(st.arrow, _padded(nink, st), tink)
            worst = min(fit[1].values()) if fit[1] else 99
            if worst < 3.0 and ns != scales[-1]:
                continue
        chosen = (ns, f_num, [v * s for v in nink], fit)
        break
    if chosen is None:
        ns = scales[-1]
        f_num = inter(V.NUM_PX * ns * s, 850)
        nink = _centered_number_ink(st.number, f_num, s, cx, V.Y_NUM)
        fit = fit_arrow(st.arrow, _padded(nink, st), tink) if st.arrow and st.arrow != "example" else None
        chosen = (ns, f_num, [v * s for v in nink], fit)
    return chosen




def urgent_pill_geometry(n_bb, s):
    """Pill box and stadium radius in working pixels, from the number ink box."""
    px, py = G.PILL_PAD_X * s, G.PILL_PAD_Y * s
    box = (n_bb[0] - px, n_bb[1] - py, n_bb[2] + px, n_bb[3] + py)
    radius = (box[3] - box[1]) / 2.0
    return box, radius


def draw_urgent_pill(im, n_bb, s, aod=False, mode="fill"):
    """Active: solid white fill + thin night outline, ruby digits drawn by the caller.
    AOD mode 'fill' / 'fill-dim': solid white capsule. 'outline': white stroke only."""
    N = im.size[0]
    box, radius = urgent_pill_geometry(n_bb, s)
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    if aod and mode == "outline":
        w = max(2, int(round(G.PILL_AOD_STROKE_PX * s)))
        d.rounded_rectangle(box, radius=radius, outline=rgba(G.PILL_BG), width=w)
    elif aod:
        d.rounded_rectangle(box, radius=radius, fill=rgba(G.PILL_BG))
    else:
        ol = G.PILL_OUTLINE_PX * s
        outer = (box[0] - ol, box[1] - ol, box[2] + ol, box[3] + ol)
        d.rounded_rectangle(outer, radius=radius + ol, fill=rgba(P["night"]))
        d.rounded_rectangle(box, radius=radius, fill=rgba(G.PILL_BG))
    im = Image.alpha_composite(im, ov)
    return im, box, radius


def dim_outside_pill(im, box, radius, factor):
    """Multiply RGB of every pixel outside the capsule by `factor`."""
    N = im.size[0]
    mask = Image.new("L", (N, N), 0)
    ImageDraw.Draw(mask).rounded_rectangle(box, radius=radius, fill=255)
    arr = np.array(im)
    keep = np.array(mask) > 0
    out = arr.copy()
    out[~keep, :3] = np.clip(np.round(out[~keep, :3] * factor), 0, 255).astype(np.uint8)
    return Image.fromarray(out)


def dim_outside_mask(im, keep_L, factor):
    """Multiply RGB of every pixel outside the keep mask by `factor`."""
    arr = np.array(im)
    keep = np.array(keep_L) > 0
    out = arr.copy()
    out[~keep, :3] = np.clip(np.round(out[~keep, :3] * factor), 0, 255).astype(np.uint8)
    return Image.fromarray(out)


def draw_urgent_digits(im, cx, y, text, font, s, keyline=False):
    """Ruby digits; optional thin white keyline (AOD outline mode, so they read on black)."""
    if keyline:
        w = max(2, int(round(G.PILL_AOD_DIGIT_KEYLINE_PX * s)))
        n_bb, _ = put_text_centered(im, cx, y, text, font, rgba(G.PILL_RUBY),
                                    stroke=w, stroke_fill=rgba(G.PILL_BG))
    else:
        n_bb, _ = put_text_centered(im, cx, y, text, font, rgba(G.PILL_RUBY))
    return n_bb


def glucose_kind(st):
    trend = None if st.arrow in (None, "example", "NONE") else st.arrow
    want = st.urgent_low
    if want and (st.stale or not U.urgent_shows(st)):
        want = False          # stale / future / out of numeric range (HIGH never uses this plate)
    return G.number_kind(st.number, trend, stale=st.stale,
                         dashed=st.number == "---", urgent_low=want)


def resolved_num_col(st, aod=False):
    kind = glucose_kind(st)
    col = G.solid_color(kind, aod=aod)
    if kind == "urgent-low":
        return kind, U.DIGIT
    if col is not None:
        return kind, col
    if kind == "tiedye":
        return kind, None
    # neutral / dashed: cream
    return kind, (A.CREAM if aod else P["sky"])


# ================================================================ ACTIVE face
def render_active(st: State):
    N = FACE * S
    s = N / FACE
    cx = R = N / 2
    info = {"state": st.name}
    im = Image.new("RGBA", (N, N), rgba(AMOLED))
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wash)
    for rad, col, a in [(0.98, P["night"], 90), (0.86, P["dusk"], 50), (0.62, P["night"], 0)]:
        rr = R * rad
        wd.ellipse((cx - rr, cx - rr, cx + rr, cx + rr), fill=rgba(col, a))
    im = Image.alpha_composite(im, wash.filter(ImageFilter.GaussianBlur(radius=SS * 8)))
    r_in = R * 0.952
    land = Image.alpha_composite(V.landscape(N), V.scrims(N))
    m = Image.new("L", (N, N), 0)
    ImageDraw.Draw(m).ellipse((cx - r_in, cx - r_in, cx + r_in, cx + r_in), fill=255)
    im.paste(land, (0, 0), m)

    im = a_chart(im, st, info)
    if st.ring is None:
        im = draw_gradient_ring(im, cx, cx, R * 0.985, R * 0.952, alpha=150)
    else:
        im = progress_ring(im, st.ring)
    im = a_chips(im, st, info)

    f_time = inter(V.TIME_PX * s, 760)
    f_unit = inter(st.unit_px * s, 760)
    f_label = inter(14 * s, 800)
    t_bb, _ = put_text_centered(im, cx, V.Y_TIME * s, st.time_text, f_time, rgba(P["sky"]),
                                stroke=int(1.3 * s), stroke_fill=rgba(P["night"]))
    n_bb = None
    if st.number:
        num_scale, f_num, n_bb, arrow_fit = _fit_number(st, t_bb, s, cx)
        info["num_scale"] = num_scale
        kind, ncol = resolved_num_col(st, aod=False)
        info["glucose_kind"] = kind
        tiedye_ink = None
        if kind == "urgent-low":
            bdim = U.badge_dim(st.age_min)
            info["badge_dim"] = bdim
            im, geo = U.draw_active_badge(im, n_bb, s, st.urgent_design, dim=bdim)
            n_bb = U.digits_active(im, cx, V.Y_NUM * s, st.number, f_num, s, st.urgent_design, put_text_centered, rgba,
                                   dim=bdim, n_bb_work=n_bb)
            info["urgent_geometry"] = {k: ([round(v, 2) for v in x] if isinstance(x, (tuple, list)) else x) for k, x in geo.items()}
        elif kind == "tiedye":
            nb = ink_bbox(st.number, f_num)
            origin = (cx - (nb[0] + nb[2]) / 2, V.Y_NUM * s - (nb[1] + nb[3]) / 2)
            n_bb, _ = put_text_centered(im, cx, V.Y_NUM * s, st.number, f_num, rgba(P["night"]),
                                        stroke=int(round(st.num_stroke * s)), stroke_fill=rgba(P["night"]))
            fill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
            ImageDraw.Draw(fill).text(origin, st.number, font=f_num, fill=(255, 255, 255, 255), anchor="la")
            tiedye_ink = G.ink_bbox_of(fill)
            dyed = G.paint_tiedye(fill, tiedye_ink)
            if st.num_glow:
                soft = dyed.copy()
                soft.putalpha(soft.split()[-1].point(lambda a: int(a * 0.45)))
                im = Image.alpha_composite(im, soft.filter(ImageFilter.GaussianBlur(radius=4 * s)))
            im = Image.alpha_composite(im, dyed)
        else:
            if st.num_glow:
                nb = ink_bbox(st.number, f_num)
                gl = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                ImageDraw.Draw(gl).text((cx - (nb[0] + nb[2]) / 2, V.Y_NUM * s - (nb[1] + nb[3]) / 2), st.number,
                                        font=f_num, fill=rgba(ncol, 110), anchor="la")
                im = Image.alpha_composite(im, gl.filter(ImageFilter.GaussianBlur(radius=4 * s)))
            n_bb, _ = put_text_centered(im, cx, V.Y_NUM * s, st.number, f_num, rgba(ncol),
                                        stroke=int(round(st.num_stroke * s)), stroke_fill=rgba(P["night"]))
        info["number_ink"] = [round(v / s, 2) for v in n_bb]
        info["number_ink_center_x"] = round((n_bb[0] + n_bb[2]) / 2 / s, 2)
        underline_col = None if kind == "urgent-low" else (ncol if (st.underline is not None and ncol is not None) else st.underline)
        if underline_col:
            ub = n_bb
            y_u = 153.0 * s
            ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
            od = ImageDraw.Draw(ov)
            od.rounded_rectangle((ub[0] - 1.4 * s, y_u - 2.2 * s, ub[2] + 1.4 * s, y_u + 2.2 * s), radius=2.2 * s, fill=rgba(P["night"]))
            od.rounded_rectangle((ub[0], y_u - 1.2 * s, ub[2], y_u + 1.2 * s), radius=1.2 * s, fill=rgba(underline_col))
            im = Image.alpha_composite(im, ov)
            info["underline_y"] = [round(153.0 - 1.2, 1), round(153.0 + 1.2, 1)]
        # stale: no arrow, even if one was left on the state by mistake
        if st.arrow and not st.stale:
            hero_flat = (kind == "tiedye" and st.arrow == "Flat" and num_scale == 1.0)
            a0 = math.radians(EXAMPLE_ANGLE)
            if hero_flat:
                # Official v8 placement: shaft origin just right of the number.
                a_len, a_w, gap = 40 * s, 6.8 * s, 12 * s
                a_origin = (n_bb[2] + gap, (n_bb[1] + n_bb[3]) / 2 + 4 * s)
                under = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                draw_arrow(ImageDraw.Draw(under), a_origin, a_len, 0.0, a_w * 1.55, rgba(P["night"]))
                im = Image.alpha_composite(im, under)
                arr = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                draw_arrow(ImageDraw.Draw(arr), a_origin, a_len, 0.0, a_w, (255, 255, 255, 255))
                im = Image.alpha_composite(im, G.paint_tiedye(arr, tiedye_ink))
                info["arrow_mid"] = [round((a_origin[0] + a_len / 2) / s, 1),
                                     round(a_origin[1] / s, 1)]
            elif st.arrow == "example":
                mid = (n_bb[2] + 12 * s + 20 * s * math.cos(a0), (n_bb[1] + n_bb[3]) / 2 + 4 * s + 20 * s * math.sin(a0))
                mid = (mid[0] / s, mid[1] / s)
                if kind == "tiedye":
                    im = draw_active_dir(im, mid, "FortyFiveUp", s, example=True, keyline=True, fill=False)
                    layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                    layer = draw_active_dir(layer, mid, "FortyFiveUp", s, example=True, keyline=False, fill=True, col=(255, 255, 255))
                    im = Image.alpha_composite(im, G.paint_tiedye(layer, tiedye_ink))
                else:
                    im = draw_active_dir(im, mid, "FortyFiveUp", s, example=True, col=ncol)
            else:
                mid, cl, sc_ = arrow_fit
                if kind == "tiedye":
                    im = draw_active_dir(im, mid, st.arrow, s, scale=sc_, keyline=True, fill=False)
                    layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                    layer = draw_active_dir(layer, mid, st.arrow, s, scale=sc_, keyline=False, fill=True, col=(255, 255, 255))
                    im = Image.alpha_composite(im, G.paint_tiedye(layer, tiedye_ink))
                else:
                    im = draw_active_dir(im, mid, st.arrow, s, scale=sc_, col=ncol)
                info["arrow_scale"] = sc_
                info["arrow_clearance_px"] = {k: round(v, 2) for k, v in cl.items()}
                info["arrow_mid"] = [round(mid[0], 1), round(mid[1], 1)]
            info["arrow"] = st.arrow
    info["time_ink_center_x"] = round((t_bb[0] + t_bb[2]) / 2 / s, 2)
    info["time_ink"] = [round(v / s, 2) for v in t_bb]

    if st.status:
        im = status_pill(im, st, info)
    else:
        u_cy = V.Y_UNIT + st.unit_dy
        u_bb, _ = put_text_centered(im, cx, u_cy * s, st.unit, f_unit, rgba(P["sky"]),
                                    stroke=int(1.1 * s), stroke_fill=rgba(P["night"]))
        info["unit_ink"] = [round(v / s, 2) for v in u_bb]
        info["unit_ink_center_x"] = round((u_bb[0] + u_bb[2]) / 2 / s, 2)
        if st.age:
            im, age_lay = V.draw_age_tag(im, st.age, [v / s for v in u_bb], u_cy, s, style="active")
            info["age_pill"] = [round(v, 2) for v in age_lay["pill"]]
            info["age_clearance_to_chip"] = round(age_lay["clearance_to_chip"], 2)
            info["age_font_px"] = age_lay["font_px"]
        if glucose_kind(st) == "urgent-low" and st.number != "LOW":
            im, tag_box = U.draw_low_tag(im, s, info["unit_ink"], u_cy, st.urgent_design, False,
                                         inter, put_text_centered, rgba, ink_bbox)
            info["low_tag"] = [round(v, 2) for v in tag_box]

    # EXAMPLE DATA pill (unchanged from v6)
    label = "EXAMPLE DATA"
    track = 1.4 * s
    adv = [f_label.getlength(c) for c in label]
    total = sum(adv) + track * (len(label) - 1)
    eb = ink_bbox("E", f_label)
    pill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(pill).rounded_rectangle((cx - total / 2 - 10 * s, V.Y_LABEL * s - 10.5 * s,
                                            cx + total / 2 + 10 * s, V.Y_LABEL * s + 10.5 * s),
                                           radius=10.5 * s, fill=rgba(P["night"], 225))
    im = Image.alpha_composite(im, pill)
    d = ImageDraw.Draw(im)
    x = cx - total / 2
    ys = V.Y_LABEL * s - (eb[1] + eb[3]) / 2
    for c, w in zip(label, adv):
        d.text((x, ys), c, font=f_label, fill=rgba(P["sky"]), anchor="la")
        x += w + track

    mask = Image.new("L", (N, N), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, N - 1, N - 1), fill=255)
    out = im.copy()
    out.putalpha(ImageChops.multiply(out.split()[-1], mask))
    return out, info


# ===================================================================== AOD
def aod_chart(im, st, info):
    N = im.size[0]
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    x0, y0, x1, y1 = CHART
    yh, yl = RAIL_TOP, RAIL_BOT
    for mg in V.Y_TICKS:
        yy = curve_xy(0, mg)[1]
        d.line(((x0 + 4) * S, yy * S, (x1 - 6) * S, yy * S), fill=rgba(A.CREAM, 70), width=max(1, int(1.0 * S)))
    chevs, dot_xy = [], None
    if st.curve:
        dense = catmull_rom(list(st.curve), n_per=40)
        xy = [(curve_xy(t, v)[0] * S, curve_xy(t, v)[1] * S) for t, v in dense]
        lw = max(2, int(2.2 * S))
        lay = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ld = ImageDraw.Draw(lay)
        for i in range(len(xy) - 1):
            if st.curve_col == "stale":
                col = dim(STALE_CURVE, 0.88)
            else:
                col = dim(G.plot_stroke_color(dense[i][1]), 0.88)
            ld.line([xy[i], xy[i + 1]], fill=rgba(col), width=lw)
            r = lw / 2
            ld.ellipse((xy[i][0] - r, xy[i][1] - r, xy[i][0] + r, xy[i][1] + r), fill=rgba(col))
        lay.putalpha(ImageChops.multiply(lay.split()[-1], strip_mask(N)))
        ov = Image.alpha_composite(ov, lay)
        d = ImageDraw.Draw(ov)
        nx, ny = xy[-1]
        nv = dense[-1][1]
        ny = min(max(ny, EDGE_TOP * S), EDGE_BOT * S)
        nc = dim(STALE_CURVE, 0.88) if st.curve_col == "stale" else dim(G.plot_stroke_color(nv), 0.90)
        r1, r2 = 6.0 * S, 2.2 * S
        if st.dot in ("normal", "hollow"):
            d.ellipse((nx - r1, ny - r1, nx + r1, ny + r1), outline=rgba(A.CREAM), width=max(1, int(1.5 * S)))
            if st.dot == "normal":
                d.ellipse((nx - r2, ny - r2, nx + r2, ny + r2), fill=rgba(nc))
            dot_xy = (nx / S, ny / S, 6.0)
        if st.aod_chev_col is not None:
            runs_xy = [(side, [xy[i][0] / S for i in idxs]) for side, idxs in clip_runs(dense)]
            obs, tick_xs = chevron_obstacles(st, aod=True)
            chevs = place_chevrons(runs_xy, obs, tick_xs, dot_xy)
        for cxp, side in chevs:
            pts = [(a * S, b * S) for a, b in chevron_pts(cxp, side)]
            d.line(pts, fill=rgba(st.aod_chev_col), width=max(2, int(2.2 * S)), joint="curve")
    info["chevrons"] = [{"x": round(c, 1), "side": s_} for c, s_ in chevs]

    hours = st.xlabels
    xs = [x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET) for h, _ in hours]
    tick_x = list(xs) + [x0 + INSET_L + ((3 + h) / 3.0) * (x1 - x0 - INSET_L - INSET) for h in st.extra_ticks]
    tick_top, tick_bot = yl + 1.0, yl + 6.0
    for x in tick_x:
        d.line((x * S, yh * S, x * S, yl * S), fill=rgba(A.CREAM, 50), width=max(1, int(1.0 * S)))
        d.line((x * S, tick_top * S, x * S, tick_bot * S), fill=rgba(A.CREAM), width=max(1, int(1.4 * S)))
    f_ax = inter(st.ax_px * S, 750)
    geo, _, label_cy = xlabel_geometry(st, aod=True)
    boxes = []
    for lab, cx_l, (left, top, right, bot), bb in geo:
        d.text((cx_l * S - (bb[0] + bb[2]) / 2, label_cy * S - (bb[1] + bb[3]) / 2),
               lab, font=f_ax, fill=rgba(A.CREAM), anchor="la")
        boxes.append((lab, [round(left, 1), round(top, 1), round(right, 1), round(bot, 1)]))
    info["xlabel_boxes"] = boxes
    f_y = inter(st.ay_px * S, 750)
    y_anchor = x0 + 20
    for mg in V.Y_TICKS:
        yy = curve_xy(0, mg)[1]
        lab = str(mg)
        bb = ink_bbox(lab, f_y)
        bw = (bb[2] - bb[0]) / S
        cx_l = y_anchor - bw / 2
        d.text((cx_l * S - (bb[0] + bb[2]) / 2, yy * S - (bb[1] + bb[3]) / 2),
               lab, font=f_y, fill=rgba(A.CREAM), anchor="la")
    return Image.alpha_composite(im, ov)


def aod_chips(im, st, info):
    N = im.size[0]
    s = S
    GAP, RING, PAD = 4.0, 1.5, 5.0
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    f_val = inter(st.chip_val_px * s, 830)
    f_lab = inter(13 * s, 780)
    gw = 1.8
    layout = {}
    for ch in A.CHIPS:
        val = st.iob_val if ch["lab"] == "IOB" else ch["val"]
        cx, cy = ch["c"][0] * s, ch["c"][1] * s
        r = V.CHIP_R * s
        od.ellipse((cx - r, cy - r, cx + r, cy + r), fill=rgba(A.BLACK))
        od.ellipse((cx - r, cy - r, cx + r, cy + r), outline=rgba(ch["col"]), width=int(RING * s))
        vb = ink_bbox(val, f_val)
        lb = ink_bbox(ch["lab"], f_lab)
        vh, lh = (vb[3] - vb[1]), (lb[3] - lb[1])
        inner = V.CHIP_R - RING - PAD
        top, bot = ch["c"][1] - inner, ch["c"][1] + inner
        if st.chip_labels:
            lab_bot = bot
            lab_top = lab_bot - lh / s
            val_bot = lab_top - GAP
            val_top = val_bot - vh / s
            room = (val_top - GAP) - top
        else:
            room = min((bot - top) - GAP - vh / s, 24.0)
        gsize = 16.0
        gb = A._glyph_ink(ch["g"], gsize, s, gw)
        gh, gww = gb[3] - gb[1], gb[2] - gb[0]
        fit = min(room / max(gh, 0.1), (2 * inner - 2) / max(gww, 0.1))
        gsize *= fit
        gb = A._glyph_ink(ch["g"], gsize, s, gw)
        gh = gb[3] - gb[1]
        if gh > room:
            gsize *= (room / gh) * 0.98
            gb = A._glyph_ink(ch["g"], gsize, s, gw)
            gh = gb[3] - gb[1]
        if st.chip_labels:
            gly_top = top + max(0, (room - gh) / 2)
        else:
            stack = gh + GAP + vh / s
            gly_top = top + ((bot - top) - stack) / 2
            val_top = gly_top + gh + GAP
            val_bot = val_top + vh / s
        gcx, gcy = ch["c"][0], gly_top - gb[1]
        ch["g"](od, gcx * s, gcy * s, gsize * s, rgba(ch["col"]), max(1, int(gw * s)))
        val_cy = (val_top + val_bot) / 2
        od.text((cx - (vb[0] + vb[2]) / 2, val_cy * s - (vb[1] + vb[3]) / 2),
                val, font=f_val, fill=rgba(A.CREAM), anchor="la")
        if st.chip_labels:
            lab_cy = (lab_top + lab_bot) / 2
            od.text((cx - (lb[0] + lb[2]) / 2, lab_cy * s - (lb[1] + lb[3]) / 2),
                    ch["lab"], font=f_lab, fill=rgba(AOD_CHIP_LAB), anchor="la")
        layout[ch["lab"]] = {"value_width": round((vb[2] - vb[0]) / s, 2), "column_width": round(2 * inner, 2),
                             "gap_glyph_to_value": round(val_cy - vh / s / 2 - (gcy + gb[3]), 2)}
    info["chips"] = layout
    return Image.alpha_composite(im, ov)


def aod_status(im, st, info):
    s = S
    d = ImageDraw.Draw(im)
    f = inter(24 * s, 800)
    tb = ink_bbox(st.status, f)
    tw = (tb[2] - tb[0]) / s
    gw = 24.0 if st.status_glyph else 0.0
    gap = 8.0 if st.status_glyph else 0.0
    total = tw + gw + gap
    x = FACE / 2 - total / 2
    if st.status_glyph:
        link_broken(d, (x + gw / 2) * s, V.Y_UNIT * s, 18.5 * s, rgba(A.CREAM), max(2, int(1.8 * s)))
        x += gw + gap
    d.text((x * s - tb[0], V.Y_UNIT * s - (tb[1] + tb[3]) / 2), st.status, font=f, fill=rgba(A.CREAM), anchor="la")
    info["status_ink"] = [round(FACE / 2 - total / 2, 1), round(V.Y_UNIT - (tb[3] - tb[1]) / s / 2, 1),
                          round(FACE / 2 + total / 2, 1), round(V.Y_UNIT + (tb[3] - tb[1]) / s / 2, 1)]
    return im


def aod_progress(im, frac):
    N = im.size[0]
    cx = N / 2
    r = N / 2 * 0.968
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    box = (cx - r, cx - r, cx + r, cx + r)
    d.ellipse(box, outline=rgba(dim(P["sky"], 0.30)), width=max(1, int(1.2 * S)))
    d.arc(box, start=-90, end=-90 + 360 * frac, fill=rgba(AOD_AQUA_B), width=max(3, int(4.0 * S)))
    a = math.radians(-90 + 360 * frac)
    ex, ey = cx + r * math.cos(a), cx + r * math.sin(a)
    d.ellipse((ex - 4.2 * S, ey - 4.2 * S, ex + 4.2 * S, ey + 4.2 * S), outline=rgba(A.CREAM), width=max(1, int(1.4 * S)))
    return Image.alpha_composite(im, ov)


def render_aod(st: State):
    N = FACE * S
    s = N / FACE
    cx = R = N / 2
    info = {"state": st.name}
    im = Image.new("RGBA", (N, N), rgba(A.BLACK, 255))
    sw = max(2, int(1.35 * s))
    land = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    A.draw_landscape(ImageDraw.Draw(land), sw)
    r_in = R * 0.968
    m = Image.new("L", (N, N), 0)
    ImageDraw.Draw(m).ellipse((cx - r_in, cx - r_in, cx + r_in, cx + r_in), fill=255)
    land.putalpha(ImageChops.multiply(land.split()[-1], m))
    im = Image.alpha_composite(im, land)

    im = aod_chart(im, st, info)
    if st.ring is None:
        im = A.draw_ring(im, cx, cx, R * 0.968, max(2, int(1.6 * s)))
    else:
        im = aod_progress(im, st.ring)
    im = aod_chips(im, st, info)

    f_time = inter(V.TIME_PX * s, 760)
    f_unit = inter(st.unit_px * s, 760)
    f_label = inter(14 * s, 800)
    stroke_t = max(2, int(2.1 * s))
    stroke_n = max(2, int(2.3 * s))
    t_bb, _ = put_text_centered(im, cx, V.Y_TIME * s, st.time_text, f_time, rgba(A.BLACK),
                                stroke=stroke_t, stroke_fill=rgba(A.CREAM))
    info["time_ink_center_x"] = round((t_bb[0] + t_bb[2]) / 2 / s, 2)
    if st.number:
        num_scale, f_num, n_bb, arrow_fit = _fit_number(st, t_bb, s, cx)
        info["num_scale"] = num_scale
        kind, ncol = resolved_num_col(st, aod=True)
        info["glucose_kind"] = kind
        tiedye_ink = None
        if kind == "urgent-low":
            bdim = U.badge_dim(st.age_min)
            info["badge_dim"] = bdim
            im, geo = U.draw_aod_badge(im, n_bb, s, st.urgent_design, dim=bdim)
            n_bb = U.digits_aod(im, cx, V.Y_NUM * s, st.number, f_num, s, st.urgent_design, put_text_centered, rgba, dim=bdim)
            info["urgent_geometry"] = {k: ([round(v, 2) for v in x] if isinstance(x, (tuple, list)) else x) for k, x in geo.items()}
        elif kind == "tiedye":
            # black fill, white stroke, then recolour the ring with the gradient
            n_bb, _ = put_text_centered(im, cx, V.Y_NUM * s, st.number, f_num, rgba(A.BLACK),
                                        stroke=stroke_n, stroke_fill=(255, 255, 255, 255))
            stroke_im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
            put_text_centered(stroke_im, cx, V.Y_NUM * s, st.number, f_num, (0, 0, 0, 0),
                              stroke=stroke_n, stroke_fill=(255, 255, 255, 255))
            fill_im = Image.new("RGBA", (N, N), (0, 0, 0, 0))
            put_text_centered(fill_im, cx, V.Y_NUM * s, st.number, f_num, (255, 255, 255, 255))
            tiedye_ink = G.ink_bbox_of(fill_im)
            st_a = np.array(stroke_im.split()[-1])
            fi_a = np.array(fill_im.split()[-1])
            ring = (st_a > 16) & (fi_a <= 16)
            dyed = G.paint_tiedye(stroke_im, tiedye_ink, mask=Image.fromarray((ring * 255).astype("uint8")))
            base = np.array(im)
            src = np.array(dyed)
            base[ring, :3] = src[ring, :3]
            base[ring, 3] = np.maximum(base[ring, 3], src[ring, 3])
            base[fi_a > 16, :3] = 0
            im = Image.fromarray(base)
        else:
            n_bb, _ = put_text_centered(im, cx, V.Y_NUM * s, st.number, f_num, rgba(A.BLACK),
                                        stroke=stroke_n, stroke_fill=rgba(ncol))
        info["number_ink"] = [round(v / s, 2) for v in n_bb]
        info["number_ink_center_x"] = round((n_bb[0] + n_bb[2]) / 2 / s, 2)
        ul = None if kind == "urgent-low" else (st.aod_underline if st.aod_underline is not None else (ncol if kind in ("low", "high") and st.underline else None))
        if ul:
            d = ImageDraw.Draw(im)
            y_u = 153.0 * s
            d.line((n_bb[0], y_u, n_bb[2], y_u), fill=rgba(ul), width=max(2, int(2.2 * s)))
        if st.arrow and not st.stale:
            hero_flat = (kind == "tiedye" and st.arrow == "Flat" and num_scale == 1.0)
            a0 = math.radians(EXAMPLE_ANGLE)
            acol = ncol or A.CREAM
            if hero_flat:
                a_len, a_w, gap = 40 * s, 2.4 * s, 12 * s
                a_origin = (n_bb[2] + gap, (n_bb[1] + n_bb[3]) / 2 + 4 * s)
                arrw = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                A.thin_arrow(ImageDraw.Draw(arrw), a_origin, a_len, 0.0, a_w, (255, 255, 255, 255))
                im = Image.alpha_composite(im, G.paint_tiedye(arrw, tiedye_ink))
            elif st.arrow == "example":
                mid = (n_bb[2] + 12 * s + 20 * s * math.cos(a0), (n_bb[1] + n_bb[3]) / 2 + 4 * s + 20 * s * math.sin(a0))
                if kind == "tiedye":
                    layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                    layer = draw_aod_dir(layer, mid, "FortyFiveUp", s, (255, 255, 255, 255), example=True)
                    im = Image.alpha_composite(im, G.paint_tiedye(layer, tiedye_ink))
                else:
                    im = draw_aod_dir(im, mid, "FortyFiveUp", s, rgba(acol), example=True)
            else:
                mid, cl, sc_ = arrow_fit
                if kind == "tiedye":
                    layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                    layer = draw_aod_dir(layer, (mid[0] * s, mid[1] * s), st.arrow, s, (255, 255, 255, 255), scale=sc_)
                    im = Image.alpha_composite(im, G.paint_tiedye(layer, tiedye_ink))
                else:
                    if kind == "urgent-low":
                        layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
                        layer = draw_aod_dir(layer, (mid[0] * s, mid[1] * s), st.arrow, s, rgba(acol), scale=sc_)
                        im = Image.alpha_composite(im, layer)
                        if info.get("_urgent_keep") is not None:
                            info["_urgent_keep"] = ImageChops.lighter(info["_urgent_keep"], layer.split()[-1])
                    else:
                        im = draw_aod_dir(im, (mid[0] * s, mid[1] * s), st.arrow, s, rgba(acol), scale=sc_)
                info["arrow_scale"] = sc_
                info["arrow_clearance_px"] = {k: round(v, 2) for k, v in cl.items()}
    if st.status:
        im = aod_status(im, st, info)
    else:
        u_cy = V.Y_UNIT + st.unit_dy
        u_bb, _ = put_text_centered(im, cx, u_cy * s, st.unit, f_unit, rgba(A.BLACK),
                          stroke=max(1, int(1.4 * s)), stroke_fill=rgba(A.CREAM))
        info["unit_ink"] = [round(v / s, 2) for v in u_bb]
        info["unit_ink_center_x"] = round((u_bb[0] + u_bb[2]) / 2 / s, 2)
        if st.age:
            im, age_lay = V.draw_age_tag(im, st.age, [v / s for v in u_bb], u_cy, s,
                                         style="aod", col=A.CREAM)
            info["age_pill"] = [round(v, 2) for v in age_lay["pill"]]
            info["age_clearance_to_chip"] = round(age_lay["clearance_to_chip"], 2)
            info["age_font_px"] = age_lay["font_px"]
        if glucose_kind(st) == "urgent-low" and st.number != "LOW":
            im, tag_box = U.draw_low_tag(im, s, info["unit_ink"], u_cy, st.urgent_design, True,
                                         inter, put_text_centered, rgba, ink_bbox)
            info["low_tag"] = [round(v, 2) for v in tag_box]

    label = "EXAMPLE DATA"
    track = 1.4 * s
    adv = [f_label.getlength(c) for c in label]
    total = sum(adv) + track * (len(label) - 1)
    eb = ink_bbox("E", f_label)
    d = ImageDraw.Draw(im)
    x = cx - total / 2
    ys = V.Y_LABEL * s - (eb[1] + eb[3]) / 2
    for c, w in zip(label, adv):
        d.text((x, ys), c, font=f_label, fill=rgba(dim(P["sky"], 0.52)), anchor="la")
        x += w + track
    if glucose_kind(st) == "urgent-low" and getattr(st, "aod_pill_mode", "fill") == "fill-dim":
        keep = info.get("_urgent_keep")
        pbox = info.get("_pill_box_work")
        pr = info.get("_pill_radius_work")
        if keep is not None:
            im = dim_outside_mask(im, keep, G.PILL_AOD_DIM)
            info["pill_dim_factor"] = G.PILL_AOD_DIM
        elif pbox is not None:
            im = dim_outside_pill(im, pbox, pr, G.PILL_AOD_DIM)
            info["pill_dim_factor"] = G.PILL_AOD_DIM
    mask = Image.new("L", (N, N), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, N - 1, N - 1), fill=255)
    out = im.copy()
    out.putalpha(ImageChops.multiply(out.split()[-1], mask))
    return out, info


def down(img):
    return img.resize((FACE, FACE), Image.LANCZOS)


def lit_percent(face):
    return A.lit_percent(face)[0]


def mean_value_percent(face):
    """Wear OS WO-P7 style: mean of max(R,G,B)/255 over the circle, white = 100%."""
    arr = np.array(face.convert("RGBA")).astype(np.float64)
    n = arr.shape[0]
    yy, xx = np.ogrid[:n, :n]
    c = (n - 1) / 2
    inside = (xx - c) ** 2 + (yy - c) ** 2 <= (c - 0.5) ** 2
    lumv = (0.2126 * arr[..., 0] + 0.7152 * arr[..., 1] + 0.0722 * arr[..., 2]) / 255.0
    return float(100.0 * lumv[inside].mean())


# =============================================================== axis label rules
def hour_label(h24, mode):
    if mode == "24h":
        return f"{h24 % 24:02d}"
    h12 = h24 % 12 or 12
    return f"{h12}{'am' if (h24 % 24) < 12 else 'pm'}"


def axis_label_set(hour, minute, mode, min_gap=4.0):
    """Whole-hour labels inside the 3-hour window ending at hour:minute.

    offset = -(hours ago); a tick exists for every whole hour with -3 <= offset <= 0.
    'now' is never drawn. If two label pills would come within `min_gap` px the
    older (left) one is dropped. Returns (xlabels, dropped_labels, ticks_offsets).
    """
    now_min = hour * 60 + minute
    cands = []
    for k in range(0, 4):                       # 0..3 whole hours back
        t_min = (now_min // 60 - k) * 60
        ago = (now_min - t_min) / 60.0
        if 0 <= ago <= 3.0 + 1e-9:
            cands.append((-ago, hour_label((t_min // 60) % 24, mode)))
    cands.sort()
    st = State(xlabels=list(cands))
    dropped = []
    while True:
        geo, _, _ = xlabel_geometry(st)
        bad = None
        for i in range(len(geo) - 1):
            if geo[i + 1][2][0] - geo[i][2][2] < min_gap:
                bad = i
                break
        if bad is None:
            break
        dropped.append(st.xlabels[bad][1])
        st = State(xlabels=[x for j, x in enumerate(st.xlabels) if j != bad])
    return st.xlabels, dropped
