#!/usr/bin/env python3
"""Longboard official catalog generator.

Offline. The app never calls this. `--refresh` fetches official sources.
`--validate` (the default) checks the committed catalog and does not use
the network. When `catalog/official/raw/` is absent, byte checks are skipped.
Raw source files are not distributed.

Calorie check: where calories, carbohydrates, protein, and fat are all
present, |calories - (4*carbs + 4*protein + 9*fat)| must be <=
max(20 kcal, 15% of the stated calories). Fiber is not added again because
US labels already count it inside total carbohydrate. A miss is quarantined
and is not shipped. If any of those four numbers is absent, the check is
skipped and the row says so. A missing number stays missing.
"""

from __future__ import annotations

import datetime
import hashlib
import json
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / "catalog" / "official" / "raw"
ASSET = ROOT / "android" / "app" / "src" / "main" / "assets" / "nutrition" / "official" / "catalog.json"
REPORT = ROOT / "catalog" / "official" / "REPORT.txt"
CATALOG_VERSION = "2026-12-06"
EXTRACTOR_VERSION = "longboard-m1-1"
ABS_TOLERANCE_KCAL = 20
FRACTION_TOLERANCE = 0.15
UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

# Source entries are data. The extractors below are generic over a source type.
SOURCES = [
    {
        "chain_id": "wendys",
        "country": "US",
        "display_name": "Wendy's",
        "domains": ["wendys.com"],
        "source_type": "html",
        "url": "https://www.wendys.com/nutrition",
        # Public page is a UK PDF, not a US carbohydrate table. Do not ship rows.
        "ship_rows": False,
    },
    {
        "chain_id": "chick_fil_a",
        "country": "US",
        "display_name": "Chick-fil-A",
        "domains": ["chick-fil-a.com"],
        "source_type": "html",
        "url": "https://www.chick-fil-a.com/nutrition-allergens",
    },
    {
        "chain_id": "burger_king",
        "country": "US",
        "display_name": "Burger King",
        "domains": ["bk.com", "rbictg.com"],
        "source_type": "pdf",
        "url": "https://bk-use1-prod.sites.rbictg.com/nutrition/nutrition.pdf",
    },
    {
        "chain_id": "sonic",
        "country": "US",
        "display_name": "Sonic",
        "domains": ["sonicdrivein.com", "ctfassets.net"],
        "source_type": "pdf",
        "url": "https://assets.ctfassets.net/whnlxz6bna9d/665Hn9SdgyT53pJgF9cmkK/090ae5fe05d8cd9643fb98fcde32ef1a/61667-1_FEE_0926_NUTBRO_SEPTEMBER_FA_rg_WCAG.pdf",
    },
    {
        "chain_id": "mcdonalds",
        "country": "US",
        "display_name": "McDonald's",
        "domains": ["mcdonalds.com"],
        "source_type": "html",
        "url": "https://www.mcdonalds.com/dnaapp/itemList?country=US&language=en&showLiveData=true",
    },
    {
        "chain_id": "starbucks",
        "country": "US",
        "display_name": "Starbucks",
        "domains": ["starbucks.com"],
        "source_type": "html",
        "url": "https://www.starbucks.com/menu/product/407/iced/nutrition",
    },
]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def fetch(url: str) -> tuple[int, bytes]:
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "*/*"})
    try:
        with urllib.request.urlopen(req, timeout=45) as resp:
            return resp.status, resp.read()
    except urllib.error.HTTPError as err:
        return err.code, err.read()


def calorie_limit(calories: float) -> float:
    return max(ABS_TOLERANCE_KCAL, FRACTION_TOLERANCE * calories)


def calorie_status(calories, carbs, protein, fat) -> str:
    if None in (calories, carbs, protein, fat):
        return "skipped_macros_absent"
    expected = 4 * carbs + 4 * protein + 9 * fat
    if abs(expected - calories) <= calorie_limit(calories):
        return "ok"
    return "quarantine"


