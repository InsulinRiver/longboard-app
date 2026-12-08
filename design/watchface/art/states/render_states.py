#!/usr/bin/env python3
"""Render every Longboard watch-face state (active + AOD) into states/.

Built from render_watchface_v8.py / render_watchface_aod_v5.py through
lib_states.py. Run: python3 render_states.py
"""
from __future__ import annotations
import json, sys
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import lib_states as L                                  # noqa: E402
from lib_states import State, STALE, HIGH_COL, LOW_COL, P, CURVE, CHEV_HIGH  # noqa: E402
import glucose_style as G                               # noqa: E402

OUT = HERE
SKY = P["sky"]

stale_curve = [(round(t + 0.2, 2), v) for t, v in CURVE if t + 0.2 <= 3.0]   # last reading 12 min ago

HIGH_250_CURVE = [(3.0, 150), (2.4, 120), (1.8, 150), (1.2, 176), (0.8, 196), (0.5, 236), (0.25, 250), (0.0, 250)]
LOW_58_CURVE = [(3.0, 140), (2.6, 92), (2.25, 52), (2.0, 40), (1.75, 52), (1.3, 74), (0.8, 80), (0.4, 70), (0.0, 58)]
PEAK_250_CURVE = [(3.0, 120), (2.5, 150), (2.0, 190), (1.5, 228), (1.2, 250), (0.9, 236), (0.5, 200), (0.2, 172), (0.0, 168)]
DIP_40_CURVE = [(3.0, 110), (2.6, 92), (2.25, 60), (2.0, 40), (1.75, 52), (1.3, 76), (0.8, 96), (0.4, 104), (0.0, 112)]
HIGH_WORD_CURVE = [(3.0, 150), (2.2, 175), (1.5, 220), (1.0, 300), (0.5, 380), (0.0, 410)]
HIGH_450_CURVE = [(3.0, 180), (2.4, 230), (1.8, 300), (1.2, 370), (0.7, 420), (0.35, 445), (0.0, 450)]
LOW_WORD_CURVE = [(3.0, 110), (2.2, 90), (1.5, 66), (1.0, 50), (0.5, 42), (0.0, 36)]
IN_RANGE_132_CURVE = [(3.0, 150), (2.4, 140), (1.8, 128), (1.2, 118), (0.7, 122), (0.3, 128), (0.0, 132)]
IN_RANGE_98_DOWN_CURVE = [(3.0, 150), (2.4, 145), (1.8, 138), (1.2, 125), (0.7, 115), (0.3, 105), (0.0, 98)]
URGENT_LOW_CURVE = [(3.0, 110), (2.4, 92), (1.8, 80), (1.2, 68), (0.7, 58), (0.35, 50), (0.0, 45)]

