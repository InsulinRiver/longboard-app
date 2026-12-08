#!/usr/bin/env python3
"""Nightscout trend-arrow family in the v6 arrow style: separate transparent PNGs
(active aqua + night keyline, AOD thin outline) and one contact sheet.

Each PNG is 384x384 = a 96x96 face-px box at 4x. The arrow is optically centred
(alpha bbox centred). Scale by 0.25 for 1:1 face px.
"""
import sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import json
from PIL import Image, ImageDraw
import lib_states as L
from lib_states import P, S
from render_watchface import inter, rgba
from render_watchface_v2 import ink_bbox

OUT = HERE / "arrows"
OUT.mkdir(exist_ok=True)
DIRS = ["DoubleUp", "SingleUp", "FortyFiveUp", "Flat", "FortyFiveDown", "SingleDown", "DoubleDown", "NONE"]
SYMBOL = {"DoubleUp": "double up", "SingleUp": "up", "FortyFiveUp": "45 up", "Flat": "flat",
          "FortyFiveDown": "45 down", "SingleDown": "down", "DoubleDown": "double down", "NONE": "no direction"}
BOX = 96 * S


def sprite(direction, style):
    im = Image.new("RGBA", (BOX, BOX), (0, 0, 0, 0))
    mid = (BOX / 2 / S, BOX / 2 / S)
    if style == "active":
        im = L.draw_active_dir(im, mid, direction, S, col=L.NUM_IN_RANGE)
    else:
        im = L.draw_aod_dir(im, (BOX / 2, BOX / 2), direction, S, rgba(L.NUM_IN_RANGE))
    bb = im.getbbox()
    cx, cy = (bb[0] + bb[2]) / 2, (bb[1] + bb[3]) / 2
    out = Image.new("RGBA", (BOX, BOX), (0, 0, 0, 0))
    crop = im.crop(bb)
    out.paste(crop, (int(round(BOX / 2 - crop.width / 2)), int(round(BOX / 2 - crop.height / 2))))
    return out, [round(v / S, 1) for v in out.getbbox()]


def main():
    sprites = {}
    meta = {}
    for dn in DIRS:
        for style in ("active", "aod"):
            im, bbox = sprite(dn, style)
            im.save(OUT / f"arrow-{dn}-{style}.png")
            sprites[(dn, style)] = im
            meta[f"{dn}-{style}"] = {"file": f"arrow-{dn}-{style}.png", "size_px": [BOX, BOX], "ink_bbox_face_px": bbox,
                                     "screen_angle_deg": L.DIRECTION_ANGLE[dn]}
    (OUT / "arrows-manifest.json").write_text(json.dumps(meta, indent=1))

    # contact sheet
    T = 192                       # tile (arrow shown at 2x face px)
    cap = 44
    m = 28
    W = m * 2 + 8 * T
    H = m * 2 + 52 + 2 * (T + cap) + 20
    sheet = Image.new("RGB", (W, H), (0xFC, 0xF6, 0xDE))
    d = ImageDraw.Draw(sheet)
    f_t = inter(26, 700)
    f_c = inter(17, 650)
    d.text((m, m - 4), "Nightscout trend arrows, in-range #3EE8C8", font=f_t, fill=P["night"])
    rows = [("active", (28, 25, 81), "Active: in-range teal #3EE8C8 + night keyline, on night"),
            ("aod", (0, 0, 0), "Always on: thin outline on black")]
    y = m + 44
    for style, bg, title in rows:
        d.text((m, y), title, font=f_c, fill=P["night"])
        y += 26
        for i, dn in enumerate(DIRS):
            x = m + i * T
            d.rounded_rectangle((x + 4, y, x + T - 4, y + T - 4), radius=14, fill=bg)
            sp = sprites[(dn, style)].resize((T - 8, T - 8), Image.LANCZOS)
            sheet.paste(sp, (x + 4, y), sp)
            bb = ink_bbox(dn, f_c)
            d.text((x + T / 2 - (bb[0] + bb[2]) / 2, y + T + 2), dn, font=f_c, fill=P["night"])
        y += T + cap - 6
    sheet.save(OUT / "arrows-contact-sheet.png")
    print("wrote", OUT)


if __name__ == "__main__":
    main()
