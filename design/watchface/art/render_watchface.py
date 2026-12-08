#!/usr/bin/env python3
"""Longboard watch face for Google Pixel Watch 5.

One presentation mockup (1080x1080) of a round Pixel Watch-style frame
plus the bare 450x450 face. Rendered at 4x and downsampled with LANCZOS.

The face shows time, a hero glucose number with a trend arrow, and a
3-hour glucose curve with a 70–180 target band and a now-dot.

Rules honored:
- Longboard palette only (P dict from icon3.py).
- Inter bold for numbers and time. Strong contrast, no faint gray.
- EXAMPLE DATA label required.
- No treatment imagery; no 'AI', 'controls', or 'smooths';
  no notifications; no real people.
"""
from __future__ import annotations

import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

# ---------------------------------------------------------------------------
# Canvas
# ---------------------------------------------------------------------------
SS = 4
FACE = 450
PRES = 1080

# ---------------------------------------------------------------------------
# Palette used by the watch-face art scripts.
# ---------------------------------------------------------------------------
H = lambda s: tuple(int(s[i : i + 2], 16) for i in (1, 3, 5))
P = {
    k: H(v)
    for k, v in dict(
        night="#1C1951",
        dusk="#272361",
        plum="#701B53",
        violet="#733D82",
        mauve="#826C9C",
        crimson="#A8204E",
        ruby="#D0234D",
        verm="#E63B28",
        rose="#EB5A71",
        magenta="#E666A6",
        blush="#F3A3BC",
        coral="#F69B7A",
        gold="#FAA826",
        sky="#F8EAB0",
        mint="#C0E0CB",
        teal="#1F92B1",
        deep="#0E3C61",
        aqua="#8DD2DA",
    ).items()
}
# Presentation backdrop — soft cream, same paper token used across IR work.
PAPER = (0xFC, 0xF6, 0xDE)
# Near-black AMOLED, with a hint of night so the palette is present.
AMOLED = (0x06, 0x05, 0x14)
# Dark metal for the bezel (graphite, not a new brand color).
METAL_0 = (0x10, 0x10, 0x14)
METAL_1 = (0x2A, 0x2C, 0x32)
METAL_2 = (0x5A, 0x5C, 0x64)
METAL_HI = (0xC8, 0xCA, 0xD0)
METAL_DK = (0x07, 0x07, 0x0A)

FONT_INTER = Path(
    "/usr/share/fonts/truetype/sand-box/google/Inter/Inter-VariableFont_opsz,wght.ttf"
)
LOGO_PINTAIL = Path(__file__).resolve().parents[2] / "longboard-v3.2" / "assets" / "longboard-board-v2-1024.png"

OUT_DIR = Path(__file__).resolve().parent
OUT_PRES = OUT_DIR / "longboard-pixel-watch-5.png"
OUT_FACE = OUT_DIR / "longboard-watchface-450.png"

# Example reading — in range, gently rising. Arrow must match the curve.
TIME_TEXT = "10:24"
GLUCOSE = 112
UNIT = "mg/dL"
# Hours ago → mg/dL. Last ~3 hours, ending at 112 on a gentle rise.
CURVE = [
    (3.00, 165),
    (2.50, 176),
    (2.10, 160),
    (1.65, 132),
    (1.20, 108),
    (0.80, 94),
    (0.42, 82),
    (0.20, 94),
    (0.00, 112),
]
Y_MIN, Y_MAX = 50, 220
BAND_LO, BAND_HI = 70, 180


def inter(size: int, weight: int = 700) -> ImageFont.FreeTypeFont:
    size = max(1, int(round(size)))
    f = ImageFont.truetype(str(FONT_INTER), size)
    # Optical size axis maxes at 32; use the display end for large type.
    opsz = 32 if size >= 32 else max(14, min(32, size))
    weight = max(100, min(900, int(weight)))
    f.set_variation_by_axes([opsz, weight])
    return f


def rgba(rgb, a=255):
    return (int(rgb[0]), int(rgb[1]), int(rgb[2]), int(a))


def lerp(a, b, t):
    t = 0.0 if t < 0 else 1.0 if t > 1 else t
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(len(a)))


def lerp_rgb(a, b, t):
    return lerp(a[:3], b[:3], t)


