#!/usr/bin/env python3
"""Self-check: fresh-named copies, 390 px views, geometric collision checks,
rendered-pixel contrast, contrast-report.json."""
import sys, json, math, shutil, time
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import numpy as np
from PIL import Image
import lib_states as L
import render_states as R
from lib_states import P, contrast, NIGHT, STALE, HIGH_COL, LOW_COL, ROSE_PURE, NUM_IN_RANGE, CHEV_HIGH, STALE_CURVE, PILL_RUBY, PILL_DIGITS
import render_watchface_aod_v5 as A
import glucose_style as G

TAG = time.strftime("%H%M%S")
CHK = Path(f"/tmp/states-check-{TAG}")
CHK.mkdir(exist_ok=True)

# ---------------------------------------------------------------- contrast tables
def r(c, bg): return round(contrast(c, bg), 2)
BLACK = (0, 0, 0)
active = {
    "sky text / time / unit / pills (on night)": r(P["sky"], NIGHT),
    "in-range number + arrow #3EE8C8 (on night)": r(NUM_IN_RANGE, NIGHT),
    "STALE / HIGH number Pale Sky #F8EAB0 (on night)": r(STALE, NIGHT),
    "HIGH / stale Pale Sky #F8EAB0 (on night)": r(HIGH_COL, NIGHT),
    "LOW exact #FF6B6B (on night) — contrast below 7:1": r(LOW_COL, NIGHT),
    "URGENT-LOW ruby #D0234D digits on white #FFFFFF": r(PILL_RUBY, L.PILL_BG),
    "URGENT-LOW Ruby digits on night (arrow)": r(PILL_RUBY, NIGHT),
    "curve RiverTeal #1F92B1 (on night)": r(G.RIVER_TEAL, NIGHT),
    "curve Rose #EB5A71 (on night)": r(G.ROSE, NIGHT),
    "curve Ruby #D0234D (on night)": r(G.RUBY, NIGHT),
    "curve AmberGold #FAA826 (on night)": r(G.AMBER_GOLD, NIGHT),
    "DeepRiver band #0E3C61 (on night) — graphic fill, translucent": r(G.DEEP_RIVER, NIGHT),
    "rose #EB5A71 HR ring (unchanged, on night)": r(P["rose"], NIGHT),
    "gold steps ring (on night)": r(P["gold"], NIGHT),
    "warmup progress ring aqua (on night track)": r(P["aqua"], NIGHT),
}
aod = {
    "AOD cream text/outline (x0.74)": r(A.CREAM, BLACK),
    "AOD in-range number #3EE8C8 (exact, on black)": r(NUM_IN_RANGE, BLACK),
    "AOD aqua IOB / progress (x0.78)": r(A.AQUA, BLACK),
    "AOD aqua progress ring (x0.85)": r(L.AOD_AQUA_B, BLACK),
    "AOD stale / high number Pale Sky (on black)": r(L.AOD_STALE, BLACK),
    "AOD LOW exact #FF6B6B (on black)": r(L.AOD_LOW, BLACK),
    "AOD URGENT-LOW ruby digits on white capsule": r(PILL_RUBY, L.PILL_BG),
    "AOD URGENT-LOW white capsule on black": r(L.PILL_BG, BLACK),
    "AOD URGENT-LOW ruby arrow on black (undimmed)": r(PILL_RUBY, BLACK),
    "AOD curve RiverTeal dim 0.88 (on black)": r(L.dim(G.RIVER_TEAL, 0.88), BLACK),
    "AOD curve RiverTeal dim 0.90 now-dot (on black)": r(L.dim(G.RIVER_TEAL, 0.90), BLACK),
    "AOD curve Rose dim 0.88 (on black)": r(L.dim(G.ROSE, 0.88), BLACK),
    "AOD curve Ruby dim 0.88 (on black)": r(L.dim(G.RUBY, 0.88), BLACK),
    "AOD curve AmberGold dim 0.88 (on black)": r(L.dim(G.AMBER_GOLD, 0.88), BLACK),
    "AOD heart ring/glyph, blush tint (x0.85)": r(A.CHIP_BLUSH, BLACK),
    "AOD steps ring/glyph, pale gold": r(A.PALE_GOLD, BLACK),
    "AOD chip label, cream": r(A.CHIP_LAB, BLACK),
    "AOD age tag cream (same as typography)": r(A.CREAM, BLACK),
    "AOD EXAMPLE DATA (sky x0.52) [unchanged, mockup-only]": r(L.dim(P['sky'], 0.52), BLACK),
}
low_safety = {
    "LOW exact #FF6B6B on night (5.79, contrast below 7:1)": r(LOW_COL, NIGHT),
    "LOW exact #FF6B6B on black": r(LOW_COL, BLACK),
    "URGENT-LOW ruby #D0234D on white #FFFFFF": r(PILL_RUBY, L.PILL_BG),
    "URGENT-LOW Ruby #D0234D on night (arrow)": r(PILL_RUBY, NIGHT),
    "URGENT-LOW Ruby #D0234D on black": r(PILL_RUBY, BLACK),
    "URGENT-LOW white capsule on black": r(L.PILL_BG, BLACK),
}
report = {"active_on_night": active, "aod_on_black": aod, "low_safety": low_safety}

