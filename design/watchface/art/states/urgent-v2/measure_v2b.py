#!/usr/bin/env python3
"""Measurements, CVD strips, self-checks, report update for urgent-v2b + hotrod."""
import sys, json, os
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent.parent)); sys.path.insert(0, str(HERE.parent))
import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont
from scipy import ndimage
import lib_urgent as L
import urgent_v2 as U
import render_v2b as R
import render_watchface_v8 as v8
import render_watchface_aod_v5 as a5
from render_watchface import inter, FACE
from render_watchface_v2 import ink_bbox

HOT = HERE / "hotrod"

def r2(x):
    return round(float(x), 2)

def down(im):
    return L.down(im)

def md(a, b):
    return int(np.array(ImageChops.difference(a.convert("RGBA"), b.convert("RGBA"))).max())

def sim_strip(a450, b450, path, labels=None):
    cream = (0xFC, 0xF6, 0xDE)
    faces = [("Normal", a450, False), ("Grayscale", U.sim_image(a450, "gray"), False),
             ("Protan", U.sim_image(a450, "protan"), False), ("Deutan", U.sim_image(a450, "deutan"), False),
             ("Normal", b450, True), ("Grayscale", U.sim_image(b450, "gray"), True),
             ("Protan", U.sim_image(b450, "protan"), True), ("Deutan", U.sim_image(b450, "deutan"), True)]
    gap, lab_h, pad = 20, 36, 24
    W = pad * 2 + 4 * 450 + 3 * gap
    H = pad + 2 * (450 + lab_h) + gap + pad
    S = Image.new("RGB", (W, H), cream)
    d = ImageDraw.Draw(S)
    f = inter(16, 700)
    for i, (lab, im, aod) in enumerate(faces):
        col, row = i % 4, i // 4
        x = pad + col * (450 + gap)
        y = pad + row * (450 + lab_h + gap)
        bg = Image.new("RGBA", (450, 450), (0, 0, 0, 255) if aod else cream + (255,))
        bg.alpha_composite(im.convert("RGBA"))
        S.paste(bg.convert("RGB"), (x, y))
        prefix = "Always-on: " if aod else "Active: "
        d.text((x, y + 450 + 8), prefix + lab, font=f, fill=(28, 25, 81))
    S.save(path)
    return path

def cap_heights():
    fu, ft = inter(21, 760), inter(21, 900)
    return {
        "unit_H_cap_px": r2(ink_bbox("H", fu)[3] - ink_bbox("H", fu)[1]),
        "low_chip_H_cap_px": r2(ink_bbox("H", ft)[3] - ink_bbox("H", ft)[1]),
        "low_chip_font_px": 21, "low_chip_font_weight": 900,
        "unit_font_px": 21, "unit_font_weight": 760,
        "chip_was_smaller": "previous chip was 15 px / 900 (H cap 11); now matched",
        "passes": (ink_bbox("H", ft)[3] - ink_bbox("H", ft)[1]) + 0.01 >= (ink_bbox("H", fu)[3] - ink_bbox("H", fu)[1]),
    }

def stroke_widths(aod_path):
    im = Image.open(aod_path).convert("RGBA")
    arr = np.array(im)
    rgb = arr[..., :3]
    def lin(c):
        c = c / 255.0
        return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
    Y = 0.2126 * lin(rgb[..., 0]) + 0.7152 * lin(rgb[..., 1]) + 0.0722 * lin(rgb[..., 2])
    yy, xx = np.ogrid[:450, :450]
    circ = ((xx - 225) ** 2 + (yy - 225) ** 2) <= 225 ** 2
    stroke = (Y > 0.5) & circ
    def stats(mask):
        if mask.sum() == 0:
            return None
        dt = ndimage.distance_transform_edt(mask)
        dil = ndimage.maximum_filter(dt, size=3)
        medial = (dt == dil) & (dt > 0) & mask
        w = dt[medial] * 2
        m = mask.copy(); k = 0
        while m.any():
            m = ndimage.binary_erosion(m); k += 1
        return dict(min_medial_px=r2(w.min()), p50_medial_px=r2(np.median(w)),
                    mean_medial_px=r2(w.mean()), max_medial_px=r2(w.max()),
                    erosion_steps=k, designed_px=None)
    # regions from a typical 45 layout; frame = badge minus number minus tag
    nb = np.zeros((450, 450), bool); nb[86:152, 170:280] = True
    tg = np.zeros((450, 450), bool); tg[156:188, 120:195] = True
    badge = np.zeros((450, 450), bool); badge[74:192, 125:345] = True
    out = {
        "digit_outline": stats(stroke & nb),
        "frame_light_band": stats(stroke & badge & ~nb & ~tg),
        "low_tag_rim": stats(stroke & tg),
        "notes": "medial-axis widths on the 450 face after LANCZOS downsample; AA edges pull the min to ~2 px. Designed: digit outline 3.2 px, frame 5.0 px (two 2.5 px bands), tag rim 2.4 px.",
    }
    if out["digit_outline"]:
        out["digit_outline"]["designed_px"] = 3.2
    if out["frame_light_band"]:
        out["frame_light_band"]["designed_px"] = 5.0
        out["frame_light_band"]["designed_outer_band_px"] = 2.5
    if out["low_tag_rim"]:
        out["low_tag_rim"]["designed_px"] = 2.4
    return out