def glucose_color(mgdl: float):
    """River color: ruby if low, teal→aqua in range, gold/coral if high.

    Piecewise-linear and continuous at the 70 and 180 boundaries, so the
    stroke never shows a hard colour step mid-curve.
    """
    if mgdl <= 40:
        return P["ruby"]
    if mgdl < BAND_LO:
        t = (mgdl - 40) / (BAND_LO - 40)
        return lerp_rgb(P["ruby"], P["teal"], t)
    if mgdl > BAND_HI:
        t = min(1.0, (mgdl - BAND_HI) / 70.0)
        return lerp_rgb(P["gold"], P["coral"], t)
    # 70 → teal, midpoint → aqua, 180 → gold-tinted aqua
    t = (mgdl - BAND_LO) / (BAND_HI - BAND_LO)
    mid_col = P["aqua"]
    if t <= 0.5:
        return lerp_rgb(P["teal"], mid_col, t / 0.5)
    goldish = lerp_rgb(P["aqua"], P["gold"], 0.70)
    return lerp_rgb(mid_col, goldish, (t - 0.5) / 0.5)


def catmull_rom(pts, n_per=32):
    """Dense polyline through pts (list of (x, y))."""
    if len(pts) < 2:
        return list(pts)
    p = [pts[0]] + list(pts) + [pts[-1]]
    out = []
    for i in range(1, len(p) - 2):
        p0, p1, p2, p3 = p[i - 1], p[i], p[i + 1], p[i + 2]
        steps = n_per if i < len(p) - 3 else n_per + 1
        for s in range(steps):
            t = s / n_per
            t2, t3 = t * t, t * t * t
            x = 0.5 * (
                (2 * p1[0])
                + (-p0[0] + p2[0]) * t
                + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2
                + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3
            )
            y = 0.5 * (
                (2 * p1[1])
                + (-p0[1] + p2[1]) * t
                + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2
                + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3
            )
            out.append((x, y))
    return out


def text_size(draw: ImageDraw.ImageDraw, text: str, font):
    b = draw.textbbox((0, 0), text, font=font)
    return b[2] - b[0], b[3] - b[1]


def draw_centered_text(draw, xy, text, font, fill, anchor="mm"):
    draw.text(xy, text, font=font, fill=fill, anchor=anchor)


# ---------------------------------------------------------------------------
# Face
# ---------------------------------------------------------------------------
def draw_gradient_ring(im: Image.Image, cx, cy, r_outer, r_inner, alpha=110):
    """Faint IR palette ring just inside the display edge."""
    stops = [
        P["teal"],
        P["aqua"],
        P["mint"],
        P["sky"],
        P["gold"],
        P["coral"],
        P["rose"],
        P["magenta"],
        P["plum"],
        P["violet"],
        P["deep"],
        P["teal"],
    ]
    # Paint onto an overlay so we can keep the alpha even.
    overlay = Image.new("RGBA", im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)
    # Many short arcs (as pies) then punch the inner hole.
    steps = 240
    for i in range(steps):
        t0 = i / steps
        t1 = (i + 1) / steps + 0.002
        # Color along the ring
        pos = t0 * (len(stops) - 1)
        k = int(pos)
        frac = pos - k
        col = lerp_rgb(stops[k], stops[min(k + 1, len(stops) - 1)], frac)
        a0 = 360 * t0 - 90
        a1 = 360 * t1 - 90
        # pieslice is slightly oversized so segments meet
        pad = 2
        d.pieslice(
            (cx - r_outer - pad, cy - r_outer - pad, cx + r_outer + pad, cy + r_outer + pad),
            start=a0,
            end=a1,
            fill=rgba(col, alpha),
        )
    # Punch inner hole
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).ellipse(
        (cx - r_inner, cy - r_inner, cx + r_inner, cy + r_inner), fill=255
    )
    # Where mask is 255 (inner), clear the overlay
    arr = np.array(overlay)
    m = np.array(mask)
    arr[..., 3] = np.where(m == 255, 0, arr[..., 3])
    overlay = Image.fromarray(arr, "RGBA")
    # Soften the ring slightly
    overlay = overlay.filter(ImageFilter.GaussianBlur(radius=SS * 0.6))
    return Image.alpha_composite(im, overlay)


def draw_arrow(draw, origin, length, angle_deg, width, color):
    """Filled gentle-rise arrow (chevron + shaft), tip at the far end."""
    ang = math.radians(angle_deg)
    ux, uy = math.cos(ang), math.sin(ang)
    # Perpendicular
    px, py = -uy, ux
    # Tip
    tip = (origin[0] + ux * length, origin[1] + uy * length)
    # Head
    head_len = length * 0.52
    head_w = width * 2.15
    base = (tip[0] - ux * head_len, tip[1] - uy * head_len)
    left = (base[0] + px * head_w, base[1] + py * head_w)
    right = (base[0] - px * head_w, base[1] - py * head_w)
    # Shaft as a rounded rectangle from origin to just into the head
    shaft_end = (tip[0] - ux * head_len * 0.55, tip[1] - uy * head_len * 0.55)
    hw = width * 0.55
    s0 = (origin[0] + px * hw, origin[1] + py * hw)
    s1 = (origin[0] - px * hw, origin[1] - py * hw)
    s2 = (shaft_end[0] - px * hw, shaft_end[1] - py * hw)
    s3 = (shaft_end[0] + px * hw, shaft_end[1] + py * hw)
    draw.polygon([s0, s3, s2, s1], fill=color)
    draw.polygon([tip, left, right], fill=color)
    # Round the tail
    r = hw
    draw.ellipse((origin[0] - r, origin[1] - r, origin[0] + r, origin[1] + r), fill=color)


