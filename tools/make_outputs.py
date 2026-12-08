"""Write Stage 0 outputs into data/ (private): cairn.sqlite, would_ask.md, report_real.md, report_synthetic.md.
No Nightscout (the user, 2026-10-28). The real report is graded only if local/user_carbs.csv exists; otherwise it says plainly
that grading was skipped. The synthetic report uses invented orders AND invented entries."""
import os, sys
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from cairn.engine import Config, decide
from cairn.models import Item, Modifier, Order
from cairn.nightscout import CarbEntry, match
from cairn.report import Row, classify, render
from cairn.run import run, stage0_entries
from cairn.simulate import load_facts, simulated_answer

DATA = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "data")
cfg = Config()
db = os.path.join(DATA, "cairn.sqlite")
if os.path.exists(db): os.remove(db)
entries, alert, note = stage0_entries()
facts = load_facts()   # private, git-ignored: SIMULATED answers built only from facts the user stated (None = no answers)
answer_for = (lambda o: simulated_answer(o, facts)) if facts else None
orders, failures, rows, asks, report = run(DATA, db, entries=entries, cfg=cfg, alert=alert, note=note,
                                           answer_for=answer_for, user_id=facts["user_id"] if facts else "default",
                                           title="Stage 0 report — real receipts (no Nightscout)")
open(os.path.join(DATA, "report_real.md"), "w").write(report)

order_rank = {"ASK": 0, "INFORM": 1, "SKIP": 2}
pairs = sorted(zip(rows, asks), key=lambda p: (order_rank[p[0].decision], p[0].order_label))
n = {k: sum(r.decision == k for r in rows) for k in order_rank}
head = ["# What Longboard would have said — every receipt", "",
        f"{len(rows)} receipts, {len(failures)} parse failures. Cairn would ASK on {n['ASK']}, INFORM on {n['INFORM']}, SKIP {n['SKIP']}.",
        (f"Learning: after {cfg.learn_solo_after} 'all mine' answers in a row in the same context (chain + store + weekday + time band), Cairn states instead of asking two different mains. "
         "The answers in this run are SIMULATED from facts the user stated (local/simulated_answers.json), not real replies."
         if facts else f"Learning: after {cfg.learn_solo_after} 'all mine' answers in a row in the same context, Cairn states instead of asking. No answers were given in this run."),
        f"Settings: unclear-add-on 'not counted' threshold {cfg.modifier_threshold_g:g} g; skip below {cfg.skip_below_g:g} g (placeholder — the user to set).",
        "Each receipt shows the rule Cairn applied and one plain sentence why. Cairn never asks the user for grams: items with no official number get a 'Not counted' line.",
        "Every food/modifier mapping is still `needs_review`. Nothing here was sent to anyone; Nightscout was not read (Stage 0 runs without it).", "",
        "## Would ask", ""]
out, section = head, "ASK"
for r, block in pairs:
    if r.decision != section:
        section = r.decision; out += ["", f"## Would {section.lower()}", ""]
    out.append(block)
open(os.path.join(DATA, "would_ask.md"), "w").write("\n".join(out))

# Synthetic: invented chain 'demo', invented nutrition, invented entries. Exercises the report layout only.
TZ = ZoneInfo("America/Boise"); t0 = datetime(2026, 1, 5, 12, 0, tzinfo=TZ)
NUT = {"demo.burger": {"carbs_g": 40.0}, "demo.fries": {"carbs_g": 30.0}, "demo.flavor": {"carbs_g": 12.0}}
IMAP = {("demo", "Burger"): {"nutrition_key": "demo.burger", "role": "main"}, ("demo", "Fries"): {"nutrition_key": "demo.fries", "role": "side"}}
MMAP = {("demo", "Add Flavor"): {"class": "unknown_could_matter", "nutrition_key": "demo.flavor"}}
cases = [([Item(name="Burger", qty=1), Item(name="Fries", qty=1)], [70]),            # inform 70, logged 70 -> right
         ([Item(name="Burger", qty=1), Item(name="Fries", qty=1)], [40]),            # inform 70, logged 40 -> confidently wrong
         ([Item(name="Burger", qty=2)], [80]),                                       # ask qty, all eaten -> unneeded question
         ([Item(name="Burger", qty=2)], [40]),                                       # ask qty, shared -> right
         ([Item(name="Fries", qty=1, modifiers=[Modifier(text="Add Flavor", action="add")])], [42]),
         ([Item(name="Mystery Wrap", qty=1)], [])]                                   # no entry -> not judged
srows, entries = [], []
for i, (items, logged) in enumerate(cases):
    t = t0 + timedelta(days=i)
    o = Order(message_id=f"synthetic-{i}", chain="demo", store="Synthetic", local_time=t, time_source="receipt", order_number=str(i), items=items)
    es = [CarbEntry(at=t + timedelta(minutes=10), carbs_g=c, raw_id=f"s{i}") for c in logged]
    d = decide(o, NUT, IMAP, MMAP, cfg); m = match(t, es)
    user = sum(e.carbs_g for e in m) if m else None
    v, why = classify(d, user, 10)
    srows.append(Row(order_label=f"{t:%Y-%m-%d} synthetic case {i}", decision=d.decision, cairn_text=d.text, est_carbs_g=d.est_carbs_g,
                     user_carbs_g=user, user_entries=len(m), verdict=v, why=why,
                     rule=d.rule, reason=d.reason, known_carbs_g=d.known_carbs_g, uncounted=d.uncounted))
open(os.path.join(DATA, "report_synthetic.md"), "w").write(
    "> SYNTHETIC FIXTURES ONLY — invented orders, nutrition and carb entries. Says nothing about the user or real accuracy.\n\n" + render(srows, "Stage 0 report — synthetic fixtures", 10, (30, 120)))
print(len(orders), "orders;", len(failures), "failures;", n)
