"""Per-chain receipt parsers: saved, already-cleaned receipt text -> Order.
A chain we cannot parse is reported (ParseError), never guessed."""
import re
from collections import Counter
from datetime import datetime, timezone
from zoneinfo import ZoneInfo
from .models import Item, Modifier, Order

TZ = ZoneInfo("America/Boise")   # example zone (Mountain time) for receipts that do not name one
PRICE = re.compile(r"^\+?\s*-?\$\d+(\.\d+)?$")

class ParseError(Exception):
    pass

def chain_of(sender: str) -> str | None:
    s = sender.lower()
    for key, chain in [("mcdonalds", "mcdonalds"), ("wendys", "wendys"), ("chick-fil-a", "chick_fil_a"), ("chickfila", "chick_fil_a"),
                       ("burgerking", "burger_king"), ("bk.com", "burger_king"), ("sonic", "sonic"), ("starbucks", "starbucks")]:
        if key in s:
            return chain
    return None

def _lines(body):
    return [l.strip() for l in body.splitlines() if l.strip()]

def _email_local(rec):
    return datetime.strptime(rec["date_utc"], "%Y-%m-%dT%H:%M:%SZ").replace(tzinfo=timezone.utc).astimezone(TZ)

def _mod(text):
    t = text.lstrip("•").strip()
    low = t.lower()
    if low.startswith(("no ", "remove ")):
        return Modifier(text=t, action="remove")
    if low.startswith(("add ", "extra ", "regular ")) or "sauce" in low or "dip" in low or "syrup" in low:
        return Modifier(text=t, action="add")
    return Modifier(text=t, action="choice")

def _merge_counts(mods):
    c = Counter(m.text for m in mods); seen = []; out = []
    for m in mods:
        if m.text not in seen:
            seen.append(m.text); out.append(m.model_copy(update={"count": c[m.text]}))
    return out

def parse_mcdonalds(rec):
    L = _lines(rec["body"])
    i = next(k for k, l in enumerate(L) if l.startswith("Order#"))
    order_no = L[i].split("#", 1)[1].strip()
    when = datetime.strptime(L[i + 1] + " " + L[i + 2], "%m/%d/%Y %I:%M:%S %p").replace(tzinfo=TZ)
    store = L[i + 3] + ", " + L[i + 4]
    end = next(k for k, l in enumerate(L) if l == "Subtotal")
    qty_idx = [k for k in range(i, end) if re.fullmatch(r"Qty \d+", L[k])]
    items = []
    for n, q in enumerate(qty_idx):
        name_k = q - 1 if L[q - 1] != "1P" else q - 2
        stop = (qty_idx[n + 1] - 1) if n + 1 < len(qty_idx) else end
        if n + 1 < len(qty_idx) and L[qty_idx[n + 1] - 1] == "1P":
            stop -= 1
        mods = [_mod(l) for l in L[q + 2:stop] if re.match(r"^(NO|ADD|EXTRA|LIGHT)\b", l) or "Sauce" in l]
        name = re.sub(r"^\d{3}-\d{3}-\d{4}\s*", "", L[name_k])   # phone line sometimes runs into the first item name
        items.append(Item(name=name, qty=int(L[q].split()[1]), modifiers=_merge_counts(mods)))
    return Order(message_id=rec["message_id"], chain="mcdonalds", store=store, local_time=when, time_source="receipt",
                 order_number=order_no, items=items)

def parse_wendys(rec):
    L = _lines(rec["body"])
    d = L.index("Date:"); when = datetime.strptime(L[d + 1], "%m/%d/%y %I:%M %p").replace(tzinfo=TZ)
    order_no = L[L.index("Order Number:") + 1]
    store = "Wendy's #" + L[L.index("Wendy's Restaurant #:") + 1] + ", " + L[L.index("Wendy's Restaurant #:") + 3]
    k = L.index("Order Summary") + 1; items = []
    while k < len(L) and L[k] not in ("Discount", "Subtotal"):
        if re.fullmatch(r"\d+", L[k]):
            qty, name = int(L[k]), L[k + 1]
            if k + 2 < len(L) and re.fullmatch(r"\(\$[\d.]+\)", L[k + 2]):   # "(unit price)" marks a real item
                items.append(Item(name=name, qty=qty)); k += 4; continue
            if items:                                                        # "1 | No mayo | $0.00" is a modifier
                items[-1].modifiers.append(_mod(name))
            k += 3; continue
        k += 1
    return Order(message_id=rec["message_id"], chain="wendys", store=store, local_time=when, time_source="receipt",
                 order_number=order_no, items=items)

