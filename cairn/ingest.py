"""Receipt ingest: clean an email body and save it locally with card data stripped.

No network here. Emails are fetched by the agent through the read-only Gmail
connector and handed to this module as files.
"""
from __future__ import annotations

import html
import json
import re
from pathlib import Path

DATA = Path(__file__).resolve().parent.parent / "data"
RECEIPTS = DATA / "receipts"

_INVISIBLE = re.compile(r"[\u034f\u200b\u200c\u200d\ufeff\u00a0\u2007\u00ad\u2060]+")
_URL = re.compile(r"\(?\s*https?://\S+\s*\)?")
_CARD_BRANDS = r"(visa|mastercard|master card|mc|amex|american express|discover|debit|credit|card|apple ?pay|google ?pay|paypal|gift ?card)"
# Masked card numbers like XXXX-XXXX-0000 / ****0000
_MASKED = re.compile(r"(?:[xX*•]{2,}[\s-]*){1,4}\d{2,4}|(?:ending|ends)\s*(?:in|with)?\s*:?\s*\d{2,4}", re.I)
# Any 12-19 digit run (a full card number) with optional spaces/dashes
_FULL_PAN = re.compile(r"\b(?:\d[ -]?){12,19}\b")
_PAY_LINE = re.compile(rf"^.*\b{_CARD_BRANDS}\b.*\d.*$", re.I | re.M)

REDACTED = "[payment redacted]"


_PAY_LABEL = re.compile(
    r"^(payment( method| details)?|paid with|card type|authorization|auth code|account/card number|"
    r"approved amount|merchant id|sequence number|balance)\s*:?", re.I)


def drop_payment_blocks(text: str) -> str:
    """Drop payment label lines AND the value line right after a bare label (e.g. 'Payment:' then 'VISA ...')."""
    out, skip_next = [], False
    for line in text.splitlines():
        if skip_next:
            skip_next = False
            # Only skip the value line if it is not obviously a new section/item header.
            if line and not line.startswith("*"):
                continue
        m = _PAY_LABEL.match(line)
        if m:
            rest = line[m.end():].strip()
            skip_next = rest == ""
            continue
        out.append(line)
    return "\n".join(out)


def strip_payment(text: str) -> str:
    """Remove card numbers, masked card digits, and payment-brand lines."""
    # Inline "Paid with" (e.g. "$9.00 Paid with" + next line "GOOGLE_PAY"): drop label and method line.
    text = re.sub(r"[ \t]*\bPaid with\b[^\n]*(\n[A-Z][A-Z_ ]{1,30}(?=\n|$))?", " " + REDACTED, text)
    text = drop_payment_blocks(text)
    text = _MASKED.sub(REDACTED, text)
    text = _PAY_LINE.sub(REDACTED, text)
    # Any line still naming a card brand next to a redaction is dropped whole.
    text = re.sub(r"(?im)^[^\n]*\b(visa|mastercard|amex|american express|discover)\b[^\n]*\[payment redacted\][^\n]*$", REDACTED, text)
    # Full PANs: only replace runs that are not plain order numbers? We cannot tell,
    # so we replace runs of 15+ digits containing separators, and 16-19 plain digits.
    text = re.sub(r"\b\d{4}[ -]\d{4}[ -]\d{4}[ -]\d{1,7}\b", REDACTED, text)
    text = re.sub(r"\b\d{16,19}\b", REDACTED, text)
    return text


def clean(text: str) -> str:
    """Drop tracking links and invisible padding, collapse whitespace, strip payment."""
    text = html.unescape(text)
    text = _INVISIBLE.sub(" ", text)
    text = _URL.sub(" ", text)
    text = re.sub(r"<br\s*/?>", "\n", text)
    text = re.sub(r"[ \t]+", " ", text)
    text = "\n".join(line.strip() for line in text.splitlines())
    text = re.sub(r"\n{2,}", "\n", text)
    return strip_payment(text).strip()


def html_to_text(h: str) -> str:
    """Very small HTML-to-text: drop style/script, turn block ends into newlines, drop tags."""
    h = re.sub(r"(?is)<(style|script|head)[^>]*>.*?</\1>", "", h)
    h = re.sub(r"(?i)<br\s*/?>|</(p|div|tr|td|li|h\d)>", "\n", h)
    return re.sub(r"<[^>]+>", " ", h)


def save_receipt(msg: dict, out_dir: Path = RECEIPTS) -> Path:
    """Save one email (dict from the Gmail read tool) as cleaned JSON. Idempotent by message id."""
    out_dir.mkdir(parents=True, exist_ok=True)
    rec = {
        "message_id": msg["id"],
        "from": msg.get("from", ""),
        "subject": msg.get("subject", ""),
        "date_utc": msg.get("date", ""),
        # Prefer the HTML part when we fetched it (Sonic's plain-text part drops item names).
        "body": clean(html_to_text(msg["htmlBody"]) if msg.get("htmlBody") else msg.get("body", "")),
        "truncated": msg.get("truncated", False),
    }
    path = out_dir / f"{msg['id']}.json"
    path.write_text(json.dumps(rec, indent=1, ensure_ascii=False), encoding="utf-8")
    return path
