#!/usr/bin/env python3
"""Contrast measurements, CVD strips, sheets, self-check for urgent-low v2."""
import sys, json
from dataclasses import replace
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent.parent)); sys.path.insert(0, str(HERE.parent))
import numpy as np
from PIL import Image, ImageDraw, ImageChops, ImageFilter
import lib_urgent as L
import urgent_v2 as U
import render_urgent as R
import glucose_style as G
from render_watchface import inter, FACE, SS
from render_watchface_v2 import ink_bbox

NIGHT, BLACK = U.NIGHT, U.BLACK
def r2(x): return round(float(x), 2)
SIMS = ["gray", "protan", "deutan"]

def hexs(c): return "#%02X%02X%02X" % tuple(int(v) for v in c)

def frame_pixels(design):
    """colours of every opaque frame pixel at working res (for area-weighted stats)."""
    N = FACE * SS
    nb = [176.5 * SS, 90.12 * SS, 273.5 * SS, 147.88 * SS]
    geo = U.geometry([v / SS for v in nb], design)
    fr, _ = U._frame_layer(N, geo, design, SS)
    a = np.array(fr)
    m = a[..., 3] > 250
    return a[m][:, :3]

def stats_vs(px, bg):
    ls = np.array([U.lum(c) for c in np.unique(px.reshape(-1, 3), axis=0)])
    cols = np.unique(px.reshape(-1, 3), axis=0)
    cnt = np.array([(px == c).all(axis=1).sum() for c in cols])
    lb = U.lum(bg)
    cr = np.array([(max(l, lb) + 0.05) / (min(l, lb) + 0.05) for l in ls])
    return dict(min=r2(cr.min()), max=r2(cr.max()), area_weighted_mean=r2((cr * cnt).sum() / cnt.sum()))

def measure(design):
    px = frame_pixels(design)
    out = {"design": design}
    out["frame_vs_night"] = stats_vs(px, NIGHT)
    out["frame_vs_black_AOD"] = stats_vs(px, BLACK)
    _t = U._facet_tables(design)[1]
    outer_set = {tuple(o) for o, n in _t}
    om = np.array([tuple(c) in outer_set for c in px])
    out["light_outer_band_vs_night"] = stats_vs(px[om], NIGHT)
    out["light_outer_band_vs_black_AOD"] = stats_vs(px[om], BLACK)
    # light outer band only (the cue carrier in 'open')
    t = U._facet_tables(design)[1]
    out["facets_hex"] = [[hexs(o), hexs(n)] for o, n in t]
    sim = {}
    for m in SIMS:
        night_s = U.sim_color(NIGHT, m)
        cols = [c for pair in t for c in pair]
        if design == "open":
            cols = [pair[0] for pair in t]            # outer light band carries the cue
        cr = [U.contrast(U.sim_color(c, m), night_s) for c in cols]
        sim[m] = dict(frame_min_vs_night=r2(min(cr)))
    out["frame_vs_night_sim"] = sim
    if design == "gem":
        out["digits_vs_plate"] = {"min": r2(min(U.contrast(U.DIGIT, p) for p in U.PLATE)),
                                   "max": r2(max(U.contrast(U.DIGIT, p) for p in U.PLATE)),
                                   "facets": {hexs(p): r2(U.contrast(U.DIGIT, p)) for p in U.PLATE}}
        out["digits_vs_plate_sim"] = {m: r2(min(U.contrast(U.sim_color(U.DIGIT, m), U.sim_color(p, m)) for p in U.PLATE)) for m in SIMS}
        out["frame_vs_plate"] = stats_vs(px, U.PLATE[0])
        out["plate_vs_night"] = r2(U.contrast(U.PLATE[0], NIGHT))
        out["low_tag"] = {"text_vs_tag_plate": r2(U.contrast(U.DIGIT, U.PLATE[1])), "rim_vs_night": r2(U.contrast(U.pink_ramp(0.75), NIGHT))}
    else:
        out["digits_vs_night_stroke"] = r2(U.contrast(U.DIGIT, NIGHT))
        out["digits_vs_night_stroke_sim"] = {m: r2(U.contrast(U.sim_color(U.DIGIT, m), U.sim_color(NIGHT, m))) for m in SIMS}
        out["ruby_inner_band_vs_night(decorative)"] = [r2(U.contrast(n, NIGHT)) for _, n in t]
        out["low_tag"] = {"text_vs_tag": r2(U.contrast(U.TAG_TEXT_DARK, U.pink_ramp(0.82))), "tag_vs_night": r2(U.contrast(U.pink_ramp(0.82), NIGHT))}
    out["arrow_light_vs_night_keyline"] = r2(U.contrast(U.DIGIT, NIGHT))
    out["aod_digits_vs_black"] = r2(U.contrast(U.DIGIT, BLACK))
    return out

