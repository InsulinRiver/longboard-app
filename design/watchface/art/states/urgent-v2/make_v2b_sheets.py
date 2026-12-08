#!/usr/bin/env python3
"""gem-v2b-sheet, hotrod-sheet, and hotrod-vs-gem side-by-side."""
import sys, json
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent.parent)); sys.path.insert(0, str(HERE.parent))
from PIL import Image, ImageDraw
from render_watchface import inter

CREAM = (0xFC, 0xF6, 0xDE); INK = (28, 25, 81); RUBY = (168, 32, 78)
HOT = HERE / "hotrod"

def flat(p, bg=CREAM):
    im = Image.open(p).convert("RGBA")
    b = Image.new("RGBA", im.size, bg + (255,))
    b.alpha_composite(im)
    return b.convert("RGB")

def sheet_v2b():
    W, H = 1860, 1780
    S = Image.new("RGB", (W, H), CREAM); d = ImageDraw.Draw(S)
    fT, fH, fB, fS = inter(30, 800), inter(22, 800), inter(20, 600), inter(17, 600)
    d.text((30, 16), "Urgent-low v2b — Gem plate  ·  LOW-flag and 10-min dim", font=fT, fill=INK, anchor="la")
    d.rounded_rectangle((W - 430, 12, W - 22, 56), 10, fill=INK)
    d.text((W - 226, 34), "EXAMPLE DATA  ·  cutoff TBD", font=inter(18, 800), fill=(255, 244, 247), anchor="mm")
    y0 = 80
    faces = [
        (HERE / "gem-lowflag-active-450.png", "LOW-flag active  (sensor LOW)"),
        (HERE / "gem-lowflag-aod-450.png", "LOW-flag always-on  (14.76% lit)"),
        (HERE / "gem-10min-active-450.png", "10-min dimmed  (plate × 0.62, age shows)"),
    ]
    for i, (f, lab) in enumerate(faces):
        d.text((30 + i * 470, y0), lab, font=fH if i < 2 else fB, fill=INK, anchor="la")
        S.paste(flat(f), (30 + i * 470, y0 + 32))
    # lit / rules column
    x = 30 + 3 * 470 + 8
    d.text((x, y0), "Always-on lit share", font=fH, fill=INK, anchor="la")
    d.text((x, y0 + 40), "LOW-flag  14.76%", font=inter(28, 800), fill=RUBY, anchor="la")
    lines = [
        "numeric 45   14.25%",
        "10-min dim   14.29%",
        "stale dashes 11.21%",
        "cap 15%  (all under)",
        "",
        "LOW chip cap height 16 px",
        "matches unit H cap 16 px",
        "(was 11 px at 15/900)",
        "",
        "Arrow hidden on LOW-flag",
        "(same as existing low-word)",
        "",
        "HIGH-flag not in this plate",
        "(existing HIGH-word stays",
        "Pale Sky, no ruby plate)",
    ]
    y = y0 + 86
    for s in lines:
        d.text((x, y), s, font=fS, fill=INK, anchor="la"); y += 24
    # CVD
    yb = y0 + 32 + 450 + 28
    d.text((30, yb), "Grayscale · protan · deutan  —  LOW-flag  (top: active, bottom: always-on)", font=fH, fill=INK, anchor="la")
    strip = flat(HERE / "gem-lowflag-cvd-strip.png")
    sw, sh = 1240, int(strip.size[1] * 1240 / strip.size[0])
    strip = strip.resize((sw, sh), Image.LANCZOS)
    S.paste(strip, (30, yb + 32))
    x2 = 30 + sw + 24
    d.text((x2, yb), "Rules shown", font=fH, fill=INK, anchor="la")
    rules = [
        "• word LOW in the gem frame,",
        "  never a number outside the",
        "  sensor range (bounds come",
        "  from the sensor, not fixed)",
        "• 10 min: plate dims, age shows",
        "• 15 min: dashes, no colour, no arrow",
        "  (unchanged; pixel-identical)",
        "• future timestamp: plate never",
        "  appears (tested, age_min = −3)",
        "• opt-in only; no mg/dL cutoff",
        "• frame-to-time gap 1.5 px on the",
        "  LOW-flag (tight; disclosed)",
        "• unit row still dropped 5 px",
    ]
    y = yb + 38
    for s in rules:
        d.text((x2, y), s, font=inter(16, 600), fill=INK, anchor="la"); y += 24
    # context row: 10-min AOD + stale + numeric
    yc = yb + 32 + sh + 20
    d.text((30, yc), "Also: 10-min always-on  ·  stale (15 min dashes)  ·  numeric 45 (enlarged LOW chip)", font=fH, fill=INK, anchor="la")
    for i, f in enumerate([HERE / "gem-10min-aod-450.png", HERE / "gem-stale-active-450.png", HERE / "gem-urgent-active-450.png"]):
        # scale down a bit to fit
        im = flat(f).resize((300, 300), Image.LANCZOS)
        S.paste(im, (30 + i * 320, yc + 32))
    out = HERE / "gem-v2b-sheet.png"
    S.save(out); print(out, S.size)