def num_token_present(text: str, value: float) -> bool:
    body = f"{value:g}"
    return re.search(rf"(?<![\d.]){re.escape(body)}(?:\.0+)?(?![\d.])", text) is not None


def write_raw(rel: str, data: bytes) -> str:
    path = RAW / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return sha256_bytes(data)


def row_base(source: dict, **fields) -> dict:
    out = {
        "catalog_version": CATALOG_VERSION,
        "chain_id": source["chain_id"],
        "country": source["country"],
        "item_id": fields.get("item_id") or "",
        "official_name": fields["official_name"],
        "size": fields.get("size") or "",
        "variant": fields.get("variant") or "",
        "carbs_g": fields["carbs_g"],
        "fiber_g": fields.get("fiber_g"),
        "calories_kcal": fields.get("calories_kcal"),
        "protein_g": fields.get("protein_g"),
        "fat_g": fields.get("fat_g"),
        "serving_note": fields.get("serving_note") or "",
        "source_type": source["source_type"],
        "source_url": fields["source_url"],
        "retrieved_at": CATALOG_VERSION,
        "raw_sha256": fields["raw_sha256"],
        "raw_file": fields["raw_file"],
        "name_raw_sha256": fields.get("name_raw_sha256") or "",
        "name_raw_file": fields.get("name_raw_file") or "",
        "extractor_version": EXTRACTOR_VERSION,
        "calorie_check": fields.get("calorie_check") or "skipped_macros_absent",
    }
    return out


SIZE_WORDS = {
    "junior": "jr", "jr": "jr", "jr.": "jr", "small": "small", "sm": "small",
    "medium": "medium", "med": "medium", "md": "medium", "regular": "regular", "reg": "regular",
    "large": "large", "lg": "large",
}


def size_of(short_name: str, official_name: str) -> str:
    token = short_name.strip().lower().rstrip(".")
    if token in SIZE_WORDS:
        return SIZE_WORDS[token]
    for word in re.findall(r"[a-z0-9]+", official_name.lower()):
        if word in SIZE_WORDS:
            return SIZE_WORDS[word]
    oz = re.search(r"\b(\d+)\s*(?:fl\.?\s*)?oz\b", official_name, re.I)
    if oz:
        return oz.group(1) + "oz"
    return ""


def refresh_wendys(source: dict, rows: list, quarantine: list, gaps: list) -> None:
    """Wendy's US rows are not shipped.

    https://www.wendys.com/nutrition publishes a United Kingdom nutrition PDF.
    It is not a US carbohydrate table, so no US value is copied or estimated.
    """
    gaps.append({
        "chain_id": source["chain_id"],
        "country": source["country"],
        "reason": (
            "US rows are not shipped. The public nutrition page publishes a "
            "United Kingdom PDF and no US carbohydrate table that could be "
            "matched item for item. No value was estimated."
        ),
        "source_url": source["url"],
    })
    return


def labeled_items(html: str) -> list[dict]:
    """Objects that carry a title and a labeled carbohydrate field. Generic."""
    out = []
    decoder = json.JSONDecoder()
    needle = '"Carbohydrates (g)"'
    start = 0
    seen = set()
    while True:
        idx = html.find(needle, start)
        if idx < 0:
            break
        # Walk back to the item object that owns this field list.
        brace = html.rfind('"title"', max(0, idx - 4000), idx)
        if brace < 0:
            start = idx + len(needle)
            continue
        obj_start = html.rfind("{", max(0, brace - 200), brace)
        if obj_start < 0:
            start = idx + len(needle)
            continue
        try:
            obj, _ = decoder.raw_decode(html[obj_start:])
        except json.JSONDecodeError:
            start = idx + len(needle)
            continue
        title = obj.get("title") if isinstance(obj, dict) else None
        fields = obj.get("fields") if isinstance(obj, dict) else None
        if isinstance(title, str) and isinstance(fields, list):
            key = (title, obj.get("ID"))
            if key not in seen:
                seen.add(key)
                out.append(obj)
        start = idx + len(needle)
    return out


