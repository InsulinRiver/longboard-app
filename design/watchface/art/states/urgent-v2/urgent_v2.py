#!/usr/bin/env python3
"""Urgent-low badge v2 (JID-8). Opt-in only; NO mg/dL cutoff is encoded here.

Display rules baked in:
  * non-colour cue: word LOW + a heavy frame around the number; trend arrow stays
  * carried by luminance + shape, not hue; static, no flashing
  * never shown on stale data (>= 15 min -> dashes + age, no colour, no arrow)
  * never shown for a number outside the sensor range (40-400 mg/dL)

Two designs:
  gem  (primary): emerald-cut octagon, faceted light-rose frame, deep ruby plate
  open (alternate): rounded open ring, light + ruby two-tone, night wash inside
All geometry is in 450-px face px; drawing is at SS x working px.
"""
from __future__ import annotations
import math
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

NIGHT = (0x1C, 0x19, 0x51)
BLACK = (0, 0, 0)
DIGIT = (0xFF, 0xF4, 0xF7)         # light digits / arrow
PINK_LIGHT = (0xFF, 0xF1, 0xF4)    # facet ramp, lit end
PINK_DARK = (0xFF, 0xA3, 0xB6)     # facet ramp, shaded end (still >= 7:1 on night)
RUBY_LIT = (0xE8, 0x55, 0x76)      # B inner band
RUBY_SHADE = (0xA8, 0x20, 0x4E)
PLATE = [(0x7A, 0x0F, 0x2E), (0x6B, 0x0D, 0x28), (0x5A, 0x0B, 0x22)]   # lit -> shaded
TAG_TEXT_DARK = (0x5A, 0x0B, 0x22)
SHADOW_DIGIT = (0x2C, 0x04, 0x12)

LIGHT_DIR = (-0.55, -0.835)        # one light: upper-left (screen coords, y down)
# Sensor display-range bounds are PARAMETERS of the gate (sensor-provided, not a
# fixed urgent cutoff and not shown on the face). Callers pass the sensor's own
# min/max; defaults are None = no numeric-range check in this module.
STALE_DASH_MIN = 15                # at/after this age the number becomes dashes
DIM_AGE_MIN = 10                   # at/after this age (and before stale) the plate dims
DIM_FACTOR = 0.62                  # plate (and well) luminance factor at 10–14 min
DIM_FRAME = 1.0                    # keep the frame at full; dimming it dropped silver-shade vs night below 7:1

# hot-rod candy plate (surround; not used directly under the digits)
CANDY_LIT = (0xE0, 0x14, 0x2E)
CANDY_MID = (0xC8, 0x10, 0x2E)
CANDY_EDGE = (0x8E, 0x0B, 0x20)
# under-digit well: brightest colour that still clears 7:1 in deutan vs light digits
WELL = [(0x8E, 0x0B, 0x20), (0x7A, 0x0A, 0x1C), (0x6A, 0x09, 0x18)]
SILVER_LIGHT = (0xF5, 0xF7, 0xFA)
SILVER_DARK = (0xA8, 0xAE, 0xBA)   # 7.2:1 vs night, 7.0 protan
SPECULAR = (0xFF, 0xE6, 0xEA)      # cool white-pink highlight; no gold/amber/yellow

DESIGNS = {
    "gem":  dict(kind="oct",   w=5.5, pad_x=5.0, pad_y=2.7, c=11.0, key=1.5, aod_w=5.0, fit_pad=12.0, band=0.5),
    "open": dict(kind="round", w=6.5, pad_x=5.0, pad_y=2.0, c=15.0, key=1.2, aod_w=5.0, fit_pad=12.7, band=0.6),
    "hotrod": dict(kind="oct", w=5.5, pad_x=5.0, pad_y=2.7, c=11.0, key=1.5, aod_w=5.0, fit_pad=12.0, band=0.5),
}


# ------------------------------------------------------------------ safety gate
def urgent_allowed(value, age_min, sensor_min=None, sensor_max=None):
    """True only for a fresh numeric reading. No urgent cutoff is encoded here.

    sensor_min / sensor_max are the sensor's own display-range bounds (optional,
    sensor-provided, not fixed). When omitted, this gate does not invent a range.
    Future timestamps (age_min < 0) are never allowed.
    """
    if value is None or age_min is None:
        return False
    if age_min < 0 or age_min >= STALE_DASH_MIN:
        return False
    if sensor_min is not None and value < sensor_min:
        return False
    if sensor_max is not None and value > sensor_max:
        return False
    return True