def draw_curve(im, box, samples):
    """Target band + river line + now-dot. box = (x0,y0,x1,y1) in face px."""
    x0, y0, x1, y1 = box
    w, h = x1 - x0, y1 - y0
    overlay = Image.new("RGBA", im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)

    def to_xy(hours_ago, mgdl):
        # hours_ago: 3 on the left, 0 on the right
        x = x0 + 14 * SS + (1.0 - hours_ago / 3.0) * (w - 28 * SS)
        t = (mgdl - Y_MIN) / (Y_MAX - Y_MIN)
        y = y1 - t * h
        return x, y

    # Soft plot well — opaque-enough deep so the band reads against it
    well = Image.new("RGBA", im.size, (0, 0, 0, 0))
    wd = ImageDraw.Draw(well)
    rad = int(16 * SS)
    wd.rounded_rectangle(box, radius=rad, fill=rgba(P["deep"], 110))
    well = well.filter(ImageFilter.GaussianBlur(radius=SS * 0.35))
    overlay = Image.alpha_composite(overlay, well)

    # Target-range band 70–180 — a clear soft zone, not just two hairlines
    _, y_hi = to_xy(0, BAND_HI)
    _, y_lo = to_xy(0, BAND_LO)
    inset = int(3 * SS)
    fill_only = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ImageDraw.Draw(fill_only).rectangle(
        (x0 + inset, y_hi, x1 - inset, y_lo), fill=rgba(P["teal"], 70)
    )
    ImageDraw.Draw(fill_only).rectangle(
        (x0 + inset, y_hi, x1 - inset, y_lo), fill=rgba(P["mint"], 36)
    )
    fill_only = fill_only.filter(ImageFilter.GaussianBlur(radius=SS * 1.0))
    overlay = Image.alpha_composite(overlay, fill_only)
    rails = Image.new("RGBA", im.size, (0, 0, 0, 0))
    rd = ImageDraw.Draw(rails)
    rail = max(2, int(2.0 * SS))
    rd.rectangle((x0 + inset, y_hi, x1 - inset, y_hi + rail), fill=rgba(P["mint"], 165))
    rd.rectangle((x0 + inset, y_lo - rail, x1 - inset, y_lo), fill=rgba(P["mint"], 165))
    rails = rails.filter(ImageFilter.GaussianBlur(radius=SS * 0.45))
    overlay = Image.alpha_composite(overlay, rails)

    # Map samples to pixels and spline
    pts = [to_xy(t, v) for t, v in samples]
    # Keep a parallel list of glucose for coloring
    dense_t = catmull_rom([(t, v) for t, v in samples], n_per=40)
    dense_xy = [to_xy(t, v) for t, v in dense_t]

    # Soft glow under the river
    glow = Image.new("RGBA", im.size, (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gw = int(12 * SS)
    for i in range(len(dense_xy) - 1):
        col = glucose_color(dense_t[i][1])
        gd.line([dense_xy[i], dense_xy[i + 1]], fill=rgba(col, 100), width=gw)
    glow = glow.filter(ImageFilter.GaussianBlur(radius=SS * 2.4))
    overlay = Image.alpha_composite(overlay, glow)

    # The river line itself — short colored segments + overlapping caps
    # so joints never flash a gap or a hard colour step.
    line = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(line)
    lw = int(8.0 * SS)
    cap_r = lw / 2 + SS * 0.15
    for i in range(len(dense_xy) - 1):
        col = glucose_color(dense_t[i][1])
        xA, yA = dense_xy[i]
        xB, yB = dense_xy[i + 1]
        ld.line([(xA, yA), (xB, yB)], fill=rgba(col, 255), width=lw)
        ld.ellipse((xA - cap_r, yA - cap_r, xA + cap_r, yA + cap_r), fill=rgba(col, 255))
    xE, yE = dense_xy[-1]
    col_e = glucose_color(dense_t[-1][1])
    ld.ellipse((xE - cap_r, yE - cap_r, xE + cap_r, yE + cap_r), fill=rgba(col_e, 255))
    overlay = Image.alpha_composite(overlay, line)

    # Now-dot at the right end
    now = dense_xy[-1]
    now_g = dense_t[-1][1]
    now_c = glucose_color(now_g)
    now_glow = Image.new("RGBA", im.size, (0, 0, 0, 0))
    ng = ImageDraw.Draw(now_glow)
    R = int(11 * SS)
    ng.ellipse((now[0] - R, now[1] - R, now[0] + R, now[1] + R), fill=rgba(now_c, 150))
    now_glow = now_glow.filter(ImageFilter.GaussianBlur(radius=SS * 2.2))
    overlay = Image.alpha_composite(overlay, now_glow)
    dd = ImageDraw.Draw(overlay)
    r1 = int(7.2 * SS)
    r2 = int(4.2 * SS)
    dd.ellipse((now[0] - r1, now[1] - r1, now[0] + r1, now[1] + r1), fill=rgba(P["sky"], 255))
    dd.ellipse((now[0] - r2, now[1] - r2, now[0] + r2, now[1] + r2), fill=rgba(now_c, 255))

    return Image.alpha_composite(im, overlay)


def render_face(px: int = FACE) -> Image.Image:
    """Bare round face at px×px (called at 4x, then downsampled)."""
    N = px  # already at working resolution when called with FACE*SS
    im = Image.new("RGBA", (N, N), rgba(AMOLED, 255))
    d = ImageDraw.Draw(im)
    cx = cy = N / 2
    R = N / 2

    # Soft night radial — AMOLED center, a breath of night toward the rim
    # Drawn as a few concentric washes, then blurred.
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wash)
    for i, (rad, col, a) in enumerate(
        [
            (0.98, P["night"], 90),
            (0.86, P["dusk"], 50),
            (0.62, P["night"], 0),
        ]
    ):
        rr = R * rad
        wd.ellipse((cx - rr, cy - rr, cx + rr, cy + rr), fill=rgba(col, a))
    wash = wash.filter(ImageFilter.GaussianBlur(radius=SS * 8))
    im = Image.alpha_composite(im, wash)

    # Palette ring just inside the rim
    ring_outer = R * 0.985
    ring_inner = R * 0.952
    im = draw_gradient_ring(im, cx, cy, ring_outer, ring_inner, alpha=150)

    d = ImageDraw.Draw(im)

    # ---- typography sizes (designed on a 450 face, scaled) ----
    s = N / FACE
    font_time = inter(58 * s, 700)
    font_num = inter(110 * s, 830)
    font_unit = inter(23 * s, 700)
    font_label = inter(16 * s, 700)

    # Vertical layout, kept well inside the circle.
    # Measured from top of the 450-px face, then scaled.
    # The official pintail is omitted: at this size it reads as a speck,
    # not a mark, so the space goes to the curve and the required label.
    y_time = 60 * s
    y_num = 146 * s
    y_unit = 210 * s
    chart = (68 * s, 242 * s, 382 * s, 368 * s)
    y_label = 400 * s

    # Time
    draw_centered_text(d, (cx, y_time), TIME_TEXT, font_time, rgba(P["sky"], 255), "mm")

    # Trend angle from the last stretch of the curve, so the arrow matches.
    def _trend_angle():
        x0, x1 = 68, 382
        y0, y1 = 242, 368
        w, h = x1 - x0, y1 - y0

        def to_xy(hours_ago, mgdl):
            x = x0 + 14 + (1.0 - hours_ago / 3.0) * (w - 28)
            t = (mgdl - Y_MIN) / (Y_MAX - Y_MIN)
            y = y1 - t * h
            return x, y

        pts = [to_xy(t, v) for t, v in CURVE]
        dense = catmull_rom(pts, n_per=40)
        i0 = max(0, int(len(dense) * 0.88))
        dx = dense[-1][0] - dense[i0][0]
        dy = dense[-1][1] - dense[i0][1]
        return math.degrees(math.atan2(dy, dx))  # screen y grows downward

    arrow_deg = _trend_angle()

    # Hero number + gentle-rise arrow, centered as a group
    num = str(GLUCOSE)
    arrow_gap = 16 * s
    arrow_len = 46 * s
    arrow_w = 7.6 * s
    nb = d.textbbox((0, 0), num, font=font_num, anchor="lt")
    num_w = nb[2] - nb[0]
    group_w = num_w + arrow_gap + arrow_len
    num_x = cx - group_w / 2 + num_w / 2

    # Soft glow behind the number for AMOLED depth (does not reduce contrast)
    glow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.text((num_x, y_num), num, font=font_num, fill=rgba(P["aqua"], 90), anchor="mm")
    glow = glow.filter(ImageFilter.GaussianBlur(radius=SS * 4.5))
    im = Image.alpha_composite(im, glow)
    d = ImageDraw.Draw(im)
    d.text((num_x, y_num), num, font=font_num, fill=rgba(P["aqua"], 255), anchor="mm")

    # Arrow, same angle as the curve's last stretch, optically mid-aligned
    arrow_origin = (num_x + num_w / 2 + arrow_gap, y_num + 3 * s)
    draw_arrow(d, arrow_origin, arrow_len, arrow_deg, arrow_w, rgba(P["aqua"], 255))

    # Unit under the number (not under the arrow) — sky, not mint, for contrast
    d.text((num_x, y_unit), UNIT, font=font_unit, fill=rgba(P["sky"], 255), anchor="mm")

    # Glucose curve
    im = draw_curve(im, chart, CURVE)
    d = ImageDraw.Draw(im)

    # EXAMPLE DATA — required, small but high-contrast (sky, not gray)
    letterspaced(
        d, (cx, y_label), "EXAMPLE DATA", font_label, rgba(P["sky"], 255), tracking=1.6 * s
    )

    # Punch to a perfect circle (transparent outside)
    mask = Image.new("L", (N, N), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, N - 1, N - 1), fill=255)
    out = im.copy()
    out.putalpha(ImageChops.multiply(out.split()[-1], mask))
    return out