# ---------------------------------------------------------------- rendered-pixel contrast
def sample(img, box, fill, tol=18):
    x0, y0, x1, y1 = [int(round(v)) for v in box]
    arr = np.array(img.convert("RGB"))[y0:y1, x0:x1].reshape(-1, 3).astype(int)
    d_fill = np.abs(arr - np.array(fill)).max(axis=1)
    d_night = np.abs(arr - np.array(NIGHT)).max(axis=1)
    fill_px = arr[d_fill <= tol]
    night_px = arr[d_night <= tol]
    other = arr[(d_fill > 60) & (d_night > 60)]
    ground = np.median(other, axis=0) if len(other) else None
    return len(fill_px), len(night_px), ground

rendered = {}
for key in ["high-250", "low-58", "high-word", "low-word", "stale", "in-range-132", "in-range-98-down", "urgent-low-example", "normal"]:
    st = R.STATES.get(key, L.State())
    img, info = L.render_active(st)
    img = L.down(img)
    nb = info.get("number_ink")
    if not nb:
        continue
    kind, fill = L.resolved_num_col(st, aod=False)
    entry = {"glucose_kind": kind}
    if fill is None:
        entry["note"] = "tie-dye or neutral gradient; no solid fill check"
        rendered[key] = entry
        continue
    box = (nb[0] - 6, nb[1] - 6, nb[2] + 6, nb[3] + 6)
    nf, nn, ground = sample(img, box, fill)
    entry.update({"fill_hex": "#%02X%02X%02X" % fill, "fill_pixels": nf, "night_stroke_pixels": nn,
                  "fill_vs_night_stroke": r(fill, NIGHT)})
    if ground is not None:
        g = tuple(int(v) for v in ground)
        entry["landscape_ground_median_rgb"] = g
        entry["fill_vs_landscape_ground_(stroke_ignored)"] = r(fill, g)
    rendered[key] = entry
report["rendered_number_checks"] = rendered