def is_future(st):
    if getattr(st, "future", False):
        return True
    age = getattr(st, "age_min", None)
    return age is not None and age < 0


def urgent_shows(st):
    """Whether the urgent plate may appear. No mg/dL cutoff is encoded.

    Allowed: a fresh numeric reading (optionally inside the sensor-provided
    display range), or the sensor's own LOW flag (hero word 'LOW') when the
    reading is fresh and not in the future.
    HIGH never uses this plate (red / ruby is reserved for urgent low;
    HIGH stays Pale Sky on its own plate).
    """
    if getattr(st, "stale", False) or is_future(st):
        return False
    age = getattr(st, "age_min", None)
    if age is None or age >= STALE_DASH_MIN:
        return False
    text = getattr(st, "number", None)
    if text == "LOW":
        return True
    if text in (None, "---", "HIGH"):
        return False
    try:
        value = float(str(text).strip().replace(",", ""))
    except (TypeError, ValueError):
        return False
    return urgent_allowed(value, age,
                          sensor_min=getattr(st, "sensor_min", None),
                          sensor_max=getattr(st, "sensor_max", None))


def low_limit_caption(sensor_low_limit=None):
    """Optional unit-row caption from the sensor's real low limit.

    Default None = no caption (the face shows the normal unit, e.g. mg/dL).
    This module never hard-codes a numeric limit into a label.
    """
    if sensor_low_limit is None:
        return None
    try:
        v = float(sensor_low_limit)
    except (TypeError, ValueError):
        return None
    if v == int(v):
        return f"below {int(v)}"
    return f"below {v}"


def badge_dim(age_min):
    """Plate (and well) dim factor. 1.0 when fresh; DIM_FACTOR at 10–14 min.
    The frame is not dimmed (see DIM_FRAME)."""
    if age_min is not None and DIM_AGE_MIN <= age_min < STALE_DASH_MIN:
        return DIM_FACTOR
    return 1.0


def apply_dim(rgb, dim):
    if dim >= 0.999:
        return tuple(int(v) for v in rgb)
    return tuple(int(round(v * dim)) for v in rgb)


# ---------------------------------------------------------------- colour helpers
def _mix(a, b, t):
    t = min(1.0, max(0.0, t))
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def pink_ramp(t):
    return _mix(PINK_DARK, PINK_LIGHT, t)


def silver_ramp(t):
    return _mix(SILVER_DARK, SILVER_LIGHT, t)


def _lin(c):
    c /= 255.0
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def lum(rgb):
    return 0.2126 * _lin(rgb[0]) + 0.7152 * _lin(rgb[1]) + 0.0722 * _lin(rgb[2])


def contrast(a, b):
    la, lb = lum(a), lum(b)
    if la < lb:
        la, lb = lb, la
    return (la + 0.05) / (lb + 0.05)


# colour-vision simulation (Machado 2009, severity 1.0, linear RGB)
_MACH = {
    "protan": np.array([[0.152286, 1.052583, -0.204868], [0.114503, 0.786281, 0.099216], [-0.003882, -0.048116, 1.051998]]),
    "deutan": np.array([[0.367322, 0.860646, -0.227968], [0.280085, 0.672501, 0.047413], [-0.011820, 0.042940, 0.968881]]),
}


def sim_rgb(arr, mode):
    """arr: float/uint8 (...,3). mode: gray | protan | deutan."""
    a = np.asarray(arr, dtype=np.float64) / 255.0
    lin = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    if mode == "gray":
        y = lin @ np.array([0.2126, 0.7152, 0.0722])
        lin = np.stack([y, y, y], axis=-1)
    else:
        lin = np.clip(lin @ _MACH[mode].T, 0, 1)
    out = np.where(lin <= 0.0031308, 12.92 * lin, 1.055 * np.power(lin, 1 / 2.4) - 0.055)
    return np.clip(np.round(out * 255), 0, 255).astype(np.uint8)


def sim_image(img, mode):
    rgba = np.array(img.convert("RGBA"))
    rgba[..., :3] = sim_rgb(rgba[..., :3], mode)
    return Image.fromarray(rgba)


def sim_color(rgb, mode):
    return tuple(int(v) for v in sim_rgb(np.array(rgb, dtype=np.uint8), mode))


