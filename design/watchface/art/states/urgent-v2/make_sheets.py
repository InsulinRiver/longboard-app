#!/usr/bin/env python3
"""Side-by-side sheets: active | AOD | stale + CVD strip + context + numbers (EXAMPLE DATA)."""
import sys, json
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent.parent)); sys.path.insert(0, str(HERE.parent))
from PIL import Image, ImageDraw
import lib_urgent as L
import render_urgent as R
from render_watchface import inter

CREAM = (0xFC, 0xF6, 0xDE); INK = (28, 25, 81); RUBY = (168, 32, 78)
rep = json.load(open(HERE / "urgent-v2-report.json"))

def flat(p, bg=CREAM):
    im = Image.open(p).convert("RGBA"); b = Image.new("RGBA", im.size, bg + (255,)); b.alpha_composite(im); return b.convert("RGB")

def hero(st, box=(110, 60, 340, 195)):
    im, _ = L.render_active(st); return L.down(im).convert("RGB").crop(box)

def lines(d, x, y, items, f, fill=INK, gap=6):
    for s in items:
        d.text((x, y), s, font=f, fill=fill, anchor="la"); y += f.size + gap
    return y

def sheet(design, role, title):
    W, H = 1800, 1670
    S = Image.new("RGB", (W, H), CREAM); d = ImageDraw.Draw(S)
    fT, fH, fB, fS = inter(34, 800), inter(24, 800), inter(21, 600), inter(18, 600)
    d.text((30, 18), f"Urgent-low v2 \u2014 {role}: {title}", font=inter(30, 800), fill=INK, anchor="la")
    d.rounded_rectangle((W - 420, 14, W - 24, 58), 10, fill=INK)
    d.text((W - 222, 36), "EXAMPLE DATA \u00b7 45 mg/dL \u00b7 cutoff TBD", font=inter(19, 800), fill=(255, 244, 247), anchor="mm")
    y0 = 84
    for i, (f, lab) in enumerate([(f"{design}-urgent-active-450.png", "Active (45, 2 min old)"),
                                  (f"{design}-urgent-aod-450.png", "Always-on (AOD)"),
                                  (f"{design}-stale-active-450.png", "Stale (15 min): dashes + age, no color, no arrow")]):
        S.paste(flat(HERE / f), (30 + i * 470, y0 + 34))
        d.text((30 + i * 470, y0), lab, font=fH if i < 2 else fB, fill=INK, anchor="la")
    # right panel row A: lit share + contrast key numbers
    m = rep[design]; x = 30 + 3 * 470 + 10
    xk = 30 + 1260 + 30
    if design == "gem":
        items = [f"digits vs plate  {m['digits_vs_plate']['min']}\u2013{m['digits_vs_plate']['max']} : 1",
                 f"frame vs night  {m['frame_vs_night']['min']}\u2013{m['frame_vs_night']['max']} : 1",
                 f"frame vs plate  {m['frame_vs_plate']['min']}\u2013{m['frame_vs_plate']['max']} : 1",
                 f"frame vs black (AOD)  {m['frame_vs_black_AOD']['min']}\u2013{m['frame_vs_black_AOD']['max']}",
                 f"LOW text vs tab  {m['low_tag']['text_vs_tag_plate']} : 1",
                 f"min vs night in sims: gray {m['frame_vs_night_sim']['gray']['frame_min_vs_night']} / protan {m['frame_vs_night_sim']['protan']['frame_min_vs_night']} / deutan {m['frame_vs_night_sim']['deutan']['frame_min_vs_night']}",
                 f"digits/plate sims: {m['digits_vs_plate_sim']['gray']} / {m['digits_vs_plate_sim']['protan']} / {m['digits_vs_plate_sim']['deutan']}"]
    else:
        items = [f"digits vs window  {m['rendered']['digits_vs_window_background']['median_px']} : 1",
                 f"digits vs night stroke  {m['digits_vs_night_stroke']} : 1",
                 f"light band vs night  {m['light_outer_band_vs_night']['min']}\u2013{m['light_outer_band_vs_night']['max']} : 1",
                 f"light band vs black (AOD)  {m['light_outer_band_vs_black_AOD']['min']}\u2013{m['light_outer_band_vs_black_AOD']['max']}",
                 "ruby inner band (decorative) 2.4\u20134.4 : 1",
                 f"LOW text vs tab  {m['low_tag']['text_vs_tag']} : 1",
                 f"light band min in sims: gray {m['frame_vs_night_sim']['gray']['frame_min_vs_night']} / protan {m['frame_vs_night_sim']['protan']['frame_min_vs_night']} / deutan {m['frame_vs_night_sim']['deutan']['frame_min_vs_night']}"]
    yy = y0 + 40
    d.text((x, y0), "Always-on lit share", font=fH, fill=INK, anchor="la")
    d.text((x, yy), f"{m['aod_lit_percent']}%", font=inter(44, 800), fill=RUBY, anchor="la")
    d.text((x, yy + 56), "cap 15%  (under)", font=fS, fill=INK, anchor="la")
    d.text((x, yy + 82), f"stale AOD {m['stale']['aod_lit_percent']}%", font=fS, fill=INK, anchor="la")
    d.text((x, yy + 108), f"mean value {m['aod_mean_value_percent']}%", font=fS, fill=INK, anchor="la")
    # row B: CVD strip
    yb = y0 + 34 + 450 + 30
    d.text((30, yb), "Grayscale \u00b7 protan \u00b7 deutan (Machado 2009, severity 1.0)  \u2014  top: active, bottom: always-on", font=fH, fill=INK, anchor="la")
    strip = flat(HERE / f"{design}-cvd-strip.png").convert("RGB")
    S.paste(strip, (30, yb + 36))
    # row B right: safety + rules
    x2 = 30 + 1260 + 30
    d.text((x2, yb), "Rules shown", font=fH, fill=INK, anchor="la")
    lines(d, x2, yb + 40, [
        "\u2022 LOW word + heavy frame = non-color cue",
        "\u2022 digits & arrow unchanged in size/position",
        "\u2022 static: no flash, no pulse",
        "\u2022 never on stale data: at 15 min \u2192",
        "   dashes + age, no color, no arrow",
        "\u2022 never outside sensor range (40\u2013400)",
        "\u2022 opt-in only; NO mg/dL cutoff encoded",
        "\u2022 no amber/orange/yellow/green hues",
        "\u2022 unit row + age tag drop 5 px; arrow",
        "   sits ~12 px right (chip gap "
        f"{m['layout']['arrow_clearance_px']['chip']} px)"], fS, gap=8)
    yk = yb + 40 + 10 * 26 + 24
    d.text((x2, yk), "Key contrast numbers", font=fH, fill=INK, anchor="la")
    lines(d, x2, yk + 38, items, inter(16, 600), gap=7)
    # row C: context
    yc = yb + 36 + 672 + 24
    d.text((30, yc), "Context \u2014 same hero crop at 2x: in-range tie-dye 98  |  low #FF6B6B 58  |  urgent 45", font=fH, fill=INK, anchor="la")
    crops = [hero(L.State(number="98")), hero(L.State(number="58")), hero(R.urgent_state(design))]
    for i, c in enumerate(crops):
        c2 = c.resize((c.width * 2, c.height * 2), Image.LANCZOS)
        S.paste(c2, (30 + i * 470, yc + 36))
    out = HERE / f"{design}-sheet.png"; S.save(out); print(out, S.size)

sheet("gem", "PRIMARY", "Gem plate (faceted frame + ruby plate)")
sheet("open", "ALTERNATE", "Open window (ring + night wash)")