def rendered_checks(design, a450):
    """Sample the rendered active face (real background)."""
    arr = np.array(a450.convert("RGB")).astype(int)
    geo = R.L.render_active(R.urgent_state(design))[1]["urgent_geometry"]
    kx0, ky0, kx1, ky1 = geo["key"]
    out = {}
    # ring of background just outside the keyline (left/right sides, away from arrow and tag)
    ring = []
    for y in range(int(ky0 + 14), int(ky1 - 14)):
        ring += [arr[y, int(kx0) - 6], arr[y, int(kx0) - 8]]
    bg = np.median(np.array(ring), axis=0)
    out["background_median_outside_frame_rgb"] = [int(v) for v in bg]
    px = frame_pixels(design)
    out["frame_vs_surrounding_background"] = stats_vs(px, tuple(int(v) for v in bg))
    # interior (open): median of non-digit pixels inside the opening
    if design == "open":
        w = U.DESIGNS[design]["w"]
        ix0, iy0, ix1, iy1 = [int(round(v)) for v in (geo["outer"][0] + w + 1, geo["outer"][1] + w + 1, geo["outer"][2] - w - 1, geo["outer"][3] - w - 1)]
        reg = arr[iy0:iy1, ix0:ix1]
        lumv = np.array([[U.lum(tuple(c)) for c in row] for row in reg])
        digit_m = Image.fromarray(((lumv > 0.55) * 255).astype("uint8")).filter(ImageFilter.MaxFilter(15))
        keep = np.array(digit_m) == 0
        other = reg[keep]
        med = np.median(other, axis=0)
        crs = np.array([U.contrast(U.DIGIT, tuple(c)) for c in np.unique(other, axis=0)])
        out["open_window_background_rgb_median"] = [int(v) for v in med]
        out["digits_vs_window_background"] = {"median_px": r2(U.contrast(U.DIGIT, tuple(int(v) for v in med))), "worst_px": r2(crs.min()), "best_px": r2(crs.max())}
        out["digits_with_night_stroke_vs_stroke"] = r2(U.contrast(U.DIGIT, NIGHT))
    return out

def sim_strip(a450, b450, path):
    T = 300
    tiles = []
    for im in (a450, b450):
        row = []
        for mode in (None, "gray", "protan", "deutan"):
            f = im if mode is None else U.sim_image(im, mode)
            row.append(f.resize((T, T), Image.LANCZOS))
        tiles.append(row)
    labels = ["Normal", "Grayscale", "Protan", "Deutan"]
    f_l = inter(18, 720)
    W = 4 * T + 5 * 12
    H = 2 * (T + 30) + 12
    sheet = Image.new("RGBA", (W, H), (0xFC, 0xF6, 0xDE, 255))
    d = ImageDraw.Draw(sheet)
    for ri, row in enumerate(tiles):
        for ci, f in enumerate(row):
            x = 12 + ci * (T + 12); y = 12 + ri * (T + 30)
            sheet.alpha_composite(f, (x, y))
            d.text((x + 6, y + T + 4), f"{'Active' if ri == 0 else 'Always-on'}: {labels[ci]}", font=f_l, fill=NIGHT, anchor="la")
    sheet.convert("RGB").save(path)
    return sheet