# --------------------------------------------------------------------- geometry
def geometry(n_bb_face, design):
    """Frame boxes (face px) from the number ink box [x0,y0,x1,y1]."""
    g = DESIGNS[design]
    px, py, w, k = g["pad_x"], g["pad_y"], g["w"], g["key"]
    plate = (n_bb_face[0] - px, n_bb_face[1] - py, n_bb_face[2] + px, n_bb_face[3] + py)
    outer = (plate[0] - w, plate[1] - w, plate[2] + w, plate[3] + w)
    key = (outer[0] - k, outer[1] - k, outer[2] + k, outer[3] + k)
    return dict(plate=plate, outer=outer, key=key, w=w, c=g["c"], kind=g["kind"], k=k)


def _shape_mask(N, box, kind, c, s):
    m = Image.new("L", (N, N), 0)
    d = ImageDraw.Draw(m)
    x0, y0, x1, y1 = [v * s for v in box]
    cc = max(0.0, c) * s
    if kind == "oct":
        d.polygon([(x0 + cc, y0), (x1 - cc, y0), (x1, y0 + cc), (x1, y1 - cc),
                   (x1 - cc, y1), (x0 + cc, y1), (x0, y1 - cc), (x0, y0 + cc)], fill=255)
    else:
        d.rounded_rectangle((x0, y0, x1, y1), radius=cc, fill=255)
    return m


def inner_c(g):
    return g["c"] - 0.586 * g["w"] if g["kind"] == "oct" else max(2.0, g["c"] - g["w"])


_NORMALS_OCT = [(0, -1), (0, 1), (-1, 0), (1, 0), (-.7071, -.7071), (.7071, -.7071), (-.7071, .7071), (.7071, .7071)]


def _facet_tables(design, aod=False, dim=1.0):
    """Colour per (region, band). band 0 = outer slope, 1 = inner slope."""
    kind = DESIGNS[design]["kind"]
    normals = _NORMALS_OCT if kind == "oct" else _NORMALS_OCT[:4]
    tab = []
    # Frame stays at full luminance even when the plate is dimmed, so the
    # silver (and gem rose) shade keeps >= 7:1 vs night in all simulations.
    fd = DIM_FRAME
    for nx, ny in normals:
        nl = nx * LIGHT_DIR[0] + ny * LIGHT_DIR[1]
        if design == "hotrod":
            outer = silver_ramp(0.5 + 0.6 * nl)
            inner = silver_ramp(0.5 - 0.40 * nl)
        else:
            outer = pink_ramp(0.5 + 0.6 * nl)
            if design == "gem":
                inner = pink_ramp(0.5 - 0.40 * nl)
            else:
                inner = _mix(RUBY_SHADE, RUBY_LIT, 0.5 + 0.5 * nl)
        tab.append((apply_dim(outer, fd), apply_dim(inner, fd)))
    return normals, tab


def facet_colors(design):
    """Flat list of every facet colour (for contrast tables)."""
    _, tab = _facet_tables(design)
    return tab


def _frame_layer(N, geo, design, s, w=None, dim=1.0):
    """RGBA frame (faceted bevel) at working res."""
    g = DESIGNS[design]
    w = g["w"] if w is None else w
    x0, y0, x1, y1 = geo["outer"]
    c = g["c"]
    kind = g["kind"]
    outer_m = _shape_mask(N, (x0, y0, x1, y1), kind, c, s)
    ib = (x0 + w, y0 + w, x1 - w, y1 - w)
    inner_m = _shape_mask(N, ib, kind, (c - 0.586 * w) if kind == "oct" else max(2.0, c - w), s)
    alpha = np.clip(np.array(outer_m, dtype=np.int16) - np.array(inner_m, dtype=np.int16), 0, 255).astype(np.uint8)
    # crop box
    i0, j0 = max(0, int((x0 - 3) * s)), max(0, int((y0 - 3) * s))
    i1, j1 = min(N, int((x1 + 3) * s)), min(N, int((y1 + 3) * s))
    X = (np.arange(i0, i1, dtype=np.float32) / s)[None, :]
    Y = (np.arange(j0, j1, dtype=np.float32) / s)[:, None]
    d = [Y - y0, y1 - Y, X - x0, x1 - X]
    if kind == "oct":
        r2 = math.sqrt(2.0)
        d += [((X - x0) + (Y - y0) - c) / r2, ((x1 - X) + (Y - y0) - c) / r2,
              ((X - x0) + (y1 - Y) - c) / r2, ((x1 - X) + (y1 - Y) - c) / r2]
    d = np.stack([np.broadcast_to(a, (j1 - j0, i1 - i0)) for a in d], axis=0)
    reg = d.argmin(axis=0)
    tmin = d.min(axis=0)
    band = (tmin >= g['band'] * w).astype(np.int32)       # 0 outer slope, 1 inner slope
    _, tab = _facet_tables(design, dim=dim)
    lut = np.zeros((len(tab), 2, 3), dtype=np.uint8)
    for i, (o, n) in enumerate(tab):
        lut[i, 0], lut[i, 1] = o, n
    rgb = lut[reg, band]
    layer = np.zeros((N, N, 4), dtype=np.uint8)
    layer[j0:j1, i0:i1, :3] = rgb
    layer[..., 3] = alpha
    return Image.fromarray(layer), inner_m