def field_value(fields: list, label: str):
    for field in fields:
        if isinstance(field, dict) and field.get("label") == label:
            value = field.get("value")
            if isinstance(value, (int, float)) and not isinstance(value, bool):
                return float(value)
            if isinstance(value, str):
                match = re.search(r"-?\d+(?:\.\d+)?", value)
                if match and label == "Serving Size":
                    return value
                if match:
                    return float(match.group(0))
    return None


def redact_page_secrets(body: bytes) -> bytes:
    """Drop third-party site keys that an official page embeds next to the nutrition table.
    The carb numbers and item names stay. The hash is of this stored text."""
    text = body.decode("utf-8", "replace")
    text = re.sub(r'"apiKey"\s*:\s*"[^"]*"', '"apiKey":""', text)
    text = re.sub(r'"authNonce"\s*:\s*"[^"]*"', '"authNonce":""', text)
    text = re.sub(r'"reCaptchaSiteKey"\s*:\s*"[^"]*"', '"reCaptchaSiteKey":""', text)
    text = re.sub(r'"nonce"\s*:\s*"[^"]*"', '"nonce":""', text)
    text = re.sub(r'(recaptcha/api\.js\?render=)[^"&\s;]+', r'\1', text)
    return text.encode("utf-8")


def refresh_labeled_html(source: dict, rows: list, quarantine: list, gaps: list) -> None:
    status, body = fetch(source["url"])
    if status == 200:
        body = redact_page_secrets(body)
    if status != 200 or b"Carbohydrates" not in body:
        gaps.append({
            "chain_id": source["chain_id"], "country": source["country"],
            "reason": f"official page http {status}; no carbohydrate table in the body",
            "source_url": source["url"],
        })
        return
    rel = f"{source['chain_id']}-us.html"
    digest = write_raw(rel, body)
    html = body.decode("utf-8", "replace")
    items = labeled_items(html)
    if not items:
        gaps.append({
            "chain_id": source["chain_id"], "country": source["country"],
            "reason": "page fetched but no labeled carbohydrate rows",
            "source_url": source["url"],
        })
        return
    for obj in items:
        fields = obj["fields"]
        carbs = field_value(fields, "Carbohydrates (g)")
        if carbs is None:
            continue
        calories = field_value(fields, "Calories")
        protein = field_value(fields, "Protein (g)")
        fat = field_value(fields, "Fat (g)")
        fiber = field_value(fields, "Fiber (g)")
        serving = field_value(fields, "Serving Size")
        check = calorie_status(calories, carbs, protein, fat)
        built = row_base(
            source,
            item_id=str(obj.get("ID") or ""),
            official_name=obj["title"],
            size=size_of("", obj["title"]),
            carbs_g=float(carbs),
            fiber_g=None if fiber is None else float(fiber),
            calories_kcal=None if calories is None else float(calories),
            protein_g=None if protein is None else float(protein),
            fat_g=None if fat is None else float(fat),
            serving_note="" if not isinstance(serving, str) else serving,
            source_url=public_source_url(obj.get("link") or "", source["url"]),
            raw_sha256=digest,
            raw_file=rel,
            calorie_check=check,
        )
        if check == "quarantine":
            built["reason"] = "calories disagree with 4*carb + 4*protein + 9*fat"
            quarantine.append(built)
        else:
            rows.append(built)


def pdf_columns(header: str) -> list[str]:
    cols = ["calories"]
    lowered = header.lower()
    if "from fat" in lowered or "calories from" in lowered:
        cols.append("calories_from_fat")
    cols += [
        "total_fat", "saturated_fat", "trans_fat", "cholesterol", "sodium",
        "total_carb", "fiber", "sugar", "protein",
    ]
    return cols


def usable_pdf_name(name: str) -> bool:
    words = re.findall(r"[A-Za-z]{3,}", name)
    ignored = {"fl", "oz", "cup", "the", "and", "with"}
    return any(word.lower() not in ignored for word in words)