def baseline_state(design):
    st = R.urgent_state(design)
    return replace(st, urgent_low=False, name="baseline")

def selfcheck(design, a_hi, b_hi, ia):
    """Compare against the same face without the badge (approved v8 renderer path)."""
    base = baseline_state(design)
    ba, bi = L.render_active(base); bb, _ = L.render_aod(base)
    res = {}
    for nm, got, ref in (("active", a_hi, ba), ("aod", b_hi, bb)):
        d = np.array(ImageChops.difference(got.convert("RGBA"), ref.convert("RGBA"))).max(axis=2) > 0
        ys, xs = np.where(d)
        geo = ia["urgent_geometry"]
        kx0, ky0, kx1, ky1 = [v * SS for v in geo["key"]]
        tag = [v * SS for v in ia["low_tag"]]
        allowed = np.zeros_like(d)
        pad = 12 * SS
        allowed[int(ky0 - pad):int(ky1 + pad), int(kx0 - pad):int(kx1 + pad)] = True       # frame + shadow
        allowed[int(tag[1] - 6 * SS):int(tag[3] + 6 * SS), int(tag[0] - 6 * SS):int(tag[2] + 6 * SS)] = True   # LOW tag
        # arrow region: right of the number, same rows as the frame
        allowed[int((ky0 - 4 * SS)):int(ky1 + 4 * SS), int(kx1):int(335 * SS)] = True
        outside = d & ~allowed
        res[nm] = dict(changed_px=int(d.sum()), changed_bbox_face=[round(xs.min() / SS, 1), round(ys.min() / SS, 1), round(xs.max() / SS, 1), round(ys.max() / SS, 1)],
                       changed_outside_allowed_px=int(outside.sum()))
    return res

_ORIG = None
def load_orig():
    global _ORIG
    if _ORIG is None:
        import importlib.util
        spec = importlib.util.spec_from_file_location("lib_states_orig", str(HERE.parent / "lib_states.py"))
        mod = importlib.util.module_from_spec(spec)
        sys.modules["lib_states_orig"] = mod
        spec.loader.exec_module(mod)
        _ORIG = mod
    return _ORIG


