"""Build data/nutrition/nutrition.json from saved official snapshots ONLY.
Every number is pulled by regex from the snapshot and stored with the exact evidence string;
tests re-check that the evidence appears verbatim in the snapshot and contains the number."""
import json, os, re
ROOT = os.path.join(os.path.dirname(__file__), "..", "data")
M = json.load(open(os.path.join(ROOT, "nutrition_sources", "manifest.json")))
def text(sid): return open(os.path.join(ROOT, "nutrition_sources", M[sid]["text_file"]), encoding="utf-8").read()
def raw(sid): return open(os.path.join(ROOT, "nutrition_sources", M[sid]["raw_file"]), encoding="utf-8", errors="ignore").read()
rows = []
def add(key, chain, name, sid, carbs, fiber, ev_c, ev_f, note=""):
    rows.append(dict(key=key, chain=chain, source_item=name, source_id=sid, carbs_g=carbs, fiber_g=fiber,
                     evidence_carbs=ev_c, evidence_fiber=ev_f, note=note))
# McDonald's product pages: "32grams Total Carbs" / "Dietary Fiber: 2g"
for key, slug in [("mcd.mcdouble","mcdouble"),("mcd.nuggets10","chicken-mcnuggets-10-piece"),("mcd.nuggets20","chicken-mcnuggets-20-piece"),
                  ("mcd.spicy_nuggets20","spicy-chicken-mcnuggets-20-piece"),("mcd.fries_small","small-french-fries"),
                  ("mcd.fries_medium","medium-french-fries"),("mcd.fries_large","large-french-fries"),("mcd.diet_coke_large","diet-coke-large"),
                  ("mcd.tangy_bbq","tangy-barbeque-sauce"),("mcd.qpc","quarter-pounder-with-cheese")]:
    sid = "mcd_" + slug; t = text(sid)
    c = re.search(r"(\d+(?:\.\d+)?)grams Total Carbs", t); f = re.search(r"Dietary Fiber: (\d+(?:\.\d+)?)g", t)
    add(key, "mcdonalds", slug, sid, float(c.group(1)), float(f.group(1)) if f else None, c.group(0), f.group(0) if f else None,
        "" if f else "fiber not shown on page")
# PDFs: whitespace-collapsed row; column order (cal..carb, fiber..) checked by hand against header block, needs_review
def pdf_row(sid, label, carb_idx, fiber_idx):
    for line in text(sid).splitlines():
        s = re.sub(r"\s+", " ", line).strip()
        if s.startswith(label + " ") or s == label:
            nums = s[len(label):].split()
            return s, line, nums[carb_idx], nums[fiber_idx]
    raise SystemExit("missing " + label)
def pdf_add(key, chain, sid, label, ci, fi, note):
    s, line, c, f = pdf_row(sid, label, ci, fi)
    if not re.fullmatch(r"\d+(\.\d+)?", c): raise SystemExit("non-numeric carb " + label)
    add(key, chain, label, sid, float(c), float(f) if re.fullmatch(r"\d+(\.\d+)?", f) else None, line.strip(), line.strip(), note)
BKN = "BK official PDF dated NOVEMBER 2022 (newest official US BK file found); may be stale"
# BK columns after name: cal, cal_from_fat, fat, sat, trans, chol, sodium, CARB(7), FIBER(8), sugar, protein
for key, label in [("bk.bacon_double_cheeseburger","Bacon Double Cheeseburger"),("bk.nuggets20","Chicken Nuggets- 20pc"),
                   ("bk.fries_small","French Fries - small*"),("bk.fries_large","French Fries - large*"),
                   ("bk.bbq_sauce","Barbecue Dipping Sauce (1 oz)"),("bk.ranch_sauce","Ranch Dipping Sauce (1 oz)"),
                   ("bk.zesty_sauce","Zesty Onion Ring Dipping Sauce (1 oz)"),("bk.honey_mustard_sauce","Honey Mustard Dipping Sauce (1oz)")]:
    pdf_add(key, "burger_king", "bk_2022_11_pdf", label, 7, 8, BKN)
# Sonic columns after name: cal, fat, sat, trans, chol, sodium, CARB(6), FIBER(7), sugar, protein
SN = "Sonic official brochure, September 2026"
for key, label in [("sonic.aa_smasher_triple","ALL-AMERICAN SONIC SMASHER ™ (TRIPLE)"),("sonic.diet_cherry_limeade_rt44","DIET CHERRY LIMEADE RT 44®"),
                   ("sonic.diet_coke_rt44","DIET COKE ® RT 44®"),("sonic.cherry_addin_rt44_upper_bound","CHERRY ADD-IN RT 44®"),("sonic.bacon_addon","BACON"),
                   ("sonic.lime_addin_rt44","LIME ADD-IN RT 44®")]:
    pdf_add(key, "sonic", "sonic_2026_09_pdf", label, 6, 7, SN)
# Chick-fil-A: JSON objects embedded in the official page
r = raw("cfa_nutrition_allergens"); dec = json.JSONDecoder()
for key, title in [("cfa.spicy_chicken_sandwich","Spicy Chicken Sandwich"),("cfa.mac_medium","Medium Mac & Cheese"),
                   ("cfa.mac_small","Small Mac & Cheese"),("cfa.chicken_waffles_spicy","Chicken & Waffles Sandwich w/ Spicy Filet"),
                   ("cfa.classic_syrup","Classic Syrup")]:
    for m in re.finditer(r'\{"ID":\d+,"title":' + re.escape(json.dumps(title)), r):
        o, _ = dec.raw_decode(r, m.start()); f = {x["label"]: x["value"] for x in o.get("fields", []) if isinstance(x, dict) and "label" in x}
        if "Carbohydrates (g)" in f: break
    ec = '"label":"Carbohydrates (g)","value":%s' % f["Carbohydrates (g)"]; ef = '"label":"Fiber (g)","value":%s' % f["Fiber (g)"]
    add(key, "chick_fil_a", title, "cfa_nutrition_allergens", float(f["Carbohydrates (g)"]), float(f["Fiber (g)"]), ec, ef,
        "serving " + f.get("Serving Size", "?") + "; evidence is in raw page JSON (generic label string, item located by title)")
t = text("sbux_iced_caffe_latte"); c = re.search(r"Total Carbohydrates (\d+) g", t); f = re.search(r"Dietary Fiber (\d+) g", t)
add("sbux.iced_latte_grande", "starbucks", "Iced Caffè Latte Grande 16 fl oz (default milk)", "sbux_iced_caffe_latte",
    float(c.group(1)), float(f.group(1)), c.group(0), f.group(0), "page default recipe (2% milk); receipt shows no milk change")
# Wendy's US numbers are not built here. The public nutrition page is not a US
# carbohydrate table that can be matched item for item, and no value is estimated.
json.dump(rows, open(os.path.join(ROOT, "nutrition", "nutrition.json"), "w"), indent=1, ensure_ascii=False)
for x in rows: print(f'{x["key"]:32} {x["carbs_g"]:>6} {x["fiber_g"]}')
