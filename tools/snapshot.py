"""Move fetched official nutrition sources into data/nutrition_sources/<chain>/ and write manifest.json
(URL, retrieval date, sha256 of raw file and of extracted text). Run once; re-running overwrites the manifest."""
import hashlib, json, os, shutil, sys
sys.path.insert(0, os.path.dirname(__file__))
from page_text import page_text
ROOT = os.path.join(os.path.dirname(__file__), "..", "data", "nutrition_sources")
P = os.path.join(ROOT, "_probe")
RETRIEVED = "2026-10-26"
SOURCES = [  # (id, chain, probe file, official URL, kind)
 ("sonic_2026_09_pdf", "sonic", "d4e154", "https://assets.ctfassets.net/whnlxz6bna9d/665Hn9SdgyT53pJgF9cmkK/090ae5fe05d8cd9643fb98fcde32ef1a/61667-1_FEE_0926_NUTBRO_SEPTEMBER_FA_rg_WCAG.pdf", "pdf"),
 ("bk_2022_11_pdf", "burger_king", "55917e", "https://bk-use1-prod.sites.rbictg.com/nutrition/nutrition.pdf", "pdf"),
 ("cfa_nutrition_allergens", "chick_fil_a", "7ac72a", "https://www.chick-fil-a.com/nutrition-allergens", "html"),
 ("sbux_iced_caffe_latte", "starbucks", "sbux_n.html", "https://www.starbucks.com/menu/product/407/iced/nutrition", "html"),
]
# Wendy's US rows are not snapshotted. The public nutrition page is not a US carbohydrate table.
for slug in ["mcdouble","chicken-mcnuggets-10-piece","chicken-mcnuggets-20-piece","spicy-chicken-mcnuggets-20-piece",
             "small-french-fries","medium-french-fries","large-french-fries","diet-coke-large","tangy-barbeque-sauce","quarter-pounder-with-cheese"]:
    SOURCES.append((f"mcd_{slug}", "mcdonalds", f"p_{slug}.html", f"https://www.mcdonalds.com/us/en-us/product/{slug}.html", "html"))
sha = lambda b: hashlib.sha256(b).hexdigest()
manifest = {}
for sid, chain, probe, url, kind in SOURCES:
    d = os.path.join(ROOT, chain); os.makedirs(d, exist_ok=True)
    raw = os.path.join(d, sid + "." + kind)
    if os.path.exists(os.path.join(P, probe)): shutil.copyfile(os.path.join(P, probe), raw)
    txt = os.path.join(d, sid + ".txt")
    if kind == "pdf":   # PDF text is made by hand beforehand (`pdftotext -layout X.pdf X.txt`); this tool runs no programs
        if not os.path.exists(txt): raise SystemExit("make the text first: pdftotext -layout " + raw + " " + txt)
    elif kind == "json": shutil.copyfile(raw, txt)       # an official JSON reply is already plain text
    else: open(txt, "w").write(page_text(raw))
    manifest[sid] = {"chain": chain, "url": url, "retrieved": RETRIEVED, "kind": kind,
                     "raw_file": os.path.relpath(raw, ROOT), "text_file": os.path.relpath(txt, ROOT),
                     "sha256_raw": sha(open(raw, "rb").read()), "sha256_text": sha(open(txt, "rb").read())}
json.dump(manifest, open(os.path.join(ROOT, "manifest.json"), "w"), indent=1)
print(len(manifest), "sources")
