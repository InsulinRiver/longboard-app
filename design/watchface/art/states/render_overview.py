#!/usr/bin/env python3
"""states-overview.png: every state at a glance, active + AOD side by side."""
import sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from PIL import Image, ImageDraw, ImageFilter
import lib_states as L
from lib_states import P
from render_watchface import inter
from render_watchface_v2 import ink_bbox

PAPER = (0xFC, 0xF6, 0xDE)
NIGHT = P["night"]
ORDER = [
    ("normal", "Normal (v8 / AOD v5): 98 Flat, tie-dye — EXAMPLE DATA"),
    ("in-range-132", "In-range 132, solid #3EE8C8"),
    ("in-range-98-down", "98 SingleDown: plain in-range green, not tie-dye"),
    ("no-data", "No data"),
    ("stale", "Stale: Pale Sky number, no arrow, 12 min"),
    ("stale-replaced", "Stale: value replaced + age"),
    ("phone-disconnected", "Phone disconnected"),
    ("warmup", "Sensor warmup + progress ring"),
    ("low-word", "LOW (below 40), #FF6B6B exact"),
    ("high-word", "HIGH (above 400), Pale Sky"),
    ("low-58", "Low number 58, #FF6B6B exact"),
    ("urgent-low-example", "Urgent low, ruby on white (example; cutoff TBD)"),
    ("high-250", "High number 250, Pale Sky"),
    ("high-450", "High number 450, Pale Sky, up to 500"),
    ("window-dip-40", "Dip to 40: ruby chevrons at bottom"),
    ("window-peak-250", "Peak at 250: gold chevrons at top"),
    ("large-font", "Large system font (98 Flat, tie-dye)"),
    ("axis-12h-1224", "12-hour axis at 12:24"),
    ("axis-24h-1324", "24-hour axis at 13:24"),
]


def face(key, mode):
    if key == "normal":
        a, _ = (L.render_active(L.State()) if mode == "active" else L.render_aod(L.State()))
        return L.down(a)
    return Image.open(HERE / f"{key}-{mode}-450.png").convert("RGBA")


def tile(img, T):
    im = img.resize((T, T), Image.LANCZOS)
    pad = 10
    out = Image.new("RGBA", (T + 2 * pad, T + 2 * pad), (0, 0, 0, 0))
    sh = Image.new("RGBA", out.size, (0, 0, 0, 0))
    ImageDraw.Draw(sh).ellipse((pad + 2, pad + 6, pad + T + 2, pad + T + 6), fill=(28, 25, 81, 70))
    out = Image.alpha_composite(out, sh.filter(ImageFilter.GaussianBlur(5)))
    out.alpha_composite(im, (pad, pad))
    return out


def main():
    T = 262
    cols_pairs = 3
    pad = 10
    cell_w = 2 * (T + 2 * pad) + 20
    cell_h = T + 2 * pad + 44
    rows = (len(ORDER) + cols_pairs - 1) // cols_pairs
    m = 40
    head = 90
    W = m * 2 + cols_pairs * cell_w + (cols_pairs - 1) * 24
    H = head + m + rows * cell_h + (rows - 1) * 10
    sheet = Image.new("RGBA", (W, H), PAPER + (255,))
    d = ImageDraw.Draw(sheet)
    d.text((m, 26), "Longboard watch face: all states", font=inter(36, 780), fill=NIGHT)
    d.text((m, 70), "Left: active. Right: always-on. All faces are EXAMPLE DATA.", font=inter(18, 560), fill=(70, 62, 120))
    f = inter(21, 720)
    f_s = inter(15, 600)
    for i, (key, label) in enumerate(ORDER):
        r, c = divmod(i, cols_pairs)
        x = m + c * (cell_w + 24)
        y = head + r * (cell_h + 10)
        sheet.alpha_composite(tile(face(key, "active"), T), (x, y))
        sheet.alpha_composite(tile(face(key, "aod"), T), (x + T + 2 * pad + 20, y))
        bb = ink_bbox(label, f)
        d.text((x + cell_w / 2 - (bb[0] + bb[2]) / 2, y + T + 2 * pad + 4), label, font=f, fill=NIGHT, anchor="la")
    sheet.convert("RGB").save(HERE / "states-overview.png")
    print("overview", sheet.size)


if __name__ == "__main__":
    main()
