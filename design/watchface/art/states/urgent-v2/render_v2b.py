#!/usr/bin/env python3
"""Render gem v2b states (LOW-flag, 10-min dim, future test) and re-render
the numeric urgent face with the enlarged LOW chip. Open is not updated."""
import sys, json
from pathlib import Path
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent.parent))
import lib_urgent as L
from lib_urgent import State
import urgent_v2 as U
import glucose_style as G

URGENT_CURVE = [(3.0, 110), (2.4, 92), (1.8, 80), (1.2, 68), (0.7, 58), (0.35, 50), (0.0, 45)]
LOW_WORD_CURVE = [(3.0, 110), (2.2, 90), (1.5, 66), (1.0, 50), (0.5, 42), (0.0, 36)]
stale_curve = [(round(t + 0.25, 2), v) for t, v in URGENT_CURVE if t + 0.25 <= 3.0]


def urgent_state(design="gem", value=45, age_min=2, name=None):
    return State(name=name or f"urgent-{design}", number=str(value), arrow="FortyFiveDown",
                 urgent_low=True, urgent_design=design, num_glow=False, unit_dy=5.0,
                 fit_pad=U.DESIGNS[design]["fit_pad"], age_min=age_min, age=f"{age_min} min",
                 curve=URGENT_CURVE, chev_col=G.RUBY, aod_chev_col=G.RUBY)


def lowflag_state(design="gem", age_min=2, sensor_low_limit=None):
    """Sensor's own LOW flag. Hero is the word LOW, never a number.
    Arrow is hidden: the existing low-word state (states/low-word-*-450.png) sets
    arrow=None, and we keep that gate.

    sensor_low_limit is optional and sensor-provided. Default None = no 'below N'
    caption; the unit row is the normal unit (mg/dL) plus age. Passing a limit
    (the sensor's real low bound) would add a 'below N' caption — we do not
    hard-code a number here.
    """
    from render_watchface import UNIT
    caption = U.low_limit_caption(sensor_low_limit)
    return State(name=f"lowflag-{design}", number="LOW", arrow=None, urgent_low=True,
                 urgent_design=design, num_glow=False, unit_dy=5.0,
                 unit=caption or UNIT,
                 sensor_low_limit=sensor_low_limit,
                 fit_pad=U.DESIGNS[design]["fit_pad"], age_min=age_min,
                 age=f"{age_min} min", curve=LOW_WORD_CURVE, chev_col=G.RUBY, aod_chev_col=G.RUBY)


def dim10_state(design="gem"):
    return urgent_state(design, value=45, age_min=10, name=f"dim10-{design}")


def future_state(design="gem"):
    """Reading time later than now. Plate must not appear."""
    return State(name=f"future-{design}", number="45", arrow="FortyFiveDown", urgent_low=True,
                 urgent_design=design, num_glow=False, unit_dy=5.0, future=True, age_min=-3,
                 age=None, curve=URGENT_CURVE, chev_col=G.RUBY, aod_chev_col=G.RUBY)


def stale_state(design="gem"):
    return State(name=f"stale-{design}", number="---", arrow=None, urgent_low=True,
                 urgent_design=design, num_glow=False, status="15 min ago", age=None, age_min=15,
                 curve=stale_curve, curve_col="stale", dot="hollow", aod_num_col=L.AOD_CREAM)


def save(st, stem, dest):
    a, ia = L.render_active(st)
    b, ib = L.render_aod(st)
    a450, b450 = L.down(a), L.down(b)
    a450.save(dest / f"{stem}-active-450.png")
    b450.save(dest / f"{stem}-aod-450.png")
    rec = dict(kind=ia.get("glucose_kind"), aod_kind=ib.get("glucose_kind"),
               aod_lit=round(L.lit_percent(b450), 2), aod_mean=round(L.mean_value_percent(b450), 2),
               num_scale=ia.get("num_scale"), arrow=ia.get("arrow"),
               arrow_scale=ia.get("arrow_scale"), arrow_clear=ia.get("arrow_clearance_px"),
               number_ink=ia.get("number_ink"), geo=ia.get("urgent_geometry"),
               tag=ia.get("low_tag"), age_pill=ia.get("age_pill"),
               unit_ink=ia.get("unit_ink"), time_ink=ia.get("time_ink"),
               badge_dim=ia.get("badge_dim"), unit=st.unit, status=st.status,
               age=st.age, age_min=st.age_min, number=st.number, future=st.future)
    print(stem, rec["kind"], "aod_lit", rec["aod_lit"], "dim", rec["badge_dim"],
          "tag", rec["tag"], "num_scale", rec["num_scale"])
    return rec


if __name__ == "__main__":
    out = {}
    dest = HERE
    for design in ("gem",):
        out[f"{design}-urgent"] = save(urgent_state(design), f"{design}-urgent", dest)
        out[f"{design}-lowflag"] = save(lowflag_state(design), f"{design}-lowflag", dest)
        out[f"{design}-10min"] = save(dim10_state(design), f"{design}-10min", dest)
        out[f"{design}-stale"] = save(stale_state(design), f"{design}-stale", dest)
        # future: still render so we can prove the plate is absent
        out[f"{design}-future"] = save(future_state(design), f"{design}-future", dest)
    (HERE / "render-v2b-measurements.json").write_text(json.dumps(out, indent=1, default=str))
