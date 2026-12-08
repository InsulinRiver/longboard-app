"""Stage 0 pipeline: saved receipts -> parsed orders -> decisions -> SQLite log, would-ask list, report.
Stage 0 runs with NO Nightscout (the user, 2026-10-28): this module never imports cairn/boundary.py.
Grading against the user's own entries is optional: `entries` comes from local/user_carbs.csv (see user_entries.py) when that
file exists; otherwise grading is skipped and the report says so. Tests pass synthetic entries."""
import glob, json, os
from .engine import Config, decide
from .errors import NightscoutError
from .user_entries import USER_CSV, BadEntriesFile, load_user_entries
from .nightscout import BadNightscoutData, match, read_carb_entries
from .nutrition import load_item_map, load_modifier_map, load_nutrition
from .parsers import ParseError, parse
from .report import Row, classify, render
from . import store

def load_orders(receipt_dir):
    orders, failures, seen = [], [], set()
    for f in sorted(glob.glob(os.path.join(receipt_dir, "*.json"))):
        rec = json.load(open(f, encoding="utf-8"))
        try:
            o = parse(rec)
        except ParseError as e:
            failures.append(str(e)); continue
        if o.message_id in seen:
            continue
        seen.add(o.message_id); orders.append(o)
    return sorted(orders, key=lambda o: o.local_time), failures

def label(o):
    return f"{o.local_time:%Y-%m-%d %-I:%M %p} {o.chain} — {o.store} (order {o.order_number or 'n/a'}, msg {o.message_id})"

def nightscout_entries(start, end, fetch=None):
    """the user's carb entries, or (None, alert). One bad row stops the whole read (fail closed), so anyone who can write to
    Nightscout could blank Cairn's results; the alert makes that loud in the report instead of a quiet empty result."""
    try:
        return read_carb_entries(start, end, fetch), None
    except (BadNightscoutData, NightscoutError) as e:
        return None, ("Nightscout check failed, so NO receipt was judged against your entries. This is not a clean result: "
                      f"look at Nightscout before trusting anything here. Reason: {e}")

GRADING_SKIPPED = ("Grading against your own carb entries was skipped: no entries file was given "
                   "(local/user_carbs.csv is absent, and Stage 0 does not read Nightscout). "
                   "Each receipt below shows what Cairn would have said, the rule it used, and its carb numbers only.")

def stage0_entries(path=USER_CSV):
    """(entries, alert, note) for Stage 0. No Nightscout. Absent file -> (None, None, GRADING_SKIPPED)."""
    try:
        entries = load_user_entries(path)
    except (BadEntriesFile, OSError, UnicodeDecodeError) as e:
        return None, ("Your entries file failed checks, so NO receipt was graded. Reason: " + str(e)), None
    return (entries, None, None) if entries is not None else (None, None, GRADING_SKIPPED)

def run(data_dir, db_path, entries=None, cfg=Config(), window=(30, 120), material_g=10.0, title="Stage 0 report", alert=None,
        note=None, answer_for=None, user_id="default"):
    """answer_for(order) -> Answer or None: the user's answer to a question Cairn asked (backtests pass simulated ones).
    Receipts are replayed in time order; an answer is recorded only when Cairn actually asked, and only answers given
    BEFORE a receipt can teach Cairn about it."""
    nut, imap, mmap = load_nutrition(data_dir), load_item_map(data_dir), load_modifier_map(data_dir)
    orders, failures = load_orders(os.path.join(data_dir, "receipts"))
    db = store.connect(db_path); rows, asks = [], []
    history = store.load_answers(db, user_id)
    for o in orders:
        d = decide(o, nut, imap, mmap, cfg, history=history, user_id=user_id); store.save(db, o, d)
        ans = answer_for(o) if (answer_for and d.decision == "ASK") else None
        if ans is not None:
            history.append(ans); store.save_answer(db, ans)
        if entries is None:
            user, n = None, 0
        else:
            m = match(o.local_time, entries, *window); user, n = (sum(e.carbs_g for e in m) if m else None), len(m)
        verdict, why = classify(d, user, material_g) if entries is not None else ("not judged", "carb entries were refused (see the ALERT at the top)" if alert else "grading skipped (no entries file; Stage 0 runs without Nightscout)")
        rows.append(Row(order_label=label(o), decision=d.decision, cairn_text=d.text, est_carbs_g=d.est_carbs_g,
                        user_carbs_g=user, user_entries=n, verdict=verdict, why=why,
                        rule=d.rule, reason=d.reason, known_carbs_g=d.known_carbs_g, uncounted=d.uncounted))
        items = "; ".join(f"{i.qty}x {i.name}" + (f" ({', '.join(m.text for m in i.modifiers)})" if i.modifiers else "") for i in o.items)
        notes = "".join(f"- Log note: {n}\n" for n in d.notes)
        said = "" if ans is None else f"- {'SIMULATED ' if ans.source == 'simulated' else ''}answer: {'all mine' if ans.all_mine else 'not all mine'}\n"
        asks.append(f"### {label(o)}\n- Items: {items}\n- Cairn: **{d.decision}**\n- Rule: `{d.rule}` — {d.reason}\n{notes}{said}\n```\n{d.text}\n```\n")
    return orders, failures, rows, asks, render(rows, title, material_g, window, alert, note)