def pdf_rows(text: str) -> list[dict]:
    out = []
    number = re.compile(r"\d+(?:\.\d+)?")
    pages = re.split(r"\f", text)
    for page in pages:
        header_end = page.lower().find("protein")
        header = page[: header_end + 20] if header_end >= 0 else page[:400]
        if "carb" not in header.lower():
            continue
        cols = pdf_columns(header)
        for line in page.splitlines():
            raw_line = line.strip()
            if not raw_line or "calorie" in raw_line.lower() and "total" in raw_line.lower():
                continue
            nums = list(number.finditer(raw_line))
            if len(nums) < len(cols):
                continue
            tail = nums[-len(cols):]
            name = raw_line[: tail[0].start()].strip(" -\t|∆Δ*")
            if "<" in raw_line or not usable_pdf_name(name):
                continue
            values = [float(match.group(0)) for match in tail]
            mapped = dict(zip(cols, values))
            if "total_carb" not in mapped:
                continue
            out.append({
                "official_name": re.sub(r"\s+", " ", name),
                "line": raw_line,
                "values": mapped,
            })
    return out


def refresh_pdf(source: dict, rows: list, quarantine: list, gaps: list) -> None:
    status, body = fetch(source["url"])
    if status != 200 or not body.startswith(b"%PDF"):
        gaps.append({
            "chain_id": source["chain_id"], "country": source["country"],
            "reason": f"pdf http {status}",
            "source_url": source["url"],
        })
        return
    pdf_rel = f"{source['chain_id']}-us.pdf"
    pdf_sha = write_raw(pdf_rel, body)
    try:
        from pypdf import PdfReader
        reader = PdfReader(str(RAW / pdf_rel))
        text = "\f".join((page.extract_text() or "") for page in reader.pages)
    except Exception as err:
        gaps.append({
            "chain_id": source["chain_id"], "country": source["country"],
            "reason": f"pdf text extract failed: {err}",
            "source_url": source["url"],
        })
        return
    text_rel = f"{source['chain_id']}-us.txt"
    text_bytes = text.encode("utf-8")
    text_sha = write_raw(text_rel, text_bytes)
    extracted = pdf_rows(text)
    if not extracted:
        gaps.append({
            "chain_id": source["chain_id"], "country": source["country"],
            "reason": "pdf stored but no nutrition rows parsed",
            "source_url": source["url"],
        })
        return
    seen = {}
    for item in extracted:
        values = item["values"]
        carbs = values.get("total_carb")
        calories = values.get("calories")
        protein = values.get("protein")
        fat = values.get("total_fat")
        fiber = values.get("fiber")
        check = calorie_status(calories, carbs, protein, fat)
        name = item["official_name"]
        size = size_of("", name)
        key = (name, size)
        prior = seen.get(key)
        if prior is not None:
            if prior != carbs:
                quarantine.append({
                    "chain_id": source["chain_id"], "country": source["country"],
                    "official_name": name, "reason": f"same name has carbs {prior} and {carbs}",
                })
            continue
        seen[key] = carbs
        built = row_base(
            source,
            item_id="",
            official_name=name,
            size=size_of("", name),
            carbs_g=float(carbs),
            fiber_g=None if fiber is None else float(fiber),
            calories_kcal=None if calories is None else float(calories),
            protein_g=None if protein is None else float(protein),
            fat_g=None if fat is None else float(fat),
            serving_note="",
            source_url=source["url"],
            raw_sha256=text_sha,
            raw_file=text_rel,
            name_raw_sha256=pdf_sha,
            name_raw_file=pdf_rel,
            calorie_check=check,
        )
        built["evidence_line"] = item["line"]
        if check == "quarantine":
            built["reason"] = "calories disagree with 4*carb + 4*protein + 9*fat"
            quarantine.append(built)
        else:
            rows.append(built)


