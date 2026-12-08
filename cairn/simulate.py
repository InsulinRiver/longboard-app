"""Backtest only: simulated answers to Cairn's questions, built ONLY from facts the user stated, never guessed.
Facts live in a private, git-ignored file (local/simulated_answers.json); docs/simulated_answers.example.json shows the
format with made-up stores. Every answer made here is labeled source="simulated". A receipt no fact covers gets no answer."""
import json, os
from datetime import time
from zoneinfo import ZoneInfo
from .learned import WEEKDAYS, Answer, norm_store

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FACTS_FILE = os.path.join(ROOT, "local", "simulated_answers.json")

class BadFactsFile(ValueError):
    pass

def load_facts(path=FACTS_FILE):
    """The facts dict, or None when the file is absent. A malformed file raises BadFactsFile."""
    if not os.path.exists(path):
        return None
    try:
        f = json.load(open(path, encoding="utf-8"))
        assert isinstance(f["user_id"], str) and f["user_id"]
        for r in f.get("rules", []):
            assert all(d in WEEKDAYS for d in r["days"]) and isinstance(r["all_mine"], bool)
            time.fromisoformat(r["start"]); time.fromisoformat(r["end"])
            assert all(s["chain"] and s["store"] for s in r["stores"])
        assert all(isinstance(v, bool) for v in f.get("receipts", {}).values())
    except (OSError, ValueError, KeyError, TypeError, AssertionError) as e:
        raise BadFactsFile(f"simulated-answers file failed checks: {type(e).__name__}") from None
    return f

def simulated_answer(order, facts):
    """An Answer for this order from the stated facts, or None if no stated fact covers it. Per-receipt facts win over rules."""
    if not facts:
        return None
    mine = facts.get("receipts", {}).get(order.message_id)
    if mine is None:
        t = order.local_time.astimezone(ZoneInfo(order.tz))
        for r in facts.get("rules", []):
            if (WEEKDAYS[t.weekday()] in r["days"]
                    and time.fromisoformat(r["start"]) <= t.time().replace(tzinfo=None) <= time.fromisoformat(r["end"])
                    and (order.chain, norm_store(order.store)) in {(s["chain"], norm_store(s["store"])) for s in r["stores"]}):
                mine = r["all_mine"]; break
    if mine is None:
        return None
    return Answer(user_id=facts["user_id"], message_id=order.message_id, at=order.local_time, chain=order.chain,
                  store=order.store, all_mine=mine, source="simulated")