# ---------------------------------------------------------------- geometry checks
def hit(a, b): return not (a[2] <= b[0] or b[2] <= a[0] or a[3] <= b[1] or b[3] <= a[1])
issues = []
meas = json.load(open(HERE / "states-measurements.json"))
extra = ["axis-12h-1224", "axis-24h-1324"]
for key, st in R.STATES.items():
    a = meas[key]["active"]; b = meas[key]["aod"]
    ti = a["time_ink"]; ni = a.get("number_ink")
    if ni and ti[3] + 3 > ni[1]:
        issues.append((key, "time/number gap < 3"))
    if ni and a.get("status_pill"):
        if a["status_pill"][1] - ni[3] < 3.5:
            issues.append((key, f"status pill {a['status_pill'][1]-ni[3]:.1f}px under number"))
    if ni and a.get("underline_y") and a["underline_y"][0] - (ni[3] + 2.4) < -0.5:
        issues.append((key, "underline touches number"))
    for lab, v in (a.get("chips") or {}).items():
        if v["value_width"] > v["column_width"] + 0.01:
            issues.append((key, f"chip {lab} value wider than column {v['value_width']}>{v['column_width']}"))
        if v.get("gap_glyph_to_value", 4) < 3.9:
            issues.append((key, f"chip {lab} glyph gap {v['gap_glyph_to_value']}"))
    if a.get("underline_y") and a.get("unit_ink") and a["unit_ink"][1] - 1.1 - (a["underline_y"][1] + 1.0) < 1.5:
        issues.append((key, "unit text too close to underline"))
    if a.get("arrow_clearance_px") and min(a["arrow_clearance_px"].values()) < 2.5:
        issues.append((key, f"arrow clearance {a['arrow_clearance_px']}"))
    # x label pills pairwise gap and vs ring
    boxes = a["xlabel_boxes"]
    for i in range(len(boxes) - 1):
        if boxes[i + 1][1][0] - boxes[i][1][2] < 4:
            issues.append((key, f"x labels {boxes[i][0]}/{boxes[i+1][0]} closer than 4px"))
    for lab, bx in boxes:
        for px in (bx[0], bx[2]):
            for py in (bx[1], bx[3]):
                if math.hypot(px - 225, py - 225) > 214.2 - 3:
                    issues.append((key, f"x label {lab} near ring"))
    # chevrons vs label pills
    for c in a.get("chevrons", []):
        cb = L.chevron_box(c["x"], c["side"])
        for lab, bx in boxes:
            if hit(cb, bx):
                issues.append((key, f"chevron at {c['x']} hits label {lab}"))
        for lab, bx in a["ylabel_boxes"]:
            if hit(cb, bx):
                issues.append((key, f"chevron hits y label {lab}"))
    # stale: no arrow
    if key in ("stale", "stale-replaced") and (a.get("arrow") or b.get("arrow")):
        issues.append((key, f"stale state still has an arrow active={a.get('arrow')} aod={b.get('arrow')}"))
    # dashed-value states: cream number, no arrow, no range colour
    if st.number == "---":
        if st.arrow:
            issues.append((key, "dashed state has an arrow"))
        if st.num_col != P["sky"]:
            issues.append((key, f"dashed number is not cream/sky: {st.num_col}"))
        if st.aod_num_col not in (None, L.AOD_CREAM):
            issues.append((key, f"dashed AOD number is not cream: {st.aod_num_col}"))
        if a.get("arrow") or b.get("arrow"):
            issues.append((key, "dashed render still drew an arrow"))
    # age tag on states that show a number (not dashes, not status-replaced)
    shows_number = st.number and st.number != "---"
    if shows_number and not st.status:
        if not st.age:
            issues.append((key, "numeric state is missing an age tag"))
        if a.get("unit_ink_center_x") is not None and abs(a["unit_ink_center_x"] - 225) > 0.6:
            issues.append((key, f"mg/dL / unit not centred: {a['unit_ink_center_x']}"))
        if a.get("age_pill") and a.get("age_clearance_to_chip", 99) < 3:
            issues.append((key, f"age tag too close to steps chip ({a.get('age_clearance_to_chip')})"))
        if a.get("age_pill") and a.get("unit_ink") and a["age_pill"][0] < a["unit_ink"][2] + 3:
            issues.append((key, "age tag overlaps the unit"))
    # AOD lit budget
    if meas[key]["aod_lit_percent"] >= 15 or meas[key]["aod_mean_value_percent"] >= 15:
        issues.append((key, "AOD over 15%"))
report["geometry_issues"] = issues
report["aod_lit"] = {k: {"pixels_lit_percent": v["aod_lit_percent"], "mean_value_percent": v["aod_mean_value_percent"]}
                     for k, v in meas.items() if isinstance(v, dict) and "aod_lit_percent" in v}
(HERE / "contrast-report.json").write_text(json.dumps(report, indent=1, default=str))

# ---------------------------------------------------------------- fresh-named copies + 390 views
names = list(R.STATES.keys()) + extra
for key in names:
    for m in ("active", "aod"):
        im = Image.open(HERE / f"{key}-{m}-450.png").convert("RGBA")
        im.save(CHK / f"chk-{key}-{m}-450.png")
        im.resize((390, 390), Image.LANCZOS).save(CHK / f"chk-{key}-{m}-390.png")
def rowsheet(keys, fn):
    W = 390
    sheet = Image.new("RGB", (W * 2 + 10, W * len(keys)), (240, 235, 215))
    for i, k in enumerate(keys):
        for j, m in enumerate(("active", "aod")):
            f = Image.open(CHK / f"chk-{k}-{m}-390.png").convert("RGBA")
            bg = Image.new("RGBA", f.size, (240, 235, 215, 255)); bg.alpha_composite(f)
            sheet.paste(bg.convert("RGB"), (j * (W + 10), i * W))
    sheet.save(fn)
groups = [names[i:i + 2] for i in range(0, len(names), 2)]
for gi, g in enumerate(groups):
    rowsheet(g, CHK / f"view390-{gi}.png")
print("check copies:", CHK)
print("issues:", json.dumps(issues, indent=1))
print(json.dumps(report["active_on_night"], indent=1))
print(json.dumps(report["aod_on_black"], indent=1))
print(json.dumps(report["low_safety"], indent=1))
print(json.dumps(report["rendered_number_checks"], indent=1, default=str))