def refresh_source(source: dict, rows: list, quarantine: list, gaps: list) -> None:
    kind = source["source_type"]
    if source["chain_id"] == "wendys":
        refresh_wendys(source, rows, quarantine, gaps)
    elif kind == "pdf":
        refresh_pdf(source, rows, quarantine, gaps)
    elif kind == "html":
        refresh_labeled_html(source, rows, quarantine, gaps)
    else:
        gaps.append({"chain_id": source["chain_id"], "reason": f"no extractor for {kind}"})


def refresh(only: str | None = None) -> dict:
    if only:
        previous = load_catalog()
        rows = [row for row in previous.get("rows") or [] if row.get("chain_id") != only]
        quarantine = [row for row in previous.get("quarantine") or [] if row.get("chain_id") != only]
        gaps = [gap for gap in previous.get("gaps") or [] if gap.get("chain_id") != only]
        source = next(item for item in SOURCES if item["chain_id"] == only)
        refresh_source(source, rows, quarantine, gaps)
        return pack(rows, quarantine, gaps)
    rows: list = []
    quarantine: list = []
    gaps: list = []
    for source in SOURCES:
        refresh_source(source, rows, quarantine, gaps)
    return pack(rows, quarantine, gaps)


def pack(rows: list, quarantine: list, gaps: list) -> dict:
    chains = []
    for source in SOURCES:
        dates = sorted({
            row.get("retrieved_at")
            for row in rows
            if row.get("chain_id") == source["chain_id"] and row.get("retrieved_at")
        })
        chains.append({
            "chain_id": source["chain_id"],
            "country": source["country"],
            "display_name": source["display_name"],
            "domains": source["domains"],
            "as_of": dates[-1] if dates else None,
        })
    return {
        "catalog_version": CATALOG_VERSION,
        "extractor_version": EXTRACTOR_VERSION,
        "calorie_check": {
            "kcal_per_carb_g": 4,
            "kcal_per_protein_g": 4,
            "kcal_per_fat_g": 9,
            "abs_tolerance_kcal": ABS_TOLERANCE_KCAL,
            "fraction_tolerance": FRACTION_TOLERANCE,
            "limit": "max(abs_tolerance_kcal, fraction_tolerance * stated calories)",
            "when_macros_absent": "skip and record skipped_macros_absent; do not invent macros",
        },
        "chains": chains,
        "rows": rows,
        "quarantine": quarantine,
        "gaps": gaps,
    }


def load_catalog() -> dict:
    return json.loads(ASSET.read_text(encoding="utf-8"))


def domains_for(doc: dict, chain_id: str) -> list[str]:
    found = []
    for chain in doc.get("chains") or []:
        if chain.get("chain_id") == chain_id:
            found.extend(chain.get("domains") or [])
    return found


def valid_retrieved_at(value) -> bool:
    if not isinstance(value, str) or not re.fullmatch(r"\d{4}-\d{2}-\d{2}", value):
        return False
    try:
        datetime.date.fromisoformat(value)
    except ValueError:
        return False
    return True


def public_source_url(link: str, fallback: str) -> str:
    """Keep a per-item link only when it is not an order host."""
    candidate = (link or "").strip() or fallback
    if order_host(candidate):
        return fallback
    return candidate


def order_host(url) -> bool:
    if not isinstance(url, str) or not url.strip():
        return False
    host = (urllib.parse.urlparse(url.strip()).hostname or "").lower().strip(".")
    return host == "order" or host.startswith("order.")


def https_on_official_domain(url, domains: list[str]) -> bool:
    if not isinstance(url, str) or not url.strip():
        return False
    parsed = urllib.parse.urlparse(url.strip())
    if parsed.scheme.lower() != "https" or not parsed.hostname:
        return False
    host = parsed.hostname.lower()
    for domain in domains:
        clean = str(domain).strip().lower().strip(".")
        if clean and (host == clean or host.endswith("." + clean)):
            return True
    return False


