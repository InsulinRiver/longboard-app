#!/usr/bin/env python3
"""Glucose colour and tie-dye, matching the Longboard Android app.

Number colours for the watch face art.
  glasses/TieDyeConfig.kt, TieDyeMath.kt
  glasses/GlassesEngine.kt L155-182
  ui/OverviewScreen.kt L429-450, L552-558
  ui/theme/LongboardColors.kt plotStrokeColor L255-262
  ui/Theme.kt AapsGreen / AapsLow L56-60

The number gate does not include an urgent-low cutoff. Urgent-low is only
used when a caller asks for it (the extra example state).
"""
from __future__ import annotations

import math
from typing import Iterable, Optional, Sequence

import numpy as np
from PIL import Image

# --- number (phone hero, OverviewScreen.kt L553-558 / Theme.kt) ---
IN_RANGE = (0x3E, 0xE8, 0xC8)   # AapsGreen = Teal
LOW = (0xFF, 0x6B, 0x6B)        # AapsLow, exact on active and AOD
HIGH = (0xF8, 0xEA, 0xB0)       # Pale Sky
STALE = HIGH                    # Pale Sky
# Urgent-low is opt-in only (no cutoff in the gate). Ruby digits on a
# white capsule so the number stands out. Constants are below, after the chart tokens.

# --- chart (plotStrokeColor, LongboardColors.kt L255-262) ---
RUBY = (0xD0, 0x23, 0x4D)
ROSE = (0xEB, 0x5A, 0x71)
RIVER_TEAL = (0x1F, 0x92, 0xB1)
AMBER_GOLD = (0xFA, 0xA8, 0x26)
DEEP_RIVER = (0x0E, 0x3C, 0x61)

# --- urgent-low pill (opt-in; no cutoff). Sizes are face px on the 450-px face. ---
PILL_RUBY = RUBY                 # #D0234D, the digits
PILL_BG = (255, 255, 255)        # #FFFFFF, the capsule fill
PILL_DIGITS = PILL_RUBY          # ruby numbers on white
PILL_PAD_X = 6.0                 # horizontal pad from the number ink box
PILL_PAD_Y = 5.0                 # vertical pad from the number ink box
PILL_OUTLINE_PX = 1.8            # active: night #1C1951 outline around the fill
PILL_AOD_STROKE_PX = 2.5         # AOD outline-capsule fallback
PILL_AOD_DIGIT_KEYLINE_PX = 1.5  # AOD outline mode: white keyline on ruby digits
PILL_AOD_DIM = 0.85              # chosen AOD: solid white is 15.08% lit; dim the rest x0.85
PILL_AOD_MODE = "fill-dim"       # official AOD treatment; no cutoff in the gate
# Corner radius is half the pill height (a stadium / capsule).

# --- tie-dye (TieDyeConfig.kt) ---
TIEDYE_ANGLE_DEG = 110.0
TIEDYE_MIN_MGDL = 75
TIEDYE_MAX_MGDL = 105
TIEDYE_STOPS = [  # (rgb, at_percent)
    ((0x8D, 0xD2, 0xDA), 10.0),
    ((0xC0, 0xE0, 0xCB), 30.0),
    ((0xF8, 0xEA, 0xB0), 50.0),
    ((0xFA, 0xA8, 0x26), 70.0),
    ((0xF3, 0xA3, 0xBC), 90.0),
]
TIEDYE_TRENDS = {
    "DoubleUp", "SingleUp", "FortyFiveUp", "Flat", "FortyFiveDown",
}

# Night, for contrast notes
NIGHT = (0x1C, 0x19, 0x51)


def plot_stroke_color(mgdl: float) -> tuple:
    """Exact app chart stroke. Note: 180 itself is AmberGold (`< 180`),
    while the number gate treats 180 as in-range (`> 180` is HIGH)."""
    if mgdl < 54.0:
        return RUBY
    if mgdl < 70.0:
        return ROSE
    if mgdl < 180.0:
        return RIVER_TEAL
    return AMBER_GOLD


def parse_number(text: Optional[str]) -> Optional[float]:
    if not text:
        return None
    s = str(text).strip().replace(",", "")
    if not s or s == "---" or s in {"LOW", "HIGH"}:
        return None
    try:
        return float(s)
    except ValueError:
        return None


def number_kind(text, trend=None, stale=False, dashed=False, urgent_low=False) -> str:
    """Gate order matches GlassesEngine.colorOf: LOW <70, HIGH >180, then
    tie-dye, else in-range. `urgent_low` is an explicit opt-in only."""
    if dashed or text in (None, "---"):
        return "neutral"
    if stale:
        return "stale"
    if urgent_low:
        return "urgent-low"
    if text in ("LOW",):
        return "low"
    if text in ("HIGH",):
        return "high"
    value = parse_number(text)
    if value is None:
        return "neutral"
    if value < 70.0:
        return "low"
    if value > 180.0:
        return "high"
    if (
        trend in TIEDYE_TRENDS
        and TIEDYE_MIN_MGDL <= value <= TIEDYE_MAX_MGDL
    ):
        return "tiedye"
    return "in-range"


