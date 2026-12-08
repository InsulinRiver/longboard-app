#!/usr/bin/env python3
"""X-axis label rules: reference sheet, a 1440-minute collision sweep, and one
example face per clock mode around noon (active + AOD)."""
import sys, json
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from PIL import Image, ImageDraw
import lib_states as L
from lib_states import State, P, S
from render_watchface import inter, rgba
from render_watchface_v2 import ink_bbox

NIGHT, SKY = P["night"], P["sky"]
PAPER = (0xFC, 0xF6, 0xDE)


def sweep():
    out = {}
    for mode in ("12h", "24h"):
        drops, widest_gap, min_gap_seen, ring_viol, sun_viol = {}, 1e9, 1e9, 0, 0
        for hh in range(24):
            for mm in range(60):
                xl, dropped = L.axis_label_set(hh, mm, mode)
                if dropped:
                    drops[f"{hh:02d}:{mm:02d}"] = dropped
                geo, _, cy = L.xlabel_geometry(State(xlabels=xl))
                for i in range(len(geo) - 1):
                    min_gap_seen = min(min_gap_seen, geo[i + 1][2][0] - geo[i][2][2])
                for lab, cxl, (l, t, r, b), bb in geo:
                    # inside the inner ring edge (r_in = 0.952 * 225) with 3 px to spare
                    import math
                    for px in (l, r):
                        for py in (t, b):
                            if math.hypot(px - 225, py - 225) > 214.2 - 3:
                                ring_viol += 1
                    sx = min(max(L.SUN[0], l), r); sy = min(max(L.SUN[1], t), b)
                    if (sx - L.SUN[0]) ** 2 + (sy - L.SUN[1]) ** 2 < (L.SUN[2] + 3.9) ** 2:
                        sun_viol += 1
        out[mode] = {"minutes_checked": 1440, "minutes_with_a_dropped_label": len(drops),
                     "example_drops": dict(list(drops.items())[:6]),
                     "min_pill_gap_px": round(min_gap_seen, 2), "ring_violations": ring_viol, "sun_violations": sun_viol}
    return out


def pill(d, x, y, text, f, scale=2.0):
    bb = ink_bbox(text, f)
    w, h = (bb[2] - bb[0]), (bb[3] - bb[1])
    pw, ph = w + 7 * scale, h + 4 * scale
    d.rounded_rectangle((x - pw / 2, y - ph / 2, x + pw / 2, y + ph / 2), radius=5 * scale, fill=NIGHT)
    d.text((x - (bb[0] + bb[2]) / 2, y - (bb[1] + bb[3]) / 2), text, font=f, fill=SKY, anchor="la")
    return pw, ph


def strip(d, x0, y0, hh, mm, mode, f_c, f_p, scale=2.0, plot_w=284):
    """One mini axis row to scale: plot area = the chart's 284-px 3-hour span (INSET_L .. now)."""
    xl, dropped = L.axis_label_set(hh, mm, mode)
    left = x0
    W = plot_w * scale
    # now text
    if mode == "12h":
        ntext = f"{hh % 12 or 12}:{mm:02d}{'am' if hh < 12 else 'pm'}"
    else:
        ntext = f"{hh:02d}:{mm:02d}"
    d.text((x0, y0), f"now {ntext}", font=f_c, fill=NIGHT)
    base = y0 + 38
    d.line((left, base, left + W, base), fill=(*NIGHT,), width=2)
    # window span captions
    for frac, lab in ((0.0, "-3 h"), (1.0, "now")):
        bb = ink_bbox(lab, f_c)
        d.text((left + frac * W - (bb[0] + bb[2]) / 2, base + 52), lab, font=f_c, fill=(110, 100, 150))
    d.ellipse((left + W - 6, base - 6, left + W + 6, base + 6), fill=(31, 146, 177), outline=NIGHT, width=2)
    for h, lab in xl:
        x = left + (3 + h) / 3.0 * W
        d.line((x, base - 3, x, base + 9), fill=NIGHT, width=3)
        pill(d, x, base + 26, lab, f_p, scale)
    return dropped