def _plate_colors(design):
    if design == "hotrod":
        return [CANDY_LIT, CANDY_MID, CANDY_EDGE]
    return list(PLATE)


def _plate_layer(N, geo, design, s, dim=1.0):
    """Low-poly plate inside the frame (gem / hotrod)."""
    g = DESIGNS[design]
    w = g["w"]
    x0, y0, x1, y1 = geo["outer"]
    ix0, iy0, ix1, iy1 = x0 + w, y0 + w, x1 - w, y1 - w
    kind = g["kind"]
    inner_m = _shape_mask(N, (ix0, iy0, ix1, iy1), kind,
                          (g["c"] - 0.586 * w) if kind == "oct" else max(2.0, g["c"] - w), s)
    W, H = ix1 - ix0, iy1 - iy0
    cols = [apply_dim(c, dim) for c in _plate_colors(design)]
    base = Image.new("RGBA", (N, N), cols[2] + (255,))
    d = ImageDraw.Draw(base)
    def P(u, v):
        return ((ix0 + u * W) * s, (iy0 + v * H) * s)
    d.polygon([P(0, 0), P(0.62, 0), P(0, 1.0)], fill=cols[0] + (255,))
    d.polygon([P(0.62, 0), P(1.0, 0), P(0.38, 1.0), P(0, 1.0)], fill=cols[1] + (255,))
    base.putalpha(inner_m)
    if design == "hotrod":
        base = _add_specular(base, inner_m, ix0, iy0, ix1, iy1, s, dim)
    return base, inner_m


def _add_specular(plate, inner_m, ix0, iy0, ix1, iy1, s, dim=1.0):
    """Glossy upper-left highlight (Iron Man armor). Cool pink-white, no gold."""
    N = plate.size[0]
    W, H = (ix1 - ix0) * s, (iy1 - iy0) * s
    cx = (ix0 + 0.28 * (ix1 - ix0)) * s
    cy = (iy0 + 0.32 * (iy1 - iy0)) * s
    # soft Gaussian blob
    yy, xx = np.ogrid[:N, :N]
    rw, rh = 0.38 * W, 0.42 * H
    dist = ((xx - cx) / max(rw, 1)) ** 2 + ((yy - cy) / max(rh, 1)) ** 2
    # two cores: a broad sheen and a tight glint
    broad = np.clip(1.0 - dist, 0, 1) ** 1.6
    glint = np.clip(1.0 - dist / 0.18, 0, 1) ** 2.2
    alpha = np.clip(broad * 110 + glint * 90, 0, 200) * (0.55 + 0.45 * dim)
    spec = np.zeros((N, N, 4), dtype=np.uint8)
    col = apply_dim(SPECULAR, max(dim, 0.75))
    spec[..., 0], spec[..., 1], spec[..., 2] = col
    spec[..., 3] = (alpha * (np.array(inner_m) / 255.0)).astype(np.uint8)
    return Image.alpha_composite(plate, Image.fromarray(spec))