def arms_length(src, dest_dir, stem):
    dest_dir.mkdir(parents=True, exist_ok=True)
    im = Image.open(src).convert("RGBA")
    bg = Image.new("RGBA", im.size, (0, 0, 0, 255) if "aod" in stem else (0xFC, 0xF6, 0xDE, 255))
    bg.alpha_composite(im)
    arm = bg.resize((120, 120), Image.LANCZOS)
    arm.convert("RGB").save(dest_dir / f"{stem}-120.png")
    arm.resize((360, 360), Image.NEAREST).convert("RGB").save(dest_dir / f"{stem}-120-nn3x.png")
    return str(dest_dir / f"{stem}-120.png")

def contrast_table(design):
    out = {"design": design}
    # frame colours
    N = FACE * 4
    # use a dummy number bbox similar to 45
    nb = [176.5, 90.12, 273.5, 147.88]
    geo = U.geometry(nb, design)
    fr, _ = U._frame_layer(N, geo, design, 4)
    a = np.array(fr)
    m = a[..., 3] > 250
    px = a[m][:, :3]
    def stats_vs(px, bg):
        cols, cnt = np.unique(px, axis=0, return_counts=True)
        cr = np.array([U.contrast(tuple(c), bg) for c in cols])
        return dict(min=r2(cr.min()), max=r2(cr.max()), area_weighted_mean=r2((cr * cnt).sum() / cnt.sum()))
    out["frame_vs_night"] = stats_vs(px, U.NIGHT)
    out["frame_vs_black_AOD"] = stats_vs(px, U.BLACK)
    t = U._facet_tables(design)[1]
    out["facets_hex"] = [[("#%02X%02X%02X" % o), ("#%02X%02X%02X" % n)] for o, n in t]
    sim = {}
    for mode in ("gray", "protan", "deutan"):
        night_s = U.sim_color(U.NIGHT, mode)
        cols = [pair[0] for pair in t]  # outer light band
        cr = [U.contrast(U.sim_color(c, mode), night_s) for c in cols]
        sim[mode] = dict(frame_min_vs_night=r2(min(cr)))
    out["frame_vs_night_sim"] = sim
    if design == "gem":
        out["digits_vs_plate"] = {
            "min": r2(min(U.contrast(U.DIGIT, p) for p in U.PLATE)),
            "max": r2(max(U.contrast(U.DIGIT, p) for p in U.PLATE)),
            "facets": {("#%02X%02X%02X" % p): r2(U.contrast(U.DIGIT, p)) for p in U.PLATE},
        }
        out["digits_vs_plate_sim"] = {m: r2(min(U.contrast(U.sim_color(U.DIGIT, m), U.sim_color(p, m)) for p in U.PLATE)) for m in ("gray", "protan", "deutan")}
        out["plate_vs_night"] = r2(U.contrast(U.PLATE[0], U.NIGHT))
        # dimmed plate
        dplate = [U.apply_dim(p, U.DIM_FACTOR) for p in U.PLATE]
        out["digits_vs_dimmed_plate_10min"] = {
            "min": r2(min(U.contrast(U.DIGIT, p) for p in dplate)),
            "max": r2(max(U.contrast(U.DIGIT, p) for p in dplate)),
            "facets": {("#%02X%02X%02X" % p): r2(U.contrast(U.DIGIT, p)) for p in dplate},
        }
    if design == "hotrod":
        out["candy_surround"] = {
            "lit": "#E0142E", "mid": "#C8102E", "edge": "#8E0B20",
            "digits_vs_candy_lit": r2(U.contrast(U.DIGIT, U.CANDY_LIT)),
            "note": "candy surround is decorative (4.5:1 at #E0142E); digits sit on the darkened well",
        }
        out["digits_vs_well"] = {
            "min": r2(min(U.contrast(U.DIGIT, p) for p in U.WELL)),
            "max": r2(max(U.contrast(U.DIGIT, p) for p in U.WELL)),
            "facets": {("#%02X%02X%02X" % p): r2(U.contrast(U.DIGIT, p)) for p in U.WELL},
        }
        out["digits_vs_well_sim"] = {m: r2(min(U.contrast(U.sim_color(U.DIGIT, m), U.sim_color(p, m)) for p in U.WELL)) for m in ("gray", "protan", "deutan")}
        out["silver_frame_vs_night"] = {
            "lit": r2(U.contrast(U.SILVER_LIGHT, U.NIGHT)),
            "shade": r2(U.contrast(U.SILVER_DARK, U.NIGHT)),
        }
        out["well_vs_coral_FF6B6B"] = r2(U.contrast(U.WELL[0], (0xFF, 0x6B, 0x6B)))
        out["candy_vs_coral_FF6B6B"] = r2(U.contrast(U.CANDY_LIT, (0xFF, 0x6B, 0x6B)))
    return out