def solid_color(kind: str, aod: bool = False) -> Optional[tuple]:
    """Solid fill for a kind. None means tie-dye (a gradient). Neutral is
    left to the caller (sky / cream). AOD uses the same hexes: all of
    these already clear 7:1 on black except we keep LOW exact (7.57)."""
    return {
        "in-range": IN_RANGE,
        "low": LOW,
        "high": HIGH,
        "stale": STALE,
        "urgent-low": PILL_RUBY,    # digits (and the arrow); renderer draws the white capsule
        "tiedye": None,
        "neutral": None,
    }.get(kind)


# ---------------------------------------------------------------------------
# tie-dye: linear RGB, holds end colours outside the first/last stops
# ---------------------------------------------------------------------------
def _lin_ch(c: int) -> float:
    s = (c & 255) / 255.0
    return s / 12.92 if s <= 0.04045 else ((s + 0.055) / 1.055) ** 2.4


def _srgb_ch(v: float) -> int:
    x = min(1.0, max(0.0, v))
    s = 12.92 * x if x <= 0.0031308 else 1.055 * (x ** (1.0 / 2.4)) - 0.055
    return int(round(255.0 * s))


def _mix(left, right, u: float):
    u = min(1.0, max(0.0, u))
    return tuple(
        _srgb_ch(_lin_ch(a) * (1.0 - u) + _lin_ch(b) * u)
        for a, b in zip(left, right)
    )


def tiedye_color_at(t: float) -> tuple:
    """t in [0, 1] along the gradient. Mirrors TieDyeMath.colorAt."""
    pct = min(1.0, max(0.0, t)) * 100.0
    stops = TIEDYE_STOPS
    if pct <= stops[0][1]:
        return stops[0][0]
    if pct >= stops[-1][1]:
        return stops[-1][0]
    for i in range(len(stops) - 1):
        lo, hi = stops[i], stops[i + 1]
        if pct <= hi[1]:
            u = (pct - lo[1]) / (hi[1] - lo[1])
            return _mix(lo[0], hi[0], u)
    return stops[-1][0]


# 1024-entry LUT, same size as TieDyeMath
_LUT = np.array([tiedye_color_at(i / 1023.0) for i in range(1024)], dtype=np.uint8)


def tiedye_t_field(w: int, h: int, bbox) -> np.ndarray:
    """t at every pixel of a (h, w) field. bbox is (minx, miny, maxx, maxy)
    in the same coordinate system (inclusive ink box, as TieDyeMath)."""
    minx, miny, maxx, maxy = bbox
    rad = math.radians(TIEDYE_ANGLE_DEG)
    dx, dy = math.sin(rad), -math.cos(rad)
    cx, cy = (minx + maxx) / 2.0, (miny + maxy) / 2.0
    half = abs((maxx - minx) / 2.0 * dx) + abs((maxy - miny) / 2.0 * dy)
    yy, xx = np.mgrid[0:h, 0:w]
    if half == 0:
        return np.full((h, w), 0.5, dtype=np.float64)
    return ((xx - cx) * dx + (yy - cy) * dy) / (2.0 * half) + 0.5


def paint_tiedye(im: Image.Image, bbox, mask: Optional[Image.Image] = None) -> Image.Image:
    """Recolour opaque (or masked) pixels of `im` with the tie-dye gradient
    referenced to `bbox` (inclusive, same pixel space as `im`)."""
    arr = np.array(im)
    h, w = arr.shape[0], arr.shape[1]
    if mask is not None:
        m = np.array(mask if mask.mode == "L" else mask.split()[-1]) > 16
    else:
        m = arr[..., 3] > 16 if arr.ndim == 3 and arr.shape[2] == 4 else np.ones((h, w), bool)
    t = tiedye_t_field(w, h, bbox)
    slot = (np.clip(t, 0.0, 1.0) * 1023.0).astype(np.int32).clip(0, 1023)
    cols = _LUT[slot]
    out = arr.copy()
    if out.ndim == 3 and out.shape[2] == 4:
        out[m, :3] = cols[m]
    else:
        out[m] = cols[m]
    return Image.fromarray(out)


def ink_bbox_of(im: Image.Image, pad: int = 0):
    """Inclusive ink bbox of a (possibly RGBA) image, or None."""
    a = im.split()[-1] if im.mode == "RGBA" else im.convert("L")
    b = a.getbbox()
    if not b:
        return None
    # getbbox is [minx, miny, maxx_exclusive, maxy_exclusive]
    return (b[0] - pad, b[1] - pad, b[2] - 1 + pad, b[3] - 1 + pad)