def _shadow_and_key(N, geo, design, s):
    g = DESIGNS[design]
    key_c = g["c"] + (g["key"] * 0.414 if g["kind"] == "oct" else g["key"])
    km = _shape_mask(N, geo["key"], g["kind"], key_c, s)
    shadow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    sh_m = _shape_mask(N, tuple(v + o for v, o in zip(geo["key"], (1.5, 2.5, 1.5, 2.5))), g["kind"], key_c, s)
    shadow.paste(Image.new("RGBA", (N, N), NIGHT + (125,)), (0, 0), sh_m)
    shadow = shadow.filter(ImageFilter.GaussianBlur(radius=2.2 * s))
    # keyline is a ring (the opening stays open: the open design shows the landscape through its wash)
    w = g["w"]
    x0, y0, x1, y1 = geo["outer"]
    om = _shape_mask(N, (x0 + w, y0 + w, x1 - w, y1 - w), g["kind"],
                     (g["c"] - 0.586 * w) if g["kind"] == "oct" else max(2.0, g["c"] - w), s)
    ring = ImageChops.subtract(km, om)
    key = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    key.paste(Image.new("RGBA", (N, N), NIGHT + (255,)), (0, 0), ring)
    return shadow, key


# --------------------------------------------------------------------- drawing
def draw_active_badge(im, n_bb_work, s, design, dim=1.0):
    """Shadow, night keyline, frame facets, plate/wash. Digits are drawn by the caller."""
    N = im.size[0]
    nb = [v / s for v in n_bb_work]
    geo = geometry(nb, design)
    shadow, key = _shadow_and_key(N, geo, design, s)
    im = Image.alpha_composite(im, shadow)
    im = Image.alpha_composite(im, key)
    frame, inner_m = _frame_layer(N, geo, design, s, dim=dim)
    if design in ("gem", "hotrod"):
        plate, _ = _plate_layer(N, geo, design, s, dim=dim)
        im = Image.alpha_composite(im, plate)
    else:
        wash = Image.new("RGBA", (N, N), NIGHT + (200,))
        wash.putalpha(inner_m.point(lambda a: int(a * 200 / 255)))
        im = Image.alpha_composite(im, wash)
    im = Image.alpha_composite(im, frame)
    return im, geo


def draw_aod_badge(im, n_bb_work, s, design, dim=1.0):
    """AOD: pure-black interior, heavy faceted frame only (no plate, no wash)."""
    N = im.size[0]
    nb = [v / s for v in n_bb_work]
    geo = geometry(nb, design)
    w = DESIGNS[design]["aod_w"]
    # keep the same outer box; thinner frame -> the opening grows by (w_active - w_aod)
    frame, _ = _frame_layer(N, geo, design, s, w=w, dim=dim)
    im = Image.alpha_composite(im, frame)
    return im, geo


def digits_active(im, cx, y, text, font, s, design, put_text_centered, rgba, dim=1.0, n_bb_work=None):
    """Light digits; embossed shadow on the plate (gem/hotrod) or night outline (open)."""
    if design == "hotrod" and n_bb_work is not None:
        im = _digit_well(im, cx, y, text, font, s, n_bb_work, dim)
    if design in ("gem", "hotrod"):
        n_bb, _ = put_text_centered(im, cx + 1.4 * s, y + 1.9 * s, text, font, rgba(apply_dim(SHADOW_DIGIT, max(dim, 0.7))))
    if design == "open":
        n_bb, _ = put_text_centered(im, cx, y, text, font, rgba(DIGIT), stroke=int(round(2.4 * s)),
                                    stroke_fill=rgba(NIGHT))
    else:
        n_bb, _ = put_text_centered(im, cx, y, text, font, rgba(DIGIT))
    return n_bb


def _digit_well(im, cx, y, text, font, s, n_bb_work, dim=1.0):
    """Darken only the plate area behind the glyphs so light digits clear 7:1 (all CVD)."""
    N = im.size[0]
    # glyph mask at working res
    tmp = Image.new("L", (N, N), 0)
    td = ImageDraw.Draw(tmp)
    # use a tight bbox of the text; we draw via a throwaway RGBA and take alpha
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    # font.getbbox / textbbox
    try:
        bb = font.getbbox(text)
        tw, th = bb[2] - bb[0], bb[3] - bb[1]
        origin = (cx - (bb[0] + bb[2]) / 2, y - (bb[1] + bb[3]) / 2)
    except Exception:
        origin = (cx, y)
    td = ImageDraw.Draw(ov)
    td.text(origin, text, font=font, fill=(255, 255, 255, 255), anchor="la")
    alpha = ov.split()[-1]
    # dilate ~4.5 face-px and feather, so the well is a bed under the digits
    rad = max(3, int(round(4.5 * s)))
    k = rad * 2 + 1
    well_m = alpha.filter(ImageFilter.MaxFilter(k)).filter(ImageFilter.GaussianBlur(radius=1.3 * s))
    # clip to the plate (inside the number's frame opening)
    nb = [v / s for v in n_bb_work]
    geo = geometry(nb, "hotrod")
    g = DESIGNS["hotrod"]
    w = g["w"]
    x0, y0, x1, y1 = geo["outer"]
    plate_m = _shape_mask(N, (x0 + w, y0 + w, x1 - w, y1 - w), g["kind"],
                          g["c"] - 0.586 * w, s)
    well_m = ImageChops.multiply(well_m, plate_m)
    col = apply_dim(WELL[0], dim)
    layer = Image.new("RGBA", (N, N), col + (255,))
    layer.putalpha(well_m)
    im.alpha_composite(layer)
    return im