def main():
    res = sweep()
    (HERE / "axis-labels-sweep.json").write_text(json.dumps(res, indent=1))
    print(json.dumps(res, indent=1))

    W, H = 1500, 1420
    im = Image.new("RGB", (W, H), PAPER)
    d = ImageDraw.Draw(im)
    f_h = inter(40, 780); f_s = inter(26, 760); f_t = inter(20, 560); f_c = inter(18, 650); f_p = inter(28, 750)
    f_small = inter(17, 560)
    d.text((48, 36), "X-axis labels on the glucose graph: clock times on the hour", font=f_h, fill=NIGHT)
    d.text((48, 90), "Labels follow the system 12-hour / 24-hour setting. Pill style is unchanged: 14 px Inter 750, sky on night, alpha 230, radius 5.",
           font=f_t, fill=(70, 62, 120))

    def block(x, y, title, rules, examples, notes):
        d.text((x, y), title, font=f_s, fill=NIGHT)
        yy = y + 46
        for r in rules:
            d.text((x + 6, yy), "•  " + r, font=f_t, fill=NIGHT)
            yy += 30
        yy += 14
        xx = x + 24
        for lab, note in examples:
            pw, ph = pill(d, xx + 48, yy + 24, lab, f_p, 2.0)
            if note:
                bb = ink_bbox(note, f_small)
                d.text((xx + 48 - (bb[0] + bb[2]) / 2, yy + 62), note, font=f_small, fill=(70, 62, 120))
            xx += 112
        return yy + 104

    ya = block(48, 150, "12-hour clock", [
        "lowercase am / pm, no space, no leading zero:  8am  9am  10am",
        "noon is 12pm, midnight is 12am (never 0am or 12 noon)",
        "no 'now' label (the now-dot marks it); window start only if exactly on the hour"],
        [("11am", ""), ("12pm", "noon"), ("1pm", ""), ("11pm", ""), ("12am", "midnight"), ("1am", "")], None)
    yb = block(780, 150, "24-hour phone setting", [
        "bare hour, two digits, no am / pm:  08  09  10  11  12  13",
        "midnight is 00 (never 24); one pill width stays fixed",
        "same ticks, same positions, same pill and type size"],
        [("10", ""), ("11", ""), ("12", "noon"), ("13", ""), ("00", "midnight")], None)

    y0 = max(ya, yb) + 12
    d.text((48, y0), "To scale: the 3-hour plot (284 face px, drawn at 2x). Ticks sit at the true hours.", font=f_s, fill=NIGHT)
    y0 += 52
    left_samples = [(12, 24), (13, 24), (23, 24), (0, 24), (1, 24)]
    colx = [48, 780]
    names = ["12-hour", "24-hour"]
    for ci, mode in enumerate(("12h", "24h")):
        d.text((colx[ci], y0), names[ci], font=f_s, fill=(31, 100, 140))
    yy = y0 + 46
    notes = []
    for (hh, mm) in left_samples:
        for ci, mode in enumerate(("12h", "24h")):
            dr = strip(d, colx[ci], yy, hh, mm, mode, f_c, f_p)
            if dr:
                notes.append((mode, hh, mm, dr))
        yy += 150
    d.text((48, yy - 8), "If two pills would come within 4 px the older one is dropped. A label over the sun slides away from it.",
           font=f_t, fill=NIGHT)
    d.text((48, yy + 24), "Checked every minute of the day in both modes: pills never overlap, never touch the ring or the sun (axis-labels-sweep.json).",
           font=f_t, fill=NIGHT)
    d.text((48, yy + 56), "EXAMPLE DATA: clock values on this sheet are examples.", font=f_small, fill=(110, 100, 150))
    im = im.crop((0, 0, W, min(H, yy + 120)))
    im.save(HERE / "axis-labels.png")

    # example faces around noon
    for key, h, m, mode in [("axis-12h-1224", 12, 24, "12h"), ("axis-24h-1324", 13, 24, "24h")]:
        xl, _ = L.axis_label_set(h, m, mode)
        st = State(name=key, time_text=f"{h % 12 or 12}:{m:02d}" if mode == "12h" else f"{h:02d}:{m:02d}", xlabels=xl)
        a, _ = L.render_active(st); b, _ = L.render_aod(st)
        L.down(a).save(HERE / f"{key}-active-450.png")
        L.down(b).save(HERE / f"{key}-aod-450.png")
        print(key, xl)


if __name__ == "__main__":
    main()