def link_date_ok(row: dict, domains: list[str]) -> bool:
    note = str(row.get("provenance_note") or "").strip()
    if not note or not valid_retrieved_at(row.get("retrieved_at")):
        return False
    return https_on_official_domain(row.get("source_url"), domains)


def validate_catalog(doc: dict) -> list[str]:
    errors = []
    required = [
        "catalog_version", "chain_id", "country", "official_name", "carbs_g",
        "source_type", "source_url", "retrieved_at", "raw_sha256", "raw_file", "extractor_version",
    ]
    seen = set()
    for index, row in enumerate(doc.get("rows") or []):
        where = f"row {index} {row.get('chain_id')} {row.get('official_name')}"
        link_date = not str(row.get("raw_sha256") or "").strip() and link_date_ok(row, domains_for(doc, row.get("chain_id")))
        required_here = [key for key in required if not (link_date and key in ("raw_sha256", "raw_file"))]
        for key in required_here:
            if row.get(key) in (None, ""):
                errors.append(f"{where}: missing {key}")
        if row.get("country") not in ("US",):
            errors.append(f"{where}: country must be part of the key")
        if order_host(row.get("source_url")):
            errors.append(f"{where}: source url uses an order host")
        if not https_on_official_domain(row.get("source_url"), domains_for(doc, row.get("chain_id"))):
            errors.append(f"{where}: source url is not https on an official domain")
        if link_date:
            carbs = row.get("carbs_g")
            if not isinstance(carbs, (int, float)):
                errors.append(f"{where}: carbs_g is not a number")
            else:
                check = calorie_status(row.get("calories_kcal"), row.get("carbs_g"), row.get("protein_g"), row.get("fat_g"))
                if check == "quarantine":
                    errors.append(f"{where}: calorie check would quarantine this shipped row")
                if check == "skipped_macros_absent" and row.get("calorie_check") not in ("skipped_macros_absent", None, ""):
                    errors.append(f"{where}: calorie check label does not match missing macros")
            ident = (row.get("chain_id"), row.get("country"), row.get("item_id"), row.get("official_name"), row.get("size"))
            if ident in seen:
                errors.append(f"{where}: duplicate key")
            seen.add(ident)
            continue
        if not RAW.is_dir():
            carbs = row.get("carbs_g")
            if not isinstance(carbs, (int, float)):
                errors.append(f"{where}: carbs_g is not a number")
            else:
                check = calorie_status(row.get("calories_kcal"), row.get("carbs_g"), row.get("protein_g"), row.get("fat_g"))
                if check == "quarantine":
                    errors.append(f"{where}: calorie check would quarantine this shipped row")
                if check == "skipped_macros_absent" and row.get("calorie_check") not in ("skipped_macros_absent", None, ""):
                    errors.append(f"{where}: calorie check label does not match missing macros")
            ident = (row.get("chain_id"), row.get("country"), row.get("item_id"), row.get("official_name"), row.get("size"))
            if ident in seen:
                errors.append(f"{where}: duplicate key")
            seen.add(ident)
            continue
        raw_path = RAW / row.get("raw_file", "")
        if not raw_path.is_file():
            errors.append(f"{where}: raw file missing")
            continue
        raw_bytes = raw_path.read_bytes()
        digest = sha256_bytes(raw_bytes)
        if digest != row.get("raw_sha256"):
            errors.append(f"{where}: raw sha256 mismatch")
        text = raw_bytes.decode("utf-8", "replace")
        carbs = row.get("carbs_g")
        if not isinstance(carbs, (int, float)):
            errors.append(f"{where}: carbs_g is not a number")
            continue
        if row.get("source_type") == "api":
            if not num_token_present(text, float(carbs)):
                errors.append(f"{where}: carb number not in api json")
            if row.get("item_id") and row["item_id"] not in row.get("source_url", ""):
                errors.append(f"{where}: item id not in source url")
            name_file = RAW / (row.get("name_raw_file") or "")
            if not name_file.is_file() or sha256_bytes(name_file.read_bytes()) != row.get("name_raw_sha256"):
                errors.append(f"{where}: menu excerpt hash mismatch")
            else:
                menu = name_file.read_text(encoding="utf-8", errors="replace")
                if row["official_name"] not in menu or row.get("item_id", "") not in menu:
                    errors.append(f"{where}: name and id not both in the menu excerpt")
        else:
            evidence = row.get("evidence_line") or ""
            if evidence:
                if evidence not in text:
                    errors.append(f"{where}: evidence line not in stored text")
                flat_name = re.sub(r"\s+", " ", row["official_name"]).strip()
                flat_line = re.sub(r"\s+", " ", evidence).strip()
                if flat_name not in flat_line or not num_token_present(evidence, float(carbs)):
                    errors.append(f"{where}: name and carb not on the same stored line")
            elif row["official_name"] not in text or not num_token_present(text, float(carbs)):
                errors.append(f"{where}: name or carb missing from stored source")
            name_file = row.get("name_raw_file") or ""
            if name_file:
                pdf = RAW / name_file
                if not pdf.is_file() or sha256_bytes(pdf.read_bytes()) != row.get("name_raw_sha256"):
                    errors.append(f"{where}: pdf hash mismatch")
        check = calorie_status(row.get("calories_kcal"), row.get("carbs_g"), row.get("protein_g"), row.get("fat_g"))
        if check == "quarantine":
            errors.append(f"{where}: calorie check would quarantine this shipped row")
        if check == "skipped_macros_absent" and row.get("calorie_check") not in ("skipped_macros_absent", None, ""):
            errors.append(f"{where}: calorie check label does not match missing macros")
        ident = (row["chain_id"], row["country"], row.get("item_id"), row["official_name"], row.get("size"))
        if ident in seen:
            errors.append(f"{where}: duplicate key")
        seen.add(ident)
    return errors