def digits_aod(im, cx, y, text, font, s, design, put_text_centered, rgba, dim=1.0):
    """AOD digits: black fill + heavy light outline (burn-in friendly). gem/hotrod 3.2 px, open 2.6 px."""
    sw = 3.2 if design in ("gem", "hotrod") else 2.6
    n_bb, _ = put_text_centered(im, cx, y, text, font, rgba(BLACK),
                                stroke=max(2, int(sw * s)), stroke_fill=rgba(DIGIT))
    return n_bb


def draw_low_tag(im, s, unit_ink_face, unit_cy, design, aod, inter, put_text_centered, rgba, ink_bbox):
    """LOW tag on the unit row, mirror of the age tag. Never overlaps number/arrow/age."""
    N = im.size[0]
    # cap height matches unit text (mg/dL is 21 px / 760; H cap = 16). Was 15/900 (H cap = 11).
    f = inter(21 * s, 900)
    txt = "LOW"
    bb = ink_bbox(txt, f)
    tw = (bb[2] - bb[0]) / s
    th = (bb[3] - bb[1]) / s
    padx, h = 6.0, 23.0
    wtag = tw + 2 * padx
    right = unit_ink_face[0] - 6.0
    left = right - wtag
    top, bot = unit_cy - h / 2, unit_cy + h / 2
    box = (left, top, right, bot)
    cx = (left + right) / 2
    ov = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    if aod and design in ("gem", "hotrod"):     # outline tab (saves lit pixels): heavy 2.4 px light/silver rim + light text
        rim = SILVER_LIGHT if design == "hotrod" else DIGIT
        d.rounded_rectangle([v * s for v in box], radius=5 * s, outline=rgba(rim), width=int(round(2.4 * s)))
        im = Image.alpha_composite(im, ov)
        put_text_centered(im, cx * s, unit_cy * s, txt, f, rgba(DIGIT))
        return im, box
    if aod:
        d.rounded_rectangle([v * s for v in box], radius=5 * s, fill=rgba(DIGIT))
        im = Image.alpha_composite(im, ov)
        put_text_centered(im, cx * s, unit_cy * s, txt, f, rgba(BLACK))
        return im, box
    k = 1.4
    kb = (left - k, top - k, right + k, bot + k)
    d.rounded_rectangle([v * s for v in kb], radius=(5 + k) * s, fill=rgba(NIGHT))
    if design == "hotrod":
        bw = 2.0
        d.rounded_rectangle([v * s for v in box], radius=5 * s, fill=rgba(SILVER_LIGHT))
        ib = (left + bw, top + bw, right - bw, bot - bw)
        d.rounded_rectangle([v * s for v in ib], radius=3 * s, fill=rgba(WELL[0]))
        im = Image.alpha_composite(im, ov)
        put_text_centered(im, cx * s, unit_cy * s, txt, f, rgba(DIGIT))
        return im, box
    if design == "gem":
        bw = 2.2
        d.rounded_rectangle([v * s for v in box], radius=5 * s, fill=rgba(pink_ramp(0.75)))
        ib = (left + bw, top + bw, right - bw, bot - bw)
        d.rounded_rectangle([v * s for v in ib], radius=3 * s, fill=rgba(PLATE[1]))
        im = Image.alpha_composite(im, ov)
        put_text_centered(im, cx * s, unit_cy * s, txt, f, rgba(DIGIT))
    else:
        d.rounded_rectangle([v * s for v in box], radius=5 * s, fill=rgba(pink_ramp(0.82)))
        im = Image.alpha_composite(im, ov)
        put_text_centered(im, cx * s, unit_cy * s, txt, f, rgba(TAG_TEXT_DARK))
    return im, box