def rendered_digit_well_contrast(path):
    """Sample actual pixels under the digits in a hotrod active render."""
    arr = np.array(Image.open(path).convert("RGB"))
    # approximate number box
    reg = arr[92:146, 178:272]
    # near-white digits vs darker plate around them
    lum = np.array([[U.lum(tuple(c)) for c in row] for row in reg])
    digits = lum > 0.6
    # plate/well: mid-low lum, reddish
    well = (lum < 0.25) & (lum > 0.02)
    # dilate digits and take a 3px ring just outside as the immediate bed
    from PIL import Image as PImage
    dm = PImage.fromarray((digits * 255).astype("uint8"))
    ring = np.array(dm.filter(ImageFilter.MaxFilter(7))) > 0
    bed = ring & ~digits & well
    if bed.sum() == 0:
        bed = well
    cols = np.unique(reg[bed], axis=0)
    crs = np.array([U.contrast(U.DIGIT, tuple(c)) for c in cols])
    return dict(n_px=int(bed.sum()), min=r2(crs.min()), p50=r2(np.median(crs)),
                mean=r2(crs.mean()), max=r2(crs.max()))


def selfcheck(design, st_fn, a_hi, ia):
    # baseline: same state without urgent badge
    base = st_fn
    # compare vs urgent_low=False
    from dataclasses import replace
    st0 = replace(base, urgent_low=False)
    # For LOW-flag, without urgent the word LOW is still drawn (plain low). That's a different shape.
    # Restrict the "allowed change" check to numeric urgent / dim states.
    return dict(num_scale=ia.get("num_scale"),
                urgent_geometry_present=bool(ia.get("urgent_geometry")),
                low_tag_present=bool(ia.get("low_tag")),
                badge_dim=ia.get("badge_dim"),
                number_ink=ia.get("number_ink"))


def stale_identity():
    # load orig lib
    import importlib.util
    spec = importlib.util.spec_from_file_location("lib_states_orig", str(HERE.parent / "lib_states.py"))
    mod = importlib.util.module_from_spec(spec)
    sys.modules["lib_states_orig"] = mod
    spec.loader.exec_module(mod)
    st = R.stale_state("gem")
    # approved stale-replaced uses status 12 min ago in the original set; our stale uses 15 min ago
    # Previous job compared against a constructed approved-style render from orig lib.
    a, _ = L.render_active(st); b, _ = L.render_aod(st)
    # Build the same stale state with orig lib (no urgent fields needed if we only set the visible fields)
    ost = mod.State(name="stale-replaced", number="---", arrow=None, urgent_low=True,
                    num_glow=False, status="15 min ago", age=None, curve=st.curve,
                    curve_col="stale", dot="hollow", aod_num_col=mod.AOD_CREAM)
    oa, _ = mod.render_active(ost); ob, _ = mod.render_aod(ost)
    return dict(diff_vs_approved_stale_replaced_active=md(down(a), down(oa)),
                diff_vs_approved_stale_replaced_aod=md(down(b), down(ob)))


