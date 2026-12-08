#!/usr/bin/env python3
"""Hot-rod gem plate variant: same geometry/rules as gem, candy-red plate + silver frame."""
import sys, json
from pathlib import Path
HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
sys.path.insert(0, str(ROOT)); sys.path.insert(0, str(ROOT.parent.parent))
import lib_urgent as L
import render_v2b as R

if __name__ == "__main__":
    out = {}
    for key, st, stem in (
        ("urgent", R.urgent_state("hotrod"), "hotrod-urgent"),
        ("lowflag", R.lowflag_state("hotrod"), "hotrod-lowflag"),
        ("10min", R.dim10_state("hotrod"), "hotrod-10min"),
        ("stale", R.stale_state("hotrod"), "hotrod-stale"),
        ("future", R.future_state("hotrod"), "hotrod-future"),
    ):
        out[key] = R.save(st, stem, HERE)
    (HERE / "render-measurements.json").write_text(json.dumps(out, indent=1, default=str))