# Number / underline colours come from the gate. chev_col follows plotStrokeColor
# (gold at the top, ruby at the bottom). urgent_low is opt-in only; 45 is an
# example value, not a cutoff.
STATES = {
    "no-data": State(name="no-data", number="---", num_col=SKY, num_glow=False, arrow=None, curve=None,
                     status="No data", iob_val="--", age=None, aod_num_col=L.AOD_CREAM),
    "stale": State(name="stale", number="112", num_col=STALE, num_glow=False, arrow=None, stale=True,
                   curve=stale_curve, curve_col="stale", dot="hollow", status=None, age="12 min",
                   aod_num_col=L.AOD_STALE),
    "stale-replaced": State(name="stale-replaced", number="---", num_col=SKY, num_glow=False, arrow=None,
                            curve=stale_curve, curve_col="stale", dot="hollow", status="12 min ago",
                            age=None, aod_num_col=L.AOD_CREAM),
    "phone-disconnected": State(name="phone-disconnected", number="---", num_col=SKY, num_glow=False, arrow=None,
                                curve=None, status="Phone", status_glyph="link-broken", iob_val="--",
                                age=None, aod_num_col=L.AOD_CREAM),
    "warmup": State(name="warmup", number="---", num_col=SKY, num_glow=False, arrow=None, curve=None,
                    status="Warmup", ring=0.62, age=None, aod_num_col=L.AOD_CREAM),
    "low-word": State(name="low-word", number="LOW", num_col=LOW_COL, num_stroke=2.4, underline=LOW_COL, unit_dy=2.5,
                      arrow=None, unit="below 40", curve=LOW_WORD_CURVE,
                      chev_col=G.RUBY, aod_num_col=L.AOD_LOW, aod_chev_col=G.RUBY, aod_underline=L.AOD_LOW),
    "high-word": State(name="high-word", number="HIGH", num_col=HIGH_COL, num_stroke=2.4, underline=HIGH_COL, unit_dy=2.5,
                       arrow=None, unit="above 400", curve=HIGH_WORD_CURVE,
                       chev_col=CHEV_HIGH, aod_num_col=L.AOD_HIGH, aod_chev_col=CHEV_HIGH, aod_underline=L.AOD_HIGH),
    "high-250": State(name="high-250", number="250", num_col=HIGH_COL, num_stroke=2.4, underline=HIGH_COL, unit_dy=2.5,
                      arrow="Flat", curve=HIGH_250_CURVE, chev_col=CHEV_HIGH,
                      aod_num_col=L.AOD_HIGH, aod_chev_col=CHEV_HIGH, aod_underline=L.AOD_HIGH),
    "high-450": State(name="high-450", number="450", num_col=HIGH_COL, num_stroke=2.4, underline=HIGH_COL, unit_dy=2.5,
                      arrow="Flat", curve=HIGH_450_CURVE, chev_col=CHEV_HIGH,
                      aod_num_col=L.AOD_HIGH, aod_chev_col=CHEV_HIGH, aod_underline=L.AOD_HIGH),
    "low-58": State(name="low-58", number="58", num_col=LOW_COL, num_stroke=2.4, underline=LOW_COL, unit_dy=2.5,
                    arrow="FortyFiveDown", curve=LOW_58_CURVE, chev_col=G.RUBY,
                    aod_num_col=L.AOD_LOW, aod_chev_col=G.RUBY, aod_underline=L.AOD_LOW),
    "in-range-132": State(name="in-range-132", number="132", arrow="Flat", curve=IN_RANGE_132_CURVE),
    "in-range-98-down": State(name="in-range-98-down", number="98", arrow="SingleDown",
                              curve=IN_RANGE_98_DOWN_CURVE),
    "urgent-low-example": State(name="urgent-low-example", number="45", arrow="FortyFiveDown",
                                urgent_low=True, num_glow=False, unit_dy=2.5,
                                aod_pill_mode="fill-dim",
                                curve=URGENT_LOW_CURVE, chev_col=G.RUBY,
                                aod_chev_col=G.RUBY),
    "window-peak-250": State(name="window-peak-250", number="168", arrow="FortyFiveDown", curve=PEAK_250_CURVE,
                             chev_col=CHEV_HIGH, aod_chev_col=CHEV_HIGH),
    "window-dip-40": State(name="window-dip-40", number="112", arrow="FortyFiveUp", curve=DIP_40_CURVE,
                           chev_col=G.RUBY, aod_chev_col=G.RUBY),
    "large-font": State(name="large-font", unit_px=26, chip_labels=False, chip_val_px=20, ax_px=17, ay_px=16,
                        xlabels=[(-2.4, "8am"), (-0.4, "10am")], extra_ticks=[-1.4]),
}


def _max_diff(a, b):
    import numpy as np
    from PIL import ImageChops
    d = ImageChops.difference(a.convert("RGBA"), b.convert("RGBA"))
    arr = np.array(d)
    return int(arr.max()) if arr.size else 0


def main():
    # default State() must match v8 / aod-v5 pixel for pixel
    import render_watchface_v8 as v8
    import render_watchface_aod_v5 as aod5
    from render_watchface import FACE, SS
    ref_a, _ = v8.render_face_v8(FACE * SS)
    ref_b, _ = aod5.render_face_aod(FACE * SS)
    got_a, _ = L.render_active(State())
    got_b, _ = L.render_aod(State())
    da, db = _max_diff(ref_a, got_a), _max_diff(ref_b, got_b)
    print(f"pixel identity  v8={da}  aod-v5={db}")
    if da or db:
        print("WARNING: default State() is not pixel-identical to v8/aod-v5")

    report = {"pixel_identity": {"v8_max_diff": da, "aod_v5_max_diff": db}}
    for key, st in STATES.items():
        a, ia = L.render_active(st)
        b, ib = L.render_aod(st)
        a450, b450 = L.down(a), L.down(b)
        a450.save(OUT / f"{key}-active-450.png")
        b450.save(OUT / f"{key}-aod-450.png")
        report[key] = {"active": ia, "aod": ib,
                       "aod_lit_percent": round(L.lit_percent(b450), 2),
                       "aod_mean_value_percent": round(L.mean_value_percent(b450), 2)}
        print(key, "kind", ia.get("glucose_kind"),
              "AOD lit %.2f%%  mean %.2f%%" % (report[key]["aod_lit_percent"], report[key]["aod_mean_value_percent"]))
    (OUT / "states-measurements.json").write_text(json.dumps(report, indent=1, default=str))


if __name__ == "__main__":
    main()