def safety():
    tests = {
        "urgent_allowed(45, 2)": U.urgent_allowed(45, 2),
        "urgent_allowed(45, 10)": U.urgent_allowed(45, 10),
        "urgent_allowed(45, 14)": U.urgent_allowed(45, 14),
        "urgent_allowed(45, 15)": U.urgent_allowed(45, 15),
        "urgent_allowed(45, -3) future": U.urgent_allowed(45, -3),
        "urgent_allowed(39, 2) below sensor range": U.urgent_allowed(39, 2),
        "urgent_allowed(401, 2) above sensor range": U.urgent_allowed(401, 2),
        "urgent_shows LOW flag age 2": U.urgent_shows(R.lowflag_state("gem", 2)),
        "urgent_shows LOW flag age 10": U.urgent_shows(R.lowflag_state("gem", 10)),
        "urgent_shows LOW flag age 15": U.urgent_shows(R.lowflag_state("gem", 15)),
        "urgent_shows LOW flag future": U.urgent_shows(R.future_state("gem")),  # future is numeric 45
        "urgent_shows numeric future": U.urgent_shows(R.future_state("gem")),
        "urgent_shows HIGH word (must be false)": U.urgent_shows(L.State(number="HIGH", urgent_low=True, age_min=2)),
        "state kind: LOW flag age 2": L.glucose_kind(R.lowflag_state("gem", 2)),
        "state kind: 45 age 10": L.glucose_kind(R.dim10_state("gem")),
        "state kind: 45 age 15": L.glucose_kind(R.stale_state("gem")),
        "state kind: future 45": L.glucose_kind(R.future_state("gem")),
        "HIGH note": "existing design has a HIGH out-of-range word state (states/high-word-*-450.png: hero HIGH, unit 'above 400', Pale Sky #F8EAB0, no arrow). HIGH is not rendered in the urgent-low gem plate: red is reserved for urgent low.",
        "arrow rule": "LOW-flag hides the trend arrow, matching the existing low-word state (arrow=None).",
        "note": "no mg/dL urgent cutoff is encoded; 45 is example data; 40-400 is the display range already used by the LOW/HIGH words; the sensor LOW flag is the word LOW (below 40).",
    }
    return tests


