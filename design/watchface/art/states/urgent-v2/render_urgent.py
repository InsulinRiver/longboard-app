#!/usr/bin/env python3
"""Render urgent-low v2 states (two designs) + stale state into states/urgent-v2/."""
import sys, json
from dataclasses import replace
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent.parent))
import lib_urgent as L
from lib_urgent import State
import glucose_style as G

URGENT_CURVE = [(3.0, 110), (2.4, 92), (1.8, 80), (1.2, 68), (0.7, 58), (0.35, 50), (0.0, 45)]
stale_curve = [(round(t + 0.25, 2), v) for t, v in URGENT_CURVE if t + 0.25 <= 3.0]

def urgent_state(design, value=45, age_min=2, name=None):
    return State(name=name or f"urgent-{design}", number=str(value), arrow="FortyFiveDown", urgent_low=True,
                 urgent_design=design, num_glow=False, unit_dy=5.0, fit_pad=L.U.DESIGNS[design]["fit_pad"],
                 age_min=age_min, age=f"{age_min} min", curve=URGENT_CURVE, chev_col=G.RUBY, aod_chev_col=G.RUBY)

def stale_state(design):
    """Same urgent request on a 15-min-old reading: the gate drops it -> dashes + age, no colour, no arrow."""
    req = urgent_state(design, value=45, age_min=15)
    assert L.glucose_kind(req) == "neutral" or L.glucose_kind(req) != "urgent-low"
    return State(name=f"stale-{design}", number="---", arrow=None, urgent_low=True, urgent_design=design,
                 num_glow=False, status="15 min ago", age=None, age_min=15, curve=stale_curve, curve_col="stale",
                 dot="hollow", aod_num_col=L.AOD_CREAM, iob_val="1.4 U")

if __name__ == "__main__":
    out = {}
    for design in ("gem", "open"):
        for key, st in (("urgent", urgent_state(design)), ("stale", stale_state(design))):
            a, ia = L.render_active(st); b, ib = L.render_aod(st)
            a450, b450 = L.down(a), L.down(b)
            a450.save(HERE / f"{design}-{key}-active-450.png"); b450.save(HERE / f"{design}-{key}-aod-450.png")
            out[f"{design}-{key}"] = dict(kind=ia.get("glucose_kind"), aod_lit=round(L.lit_percent(b450), 2),
                                          aod_mean=round(L.mean_value_percent(b450), 2),
                                          num_scale=ia.get("num_scale"), arrow=ia.get("arrow"), arrow_scale=ia.get("arrow_scale"),
                                          arrow_clear=ia.get("arrow_clearance_px"), arrow_mid=ia.get("arrow_mid"),
                                          number_ink=ia.get("number_ink"), geo=ia.get("urgent_geometry"), tag=ia.get("low_tag"),
                                          age_pill=ia.get("age_pill"), unit_ink=ia.get("unit_ink"), time_ink=ia.get("time_ink"))
            print(design, key, json.dumps({k: out[f"{design}-{key}"][k] for k in ("kind", "aod_lit", "aod_mean", "num_scale", "arrow_scale", "arrow_clear", "tag")}))
    (HERE / "render-measurements.json").write_text(json.dumps(out, indent=1, default=str))