def sheet_hotrod():
    W, H = 1860, 1780
    S = Image.new("RGB", (W, H), CREAM); d = ImageDraw.Draw(S)
    fT, fH, fB, fS = inter(30, 800), inter(22, 800), inter(20, 600), inter(17, 600)
    d.text((30, 16), "Urgent-low v2b — Hot-rod gem  ·  candy red + silver frame", font=fT, fill=INK, anchor="la")
    d.rounded_rectangle((W - 430, 12, W - 22, 56), 10, fill=INK)
    d.text((W - 226, 34), "EXAMPLE DATA  ·  cutoff TBD", font=inter(18, 800), fill=(255, 244, 247), anchor="mm")
    y0 = 80
    faces = [
        (HOT / "hotrod-urgent-active-450.png", "Active  (45, 2 min)"),
        (HOT / "hotrod-urgent-aod-450.png", "Always-on  (14.18% lit)"),
        (HOT / "hotrod-lowflag-active-450.png", "LOW-flag active  (sensor LOW)"),
    ]
    for i, (f, lab) in enumerate(faces):
        d.text((30 + i * 470, y0), lab, font=fH, fill=INK, anchor="la")
        S.paste(flat(f), (30 + i * 470, y0 + 32))
    x = 30 + 3 * 470 + 8
    d.text((x, y0), "Always-on lit share", font=fH, fill=INK, anchor="la")
    d.text((x, y0 + 40), "14.18%", font=inter(36, 800), fill=RUBY, anchor="la")
    y = y0 + 90
    for s in ["LOW-flag AOD  14.70%", "10-min AOD    14.23%", "cap 15%  (all under)",
              "", "digits vs well  8.8–11.7 : 1", "rendered well min  7.31 : 1",
              "sims: gray 8.8 / protan 11.4", "        / deutan 7.7",
              "candy surround (decorative)", "  #E0142E is 4.53 : 1 — digits",
              "  sit on the darkened well", "silver frame vs night  7.2–15.0",
              "distinct from coral #FF6B6B", "  by luminance + silver frame"]:
        d.text((x, y), s, font=fS, fill=INK, anchor="la"); y += 24
    yb = y0 + 32 + 450 + 28
    d.text((30, yb), "Grayscale · protan · deutan  —  numeric 45  (top: active, bottom: always-on)", font=fH, fill=INK, anchor="la")
    strip = flat(HOT / "hotrod-urgent-cvd-strip.png")
    sw, sh = 1240, int(strip.size[1] * 1240 / strip.size[0])
    strip = strip.resize((sw, sh), Image.LANCZOS)
    S.paste(strip, (30, yb + 32))
    x2 = 30 + sw + 24
    d.text((x2, yb), "Rules (same as gem)", font=fH, fill=INK, anchor="la")
    y = yb + 38
    for s in ["• LOW word + heavy frame", "• no gold / amber / orange / yellow",
              "• 10 min: plate dims, age shows", "• 15 min: dashes, no colour",
              "• future: plate never appears", "• opt-in; no mg/dL cutoff",
              "• same layout, chip, gates", "  as the approved gem plate",
              "• HIGH stays out of this plate"]:
        d.text((x2, y), s, font=inter(16, 600), fill=INK, anchor="la"); y += 24
    yc = yb + 32 + sh + 20
    d.text((30, yc), "LOW-flag always-on  ·  10-min dimmed  ·  stale dashes", font=fH, fill=INK, anchor="la")
    for i, f in enumerate([HOT / "hotrod-lowflag-aod-450.png", HOT / "hotrod-10min-active-450.png", HOT / "hotrod-stale-active-450.png"]):
        S.paste(flat(f).resize((300, 300), Image.LANCZOS), (30 + i * 320, yc + 32))
    out = HOT / "hotrod-sheet.png"
    S.save(out); print(out, S.size)

def vs_gem():
    W, H = 1600, 1120
    S = Image.new("RGB", (W, H), CREAM); d = ImageDraw.Draw(S)
    fT, fH, fS = inter(30, 800), inter(22, 800), inter(17, 600)
    d.text((30, 16), "Side-by-side  ·  deep-ruby gem  vs  hot-rod gem", font=fT, fill=INK, anchor="la")
    d.rounded_rectangle((W - 360, 12, W - 22, 54), 10, fill=INK)
    d.text((W - 191, 33), "EXAMPLE DATA  ·  45", font=inter(18, 800), fill=(255, 244, 247), anchor="mm")
    labels = [
        (HERE / "gem-urgent-active-450.png", "Gem plate  (approved primary)"),
        (HOT / "hotrod-urgent-active-450.png", "Hot-rod  (candy red + silver)"),
        (HERE / "gem-urgent-aod-450.png", "Gem always-on  14.25%"),
        (HOT / "hotrod-urgent-aod-450.png", "Hot-rod always-on  14.18%"),
    ]
    for i, (f, lab) in enumerate(labels):
        col, row = i % 2, i // 2
        x, y = 40 + col * 760, 80 + row * 530
        d.text((x, y), lab, font=fH, fill=INK, anchor="la")
        S.paste(flat(f, CREAM if row == 0 else (0, 0, 0)), (x, y + 28))
    out = HOT / "hotrod-vs-gem.png"
    S.save(out); print(out, S.size)

if __name__ == "__main__":
    sheet_v2b(); sheet_hotrod(); vs_gem()