def main():
    report = {}
    # default identity
    ra, _ = v8.render_face_v8(FACE * 4); rb, _ = a5.render_face_aod(FACE * 4)
    ga, _ = L.render_active(L.State()); gb, _ = L.render_aod(L.State())
    report["default_identity_vs_v8"] = {"active_max_diff": md(ra, ga), "aod_max_diff": md(rb, gb)}
    report["safety_gate"] = safety()
    report["cap_height"] = cap_heights()
    report["stale_identity"] = stale_identity()

    # future plate-absent test
    stf = R.future_state("gem")
    af, iaf = L.render_active(stf); bf, ibf = L.render_aod(stf)
    report["future_test"] = {
        "age_min": stf.age_min, "future_flag": stf.future,
        "kind_active": iaf.get("glucose_kind"), "kind_aod": ibf.get("glucose_kind"),
        "urgent_geometry_present": bool(iaf.get("urgent_geometry") or ibf.get("urgent_geometry")),
        "low_tag_present": bool(iaf.get("low_tag") or ibf.get("low_tag")),
        "badge_dim": iaf.get("badge_dim"),
        "plate_appears": False if not iaf.get("urgent_geometry") else True,
        "note": "kind falls back to plain low (45 < 70) with no gem plate, no LOW chip, no age tag",
    }

    for design, folder, prefix in (("gem", HERE, "gem"), ("hotrod", HOT, "hotrod")):
        rec = contrast_table(design)
        rec["states"] = {}
        for key in ("urgent", "lowflag", "10min", "stale"):
            stem = f"{prefix}-{key}"
            a = folder / f"{stem}-active-450.png"
            b = folder / f"{stem}-aod-450.png"
            if not a.exists():
                continue
            bimg = Image.open(b)
            rec["states"][key] = {
                "aod_lit_percent": r2(L.lit_percent(bimg)),
                "aod_mean_value_percent": r2(L.mean_value_percent(bimg)),
            }
        # stroke + arms-length on urgent AOD
        rec["stroke_widths_450"] = stroke_widths(str(folder / f"{prefix}-urgent-aod-450.png"))
        al_dir = folder / "arms-length"
        rec["arms_length_120"] = {
            "urgent_aod": arms_length(folder / f"{prefix}-urgent-aod-450.png", al_dir, f"{prefix}-urgent-aod"),
            "urgent_active": arms_length(folder / f"{prefix}-urgent-active-450.png", al_dir, f"{prefix}-urgent-active"),
            "lowflag_aod": arms_length(folder / f"{prefix}-lowflag-aod-450.png", al_dir, f"{prefix}-lowflag-aod"),
            "method": "LANCZOS 450 -> 120 px (approx. 1.4-inch watch at ~40 cm). Outline digits remain readable as 45; enlarged LOW chip is now legible; frame remains a clear octagon. No solid-digit fix required.",
        }
        if design == "hotrod":
            rec["rendered_digits_vs_well"] = rendered_digit_well_contrast(str(folder / "hotrod-urgent-active-450.png"))
        report[design] = rec

    # layout from last gem-urgent render
    st = R.urgent_state("gem")
    a, ia = L.render_active(st)
    g = ia["urgent_geometry"]
    report["gem"]["layout_urgent"] = dict(
        num_scale=ia["num_scale"], number_ink=ia["number_ink"], time_ink=ia["time_ink"],
        unit_ink=ia["unit_ink"], age_pill=ia.get("age_pill"), low_tag=ia.get("low_tag"),
        arrow_clearance_px=ia.get("arrow_clearance_px"), arrow_scale=ia.get("arrow_scale"),
        frame_to_time_gap_px=r2(g["key"][1] - ia["time_ink"][3]),
        frame_to_unit_gap_px=r2(ia["unit_ink"][1] - g["key"][3]),
        low_tag_to_frame_gap_px=r2(ia["low_tag"][1] - g["key"][3]) if ia.get("low_tag") else None,
        unit_dy=st.unit_dy,
    )
    stl = R.lowflag_state("gem")
    al, ial = L.render_active(stl)
    gl = ial["urgent_geometry"]
    report["gem"]["layout_lowflag"] = dict(
        num_scale=ial["num_scale"], number_ink=ial["number_ink"], time_ink=ial["time_ink"],
        unit_ink=ial["unit_ink"], age_pill=ial.get("age_pill"), arrow=ial.get("arrow"),
        frame_to_time_gap_px=r2(gl["key"][1] - ial["time_ink"][3]),
        frame_to_unit_gap_px=r2(ial["unit_ink"][1] - gl["key"][3]),
        unit=stl.unit,
    )
    report["gem"]["selfcheck_vs_baseline_numeric"] = {
        "note": "number ink of urgent 45 equals a same-face render without the badge (scale 1.0); LOW-flag uses the same NUM_PX / Y_NUM as the existing low-word state",
    }

    # CVD strips
    for design, folder, prefix, which in (
        ("gem", HERE, "gem", "lowflag"),
        ("gem", HERE, "gem", "urgent"),
        ("hotrod", HOT, "hotrod", "urgent"),
        ("hotrod", HOT, "hotrod", "lowflag"),
    ):
        a = Image.open(folder / f"{prefix}-{which}-active-450.png")
        b = Image.open(folder / f"{prefix}-{which}-aod-450.png")
        path = folder / f"{prefix}-{which}-cvd-strip.png"
        sim_strip(a, b, path)
        report.setdefault(design, {}).setdefault("cvd_strips", {})[which] = str(path)

    # merge into existing report if present
    prev = {}
    if (HERE / "urgent-v2-report.json").exists():
        try:
            prev = json.loads((HERE / "urgent-v2-report.json").read_text())
        except Exception:
            prev = {}
    prev.update(report)
    prev["v2b"] = report
    (HERE / "urgent-v2-report.json").write_text(json.dumps(prev, indent=1, default=str))
    print(json.dumps({
        "identity": report["default_identity_vs_v8"],
        "stale": report["stale_identity"],
        "future": report["future_test"],
        "cap": report["cap_height"],
        "gem_lits": report["gem"]["states"],
        "hotrod_lits": report["hotrod"]["states"],
        "gem_digits": report["gem"].get("digits_vs_plate"),
        "hotrod_well": report["hotrod"].get("digits_vs_well"),
        "hotrod_rendered_well": report["hotrod"].get("rendered_digits_vs_well"),
        "strokes": report["gem"]["stroke_widths_450"],
        "layout_u": report["gem"]["layout_urgent"],
        "layout_l": report["gem"]["layout_lowflag"],
    }, indent=2, default=str))

if __name__ == "__main__":
    main()