def parse_chick_fil_a(rec):
    L = _lines(rec["body"])
    m = next(re.search(r"(\d{2}/\d{2}/\d{4}) Order number: (\d+)", l) for l in L if "Order number:" in l)
    r = L.index("Restaurant"); store = L[r + 1]
    start = next(k for k, l in enumerate(L) if l.startswith("Item Name")) + 1
    items = []; meal = None
    for k in range(start, len(L)):
        l = L[k]
        if l.startswith(("Subtotal", "Discounts", "Tax", "Total")):
            break
        if k + 1 < len(L) and re.fullmatch(r"\d+ \$[\d.]+", L[k + 1]):        # "Name" then "1 $9.69" = top-level item
            name = l.replace("Chick-fil-A® ", "")
            meal = name if name.endswith("Meal") else None
            items.append(Item(name=name, qty=int(L[k + 1].split()[0]))); continue
        if re.fullmatch(r"\d+ \$[\d.]+", l):
            continue
        sm = re.fullmatch(r"(.+?) (\d+)( \$[\d.]+)?", l)
        if not sm or not items:
            continue
        sub = sm.group(1)
        if meal and not sub.lower().startswith(("remove", "no ", "add")):
            items.append(Item(name=sub, qty=int(sm.group(2)), parent=meal))       # meal component
        else:
            items[-1].modifiers.append(_mod(sub))
    # CFA body carries only the date; the time comes from when the receipt email was sent.
    when = _email_local(rec)
    return Order(message_id=rec["message_id"], chain="chick_fil_a", store=store, local_time=when, time_source="email_sent_time",
                 order_number=m.group(2), items=items)

def parse_burger_king(rec):
    L = _lines(rec["body"])
    a = L.index("located at") if "located at" in L else next(k for k, l in enumerate(L) if l.endswith("located at"))
    store = L[a + 1].rstrip(".")
    k = next(j for j in range(a, len(L)) if L[j].startswith("five!")) + 1
    items = []
    while k < len(L) and L[k] != "Subtotal":
        if re.fullmatch(r"\d+", L[k]):
            qty = int(L[k]); j = k + 1; block = []
            while j < len(L) and not PRICE.match(L[j]):
                block.append(L[j]); j += 1
            if "Combo Item" in block:                        # "Free Any Size Fries / Combo Item / Large French Fries"
                block = block[block.index("Combo Item") + 1:]
            items.append(Item(name=block[0], qty=qty, modifiers=_merge_counts([_mod(x) for x in block[1:]])))
            k = j + 1; continue
        k += 1
    # BK receipts print no order time or order number; use the email's sent time.
    return Order(message_id=rec["message_id"], chain="burger_king", store=store, local_time=_email_local(rec),
                 time_source="email_sent_time", order_number=None, items=items)

def parse_sonic(rec):
    L = _lines(rec["body"])
    p = next(l for l in L if l.startswith("Pickup Date & Time:"))
    when = datetime.strptime(p.split(":", 1)[1].strip(), "%m/%d/%Y at %I:%M %p").replace(tzinfo=TZ)
    order_no = next(l for l in L if l.startswith("Order Number:")).split("#")[1]
    store = L[L.index("Selected Location") + 1]
    k = L.index("Your Order") + 1; items = []
    while k < len(L) and L[k] != "Subtotal":
        if re.fullmatch(r"\d+x", L[k]):
            items.append(Item(name=L[k + 1], qty=int(L[k][:-1]))); k += 3; continue
        if L[k].startswith("•") and items:
            items[-1].modifiers.append(_mod(L[k]))
        k += 1
    return Order(message_id=rec["message_id"], chain="sonic", store=store, local_time=when, time_source="receipt",
                 order_number=order_no, items=items)

def parse_starbucks(rec):
    L = _lines(rec["body"])
    r = next(k for k, l in enumerate(L) if l.startswith("Receipt #"))
    when = datetime.strptime(L[r - 1], "%b %d, %Y, %I:%M %p").replace(tzinfo=TZ)
    items = []; k = r + 1
    while L[k] not in ("Discounts", "Subtotal"):
        if not PRICE.match(L[k]):
            items.append(Item(name=L[k], qty=1, qty_source="implicit"))   # Starbucks guest receipt prints no quantity
        k += 1
    store = next(L[j] for j in range(k, len(L)) if L[j + 1][:1].isdigit() and not PRICE.match(L[j]) and not L[j].startswith("["))
    return Order(message_id=rec["message_id"], chain="starbucks", store=store, local_time=when, time_source="receipt",
                 order_number=L[r].split("#")[1], items=items)

PARSERS = {"mcdonalds": parse_mcdonalds, "wendys": parse_wendys, "chick_fil_a": parse_chick_fil_a,
           "burger_king": parse_burger_king, "sonic": parse_sonic, "starbucks": parse_starbucks}

def parse(rec) -> Order:
    chain = chain_of(rec["from"])
    if chain not in PARSERS:
        raise ParseError(f"no parser for sender {rec['from']!r}")
    try:
        order = PARSERS[chain](rec)
    except (ValueError, StopIteration, IndexError, AttributeError) as e:
        raise ParseError(f"{chain} receipt {rec['message_id']} did not match the known layout: {e}") from e
    if not order.items:
        raise ParseError(f"{chain} receipt {rec['message_id']} has no items we could read")
    return order