def letterspaced(draw, xy, text, font, fill, tracking, anchor="mm"):
    """Draw text with extra tracking, centered at xy if anchor is mm."""
    widths = []
    for ch in text:
        b = draw.textbbox((0, 0), ch, font=font)
        widths.append(b[2] - b[0])
    total = sum(widths) + tracking * (len(text) - 1)
    if anchor == "mm":
        x = xy[0] - total / 2
        # vertical: use a sample bbox
        bb = draw.textbbox((0, 0), text, font=font, anchor="lt")
        # Use default text anchor lm-ish via fill
        # We'll use anchor='lm' at the baseline group... simpler: anchor mm per letter at mid y
        x_cur = x
        for ch, w in zip(text, widths):
            draw.text((x_cur + w / 2, xy[1]), ch, font=font, fill=fill, anchor="mm")
            x_cur += w + tracking
    else:
        x_cur = xy[0]
        for ch, w in zip(text, widths):
            draw.text((x_cur, xy[1]), ch, font=font, fill=fill, anchor="lm")
            x_cur += w + tracking


# ---------------------------------------------------------------------------
# Watch hardware (Pixel Watch-style frame)
# ---------------------------------------------------------------------------
def metal_disc(size, inner_r, outer_r, light_angle=-55):
    """Dark graphite bezel with a top-left highlight and inner lip."""
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    cx = cy = size / 2
    # Radial metal shading
    ys, xs = np.ogrid[:size, :size]
    dx = (xs - cx) / (outer_r + 1)
    dy = (ys - cy) / (outer_r + 1)
    dist = np.sqrt(dx * dx + dy * dy)
    ang = np.arctan2(dy, dx)  # 0 = right, -pi/2 = up
    # Light from upper-left
    la = math.radians(light_angle)
    lit = np.cos(ang - la)
    # Rim mask
    ring = (dist <= 1.0) & (dist >= inner_r / (outer_r + 1e-6))
    # Base graphite
    # Mix METAL_DK → METAL_2 by lit, plus a brighter outer-edge specular
    t = (lit * 0.5 + 0.5)  # 0..1
    # Extra bright on the thin outer rim facing the light
    rim_outer = np.clip((dist - 0.965) / 0.035, 0, 1)
    rim_inner = np.clip((inner_r / (outer_r + 1e-6) + 0.04 - dist) / 0.04, 0, 1)
    specular = np.clip(lit, 0, 1) ** 6

    rgb = np.zeros((size, size, 4), dtype=np.uint8)
    for i in range(3):
        base = METAL_DK[i] + (METAL_2[i] - METAL_DK[i]) * t
        base = base + (METAL_HI[i] - base) * specular * 0.55
        # inner lip catch
        base = base + (METAL_2[i] * 1.2 - base) * rim_inner * 0.5
        # outer rim
        base = base + (METAL_HI[i] - base) * rim_outer * (0.35 + 0.65 * np.clip(lit, 0, 1) ** 2)
        rgb[..., i] = np.clip(base, 0, 255).astype(np.uint8)
    rgb[..., 3] = np.where(ring, 255, 0).astype(np.uint8)
    im = Image.fromarray(rgb, "RGBA")
    return im