def main():
    report = {}
    # default identity vs approved v8 / aod-v5
    import render_watchface_v8 as v8, render_watchface_aod_v5 as a5
    ra, _ = v8.render_face_v8(FACE * SS); rb, _ = a5.render_face_aod(FACE * SS)
    ga, _ = L.render_active(L.State()); gb, _ = L.render_aod(L.State())
    md = lambda a, b: int(np.array(ImageChops.difference(a.convert("RGBA"), b.convert("RGBA"))).max())
    report["default_identity_vs_v8"] = {"active_max_diff": md(ra, ga), "aod_max_diff": md(rb, gb)}
    # safety gate
    report["safety_gate"] = {
        "urgent_allowed(45, age 2 min)": U.urgent_allowed(45, 2),
        "urgent_allowed(45, age 14 min)": U.urgent_allowed(45, 14),
        "urgent_allowed(45, age 15 min)": U.urgent_allowed(45, 15),
        "urgent_allowed(39, age 2)  [below sensor range]": U.urgent_allowed(39, 2),
        "urgent_allowed(401, age 2) [above sensor range]": U.urgent_allowed(401, 2),
        "urgent_allowed(None, age 2)": U.urgent_allowed(None, 2),
        "state kind: urgent request @45 age 15 (falls back to plain LOW; the stale render shows dashes instead)": L.glucose_kind(R.urgent_state("gem", 45, 15)),
        "state kind: urgent request @39 age 2": L.glucose_kind(R.urgent_state("gem", 39, 2)),
        "state kind: urgent request @45 age 2": L.glucose_kind(R.urgent_state("gem", 45, 2)),
        "note": "no mg/dL urgent cutoff is encoded; 45 is example data, 40-400 is the display range already used by the LOW/HIGH words",
    }
    for design in ("gem", "open"):
        st = R.urgent_state(design)
        a_hi, ia = L.render_active(st); b_hi, ib = L.render_aod(st)
        a450, b450 = L.down(a_hi), L.down(b_hi)
        m = measure(design)
        m["rendered"] = rendered_checks(design, a450)
        m["aod_lit_percent"] = r2(L.lit_percent(b450)); m["aod_mean_value_percent"] = r2(L.mean_value_percent(b450))
        m["selfcheck_vs_baseline"] = selfcheck(design, a_hi, b_hi, ia)
        m["layout"] = dict(num_scale=ia["num_scale"], arrow=ia.get("arrow"), arrow_scale=ia.get("arrow_scale"),
                           arrow_clearance_px=ia.get("arrow_clearance_px"), number_ink=ia["number_ink"], time_ink=ia["time_ink"],
                           unit_ink=ia["unit_ink"], age_pill=ia["age_pill"], low_tag=ia["low_tag"], geometry=ia["urgent_geometry"],
                           unit_dy=st.unit_dy)
        g = ia["urgent_geometry"]; nb = ia["number_ink"]
        m["layout"]["frame_to_time_gap_px"] = r2(g["key"][1] - ia["time_ink"][3])
        m["layout"]["frame_to_unit_gap_px"] = r2(ia["unit_ink"][1] - g["key"][3])
        m["layout"]["low_tag_to_frame_gap_px"] = r2(ia["low_tag"][1] - g["key"][3])
        m["layout"]["low_tag_to_unit_gap_px"] = r2(ia["unit_ink"][0] - ia["low_tag"][2])
        m["layout"]["age_to_frame_gap_px"] = r2(ia["age_pill"][1] - g["key"][3])
        # number ink identical to baseline?
        _, bi = L.render_active(baseline_state(design))
        m["layout"]["number_ink_same_as_baseline"] = (bi["number_ink"] == ia["number_ink"])
        m["layout"]["time_ink_same_as_baseline"] = (bi["time_ink"] == ia["time_ink"])
        m["layout"]["age_pill_same_as_baseline"] = (bi["age_pill"] == ia["age_pill"])
        # stale
        sst = R.stale_state(design)
        sa, sia = L.render_active(sst); sb, sib = L.render_aod(sst)
        s450a, s450b = L.down(sa), L.down(sb)
        # compare to the approved lib_states stale-replaced path (same curve, same status text)
        LS = load_orig()
        ref = LS.State(name="ref-stale", number="---", num_col=LS.P["sky"], num_glow=False, arrow=None, curve=sst.curve, curve_col="stale",
                       dot="hollow", status="15 min ago", age=None, aod_num_col=LS.AOD_CREAM)
        ra_, _ = LS.render_active(ref); rb_, _ = LS.render_aod(ref)
        m["stale"] = dict(kind=sia.get("glucose_kind"), arrow=sia.get("arrow"), urgent_geometry_present=("urgent_geometry" in sia),
                          low_tag_present=("low_tag" in sia), diff_vs_approved_stale_replaced_active=md(sa, ra_), diff_vs_approved_stale_replaced_aod=md(sb, rb_),
                          aod_lit_percent=r2(L.lit_percent(s450b)))
        report[design] = m
        sim_strip(a450, b450, HERE / f"{design}-cvd-strip.png")
        a450.save(HERE / f"{design}-urgent-active-450.png"); b450.save(HERE / f"{design}-urgent-aod-450.png")
        s450a.save(HERE / f"{design}-stale-active-450.png"); s450b.save(HERE / f"{design}-stale-aod-450.png")
    (HERE / "urgent-v2-report.json").write_text(json.dumps(report, indent=1, default=str))
    print(json.dumps({k: (v if k in ("default_identity_vs_v8", "safety_gate") else {kk: vv for kk, vv in v.items() if kk in ("aod_lit_percent", "aod_mean_value_percent", "selfcheck_vs_baseline", "stale")}) for k, v in report.items()}, indent=1, default=str))

if __name__ == "__main__":
    main()