def write_outputs(doc: dict) -> None:
    ASSET.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(doc, ensure_ascii=False, indent=1) + "\n"
    ASSET.write_text(text, encoding="utf-8")
    counts = {}
    for row in doc["rows"]:
        counts[row["chain_id"]] = counts.get(row["chain_id"], 0) + 1
    lines = [
        "Longboard official catalog",
        f"catalog_version {doc['catalog_version']}",
        f"extractor_version {doc['extractor_version']}",
        f"retrieved_at {CATALOG_VERSION}",
        f"rows {len(doc['rows'])}",
        f"quarantine {len(doc['quarantine'])}",
        f"gaps {len(doc['gaps'])}",
        "calorie_check max(20 kcal, 15% of stated calories) against 4*carb+4*protein+9*fat",
        "chains:",
    ]
    shipped = {row["chain_id"] for row in doc["rows"]}
    for source in SOURCES:
        chain = source["chain_id"]
        if chain in shipped:
            lines.append(f"  {chain} {source['country']} rows {counts.get(chain, 0)} type {source['source_type']}")
        else:
            lines.append(f"  {chain} {source['country']} NO ROWS")
    lines.append("gap reasons:")
    for gap in doc["gaps"]:
        lines.append("  " + json.dumps(gap, ensure_ascii=False))
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    REPORT.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main(argv: list[str]) -> int:
    refresh_mode = "--refresh" in argv
    only = None
    if "--chain" in argv:
        only = argv[argv.index("--chain") + 1]
    if refresh_mode:
        doc = refresh(only)
        errors = validate_catalog(doc)
        if errors:
            print("refresh produced a catalog that failed validation:")
            for err in errors[:40]:
                print(err)
            return 1
        write_outputs(doc)
        print(REPORT.read_text(encoding="utf-8"))
        return 0
    if not ASSET.is_file():
        print("catalog missing; run with --refresh")
        return 1
    doc = load_catalog()
    errors = validate_catalog(doc)
    if errors:
        for err in errors:
            print(err)
        return 1
    print(f"catalog ok rows={len(doc.get('rows') or [])} quarantine={len(doc.get('quarantine') or [])}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