def draw_crown(im, cx, cy, case_r, ss):
    """Knurled crown at 3 o'clock and a flatter button below it.

    Drawn a little larger and lighter than the black bezel so the hardware
    reads at presentation size, instead of disappearing into the case.
    """
    # --- Crown ---
    stem_len = 9 * ss
    head_w = 22 * ss
    head_h = 38 * ss
    crown_cx = cx + case_r + stem_len + head_w * 0.38
    crown_cy = cy - 4 * ss

    stem_box = (
        cx + case_r - 3 * ss,
        crown_cy - 6.5 * ss,
        cx + case_r + stem_len + 3 * ss,
        crown_cy + 6.5 * ss,
    )
    head_box = (
        crown_cx - head_w / 2,
        crown_cy - head_h / 2,
        crown_cx + head_w / 2,
        crown_cy + head_h / 2,
    )

    # Shadow under the crown (fully on its own layer, then composited)
    sh = Image.new("RGBA", im.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(sh)
    sd.rounded_rectangle(
        (head_box[0] + 1 * ss, head_box[1] + 2 * ss, head_box[2] + 2 * ss, head_box[3] + 3 * ss),
        radius=head_w * 0.45,
        fill=(0, 0, 0, 110),
    )
    sh = sh.filter(ImageFilter.GaussianBlur(radius=ss * 1.6))
    im.alpha_composite(sh, (0, 0))

    d = ImageDraw.Draw(im)
    # Stem
    d.rounded_rectangle(stem_box, radius=2 * ss, fill=rgba(METAL_1, 255))
    d.line(
        (stem_box[0] + 1 * ss, stem_box[1] + 1 * ss, stem_box[2] - 1 * ss, stem_box[1] + 1 * ss),
        fill=rgba(METAL_HI, 140),
        width=max(1, int(0.9 * ss)),
    )
    # Head body — mid graphite, lighter than the bezel
    d.rounded_rectangle(head_box, radius=head_w * 0.46, fill=rgba(METAL_2, 255))
    # Inner fill slightly darker so knurling can catch the light
    inset_box = (
        head_box[0] + 1.4 * ss,
        head_box[1] + 1.4 * ss,
        head_box[2] - 1.4 * ss,
        head_box[3] - 1.4 * ss,
    )
    d.rounded_rectangle(inset_box, radius=head_w * 0.40, fill=rgba(METAL_1, 255))

    # Knurling: vertical grooves across the cylinder
    n_grooves = 11
    x0, y0, x1, y1 = head_box
    inset = 2.6 * ss
    for i in range(n_grooves):
        t = (i + 0.5) / n_grooves
        x = x0 + inset + t * (x1 - x0 - 2 * inset)
        # Alternate highlight and shadow ridges
        if i % 2 == 0:
            d.line((x, y0 + 4 * ss, x, y1 - 4 * ss), fill=rgba(METAL_HI, 200), width=max(1, int(1.0 * ss)))
        else:
            d.line((x, y0 + 4 * ss, x, y1 - 4 * ss), fill=rgba(METAL_DK, 220), width=max(1, int(1.0 * ss)))

    # Convex end cap (the face you see from the right)
    cap_rx = head_w * 0.22
    cap_ry = head_h * 0.42
    cap_x = x1 - 1.6 * ss
    d.ellipse(
        (cap_x - cap_rx, crown_cy - cap_ry, cap_x + cap_rx, crown_cy + cap_ry),
        fill=rgba(METAL_2, 255),
    )
    d.ellipse(
        (
            cap_x - cap_rx * 0.45,
            crown_cy - cap_ry * 0.62,
            cap_x + cap_rx * 0.55,
            crown_cy - cap_ry * 0.02,
        ),
        fill=rgba(METAL_HI, 190),
    )
    # Top rim highlight
    d.arc(head_box, start=200, end=340, fill=rgba(METAL_HI, 210), width=max(1, int(1.6 * ss)))

    # --- Side button, below the crown, flatter and shorter ---
    btn_cy = cy + 44 * ss
    btn_w = 12 * ss
    btn_h = 24 * ss
    btn_cx = cx + case_r + 6.5 * ss
    btn_box = (btn_cx - btn_w / 2, btn_cy - btn_h / 2, btn_cx + btn_w / 2, btn_cy + btn_h / 2)
    d.rounded_rectangle(btn_box, radius=btn_w * 0.46, fill=rgba(METAL_1, 255))
    d.rounded_rectangle(
        btn_box, radius=btn_w * 0.46, outline=rgba(METAL_2, 230), width=max(1, int(1.1 * ss))
    )
    d.arc(btn_box, start=200, end=330, fill=rgba(METAL_HI, 180), width=max(1, int(1.2 * ss)))
    return im


def draw_band(im, cx, cy, case_r, ss):
    """Short dark sport-band stubs, tucked behind the case.

    A wide rounded-rect slides under the circular case; the case is
    drawn later and covers the middle. All fills are opaque — Pillow's
    Draw overwrites alpha, so a translucent highlight would punch a
    hole through to the cream backdrop.
    """
    case_od = case_r * 2
    band_w = case_od * 0.50
    stub_len = 92 * ss
    corner = 28 * ss
    # Quiet, almost-black rubber with a hint of night
    band_col = (0x18, 0x16, 0x22)
    band_edge = (0x0C, 0x0B, 0x12)
    band_catch = (0x2A, 0x28, 0x36)

    band = Image.new("RGBA", im.size, (0, 0, 0, 0))
    bd = ImageDraw.Draw(band)

    x0 = cx - band_w / 2
    x1 = cx + band_w / 2
    top = cy - case_r - stub_len
    bot = cy + case_r + stub_len
    bd.rounded_rectangle((x0, top, x1, bot), radius=corner, fill=rgba(band_col, 255))

    # Thin opaque edge
    bd.rounded_rectangle(
        (x0, top, x1, bot),
        radius=corner,
        outline=rgba(band_edge, 255),
        width=max(1, int(1.5 * ss)),
    )

    # A short catch-light on the far edges of each stub — suggests a curve
    # without a large central rib that reads as a hole or a sensor.
    bd.line(
        (x0 + corner, top + 2.4 * ss, x1 - corner, top + 2.4 * ss),
        fill=rgba(band_catch, 255),
        width=max(1, int(1.5 * ss)),
    )
    bd.line(
        (x0 + corner, bot - 2.4 * ss, x1 - corner, bot - 2.4 * ss),
        fill=rgba(band_edge, 255),
        width=max(1, int(1.2 * ss)),
    )
    return Image.alpha_composite(im, band)


def draw_dome_glass(im, cx, cy, r, ss):
    """Domed-glass specular: a soft upper-left sheen and a tight crescent."""
    glass = Image.new("RGBA", im.size, (0, 0, 0, 0))
    size = im.size[0]
    ys, xs = np.ogrid[:size, :size]
    dx = (xs - cx) / r
    dy = (ys - cy) / r
    dist = np.sqrt(dx * dx + dy * dy)
    inside = dist <= 1.0

    # Soft sheen, offset toward upper-left
    hx, hy = -0.32, -0.42
    hd = np.sqrt((dx - hx) ** 2 + (dy - hy) ** 2)
    sheen = np.clip(1.0 - hd / 0.85, 0, 1) ** 1.6

    # Tight crescent near the rim at ~11 o'clock
    rim = np.clip(1.0 - np.abs(dist - 0.90) / 0.08, 0, 1)
    ang = np.arctan2(dy, dx)
    # window around 220–300 deg (upper left)
    # arctan2: -pi..pi, up-left is ~ -2.2 to -2.8
    window = np.clip(np.cos(ang - math.radians(-130)), 0, 1) ** 3

    rgba_arr = np.zeros((size, size, 4), dtype=np.uint8)
    # White/sky sheen, kept modest so type stays readable
    a = np.zeros((size, size), dtype=np.float32)
    a += sheen * 16
    a += rim * window * 110
    # Very faint lower-right bounce
    bounce = np.clip(np.cos(ang - math.radians(50)), 0, 1) ** 4 * np.clip(1 - abs(dist - 0.93) / 0.06, 0, 1)
    a += bounce * 22
    a = np.where(inside, a, 0)
    rgba_arr[..., 0] = 255
    rgba_arr[..., 1] = 255
    rgba_arr[..., 2] = 252
    rgba_arr[..., 3] = np.clip(a, 0, 255).astype(np.uint8)
    glass = Image.fromarray(rgba_arr, "RGBA")
    # Slight blur to the soft sheen only — the array already composites both.
    # Blur the whole glass a touch so the crescent isn't aliased.
    glass = glass.filter(ImageFilter.GaussianBlur(radius=ss * 0.7))
    # Re-clip to the circle after blur
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)
    g = np.array(glass)
    m = np.array(mask)
    g[..., 3] = (g[..., 3].astype(np.uint16) * m / 255).astype(np.uint8)
    glass = Image.fromarray(g, "RGBA")
    return Image.alpha_composite(im, glass)


def render_presentation(face_hi: Image.Image) -> Image.Image:
    """1080 presentation, drawn at 4x."""
    N = PRES * SS
    ss = SS
    # Soft cream backdrop with a quiet radial warmth
    im = Image.new("RGBA", (N, N), rgba(PAPER, 255))
    wash = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    wd = ImageDraw.Draw(wash)
    # A large, very soft night/sky bloom behind the watch — keeps the palette present
    cx = cy = N / 2
    # Shift case slightly left so the crown is balanced in the square
    case_cx = cx - 8 * ss
    case_cy = cy + 4 * ss
    wd.ellipse(
        (case_cx - 900 * ss / 4, case_cy - 900 * ss / 4, case_cx + 900 * ss / 4, case_cy + 900 * ss / 4),
        fill=rgba(P["sky"], 50),
    )
    wd.ellipse(
        (case_cx - 420 * ss, case_cy - 420 * ss, case_cx + 420 * ss, case_cy + 420 * ss),
        fill=rgba(P["mint"], 28),
    )
    wash = wash.filter(ImageFilter.GaussianBlur(radius=80 * ss / 4 * 2))
    im = Image.alpha_composite(im, wash)

    # Watch scale: case outer diameter ~720 at 1x
    case_od = 720 * ss
    case_r = case_od / 2
    bezel = 26 * ss
    glass_r = case_r - bezel
    # A 1px (1x) recess between bezel and face
    face_r = glass_r - 1.2 * ss

    # Soft ground shadow, tight to the case and short band stubs
    shadow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.ellipse(
        (
            case_cx - case_r * 0.92,
            case_cy - case_r * 0.92,
            case_cx + case_r * 0.92,
            case_cy + case_r * 1.06,
        ),
        fill=(28, 25, 81, 50),
    )
    # Slim shadows under the stubs
    stub_w = case_r * 0.62
    sd.rounded_rectangle(
        (
            case_cx - stub_w,
            case_cy - case_r - 96 * ss,
            case_cx + stub_w,
            case_cy - case_r + 10 * ss,
        ),
        radius=stub_w * 0.5,
        fill=(28, 25, 81, 36),
    )
    sd.rounded_rectangle(
        (
            case_cx - stub_w,
            case_cy + case_r - 10 * ss,
            case_cx + stub_w,
            case_cy + case_r + 96 * ss,
        ),
        radius=stub_w * 0.5,
        fill=(28, 25, 81, 36),
    )
    shadow = shadow.filter(ImageFilter.GaussianBlur(radius=18 * ss))
    im = Image.alpha_composite(im, shadow)

    # Band behind the case
    im = draw_band(im, case_cx, case_cy, case_r, ss)

    # Case disc (solid back, so the band is covered)
    back = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(back).ellipse(
        (case_cx - case_r, case_cy - case_r, case_cx + case_r, case_cy + case_r),
        fill=rgba(METAL_DK, 255),
    )
    im = Image.alpha_composite(im, back)

    # Bezel
    bezel_im = metal_disc(N, inner_r=glass_r, outer_r=case_r, light_angle=-55)
    # metal_disc was drawn centered on the square; we need it centered on the case.
    # Rebuild at the right offset by pasting a smaller disc.
    # Easier: render a tight bezel image and paste.
    bezel_size = int(case_od) + 2
    bezel_local = metal_disc(bezel_size, inner_r=glass_r, outer_r=case_r, light_angle=-55)
    bx = int(case_cx - bezel_size / 2)
    by = int(case_cy - bezel_size / 2)
    im.alpha_composite(bezel_local, (bx, by))

    # Face, scaled to the glass opening
    face_px = int(face_r * 2)
    face = face_hi.resize((face_px, face_px), Image.LANCZOS)
    fx = int(case_cx - face_px / 2)
    fy = int(case_cy - face_px / 2)
    im.alpha_composite(face, (fx, fy))

    # Hairline recess around the glass
    d = ImageDraw.Draw(im)
    d.ellipse(
        (case_cx - glass_r, case_cy - glass_r, case_cx + glass_r, case_cy + glass_r),
        outline=rgba(METAL_DK, 255),
        width=max(1, int(1.2 * ss)),
    )

    # Domed glass over the display
    im = draw_dome_glass(im, case_cx, case_cy, glass_r, ss)

    # Crown and button (after glass, they sit on the case edge)
    im = draw_crown(im, case_cx, case_cy, case_r, ss)

    # A last, very thin bright arc on the upper-left outer bezel (machined edge)
    d = ImageDraw.Draw(im)
    d.arc(
        (case_cx - case_r, case_cy - case_r, case_cx + case_r, case_cy + case_r),
        start=200,
        end=310,
        fill=rgba(METAL_HI, 140),
        width=max(1, int(1.6 * ss)),
    )

    return im


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    # Face at 4x, then LANCZOS down to 450
    face_hi = render_face(FACE * SS)
    face = face_hi.resize((FACE, FACE), Image.LANCZOS)
    face.save(OUT_FACE)

    # Presentation at 4x, then LANCZOS down to 1080
    # Pass the hi-res face so the watch display stays sharp
    pres_hi = render_presentation(face_hi)
    pres = pres_hi.resize((PRES, PRES), Image.LANCZOS).convert("RGB")
    pres.save(OUT_PRES, quality=95)

    print(f"wrote {OUT_FACE} {face.size} {face.mode}")
    print(f"wrote {OUT_PRES} {pres.size} {pres.mode}")


if __name__ == "__main__":
    main()
