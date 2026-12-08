"""Local SQLite log of parsed orders and what Cairn would have said. Feeding the same receipt twice keeps one record."""
import sqlite3

SCHEMA = """
CREATE TABLE IF NOT EXISTS orders (message_id TEXT PRIMARY KEY, chain TEXT, order_number TEXT,
    local_time TEXT, order_json TEXT, UNIQUE(chain, order_number));
CREATE TABLE IF NOT EXISTS suggestions (message_id TEXT PRIMARY KEY REFERENCES orders(message_id),
    decision TEXT, est_carbs_g REAL, text TEXT, notes TEXT, rule TEXT, reason TEXT);
CREATE TABLE IF NOT EXISTS answers (user_id TEXT, message_id TEXT, at TEXT, chain TEXT, store TEXT, all_mine INTEGER,
    source TEXT, PRIMARY KEY(user_id, message_id));
"""

def connect(path):
    db = sqlite3.connect(path); db.executescript(SCHEMA); return db

def save(db, order, decision):
    """Returns True if this was a new order, False if we had already seen it (same email or same chain+order number)."""
    cur = db.execute("INSERT OR IGNORE INTO orders VALUES (?,?,?,?,?)", (order.message_id, order.chain, order.order_number,
                     order.local_time.isoformat(), order.model_dump_json()))
    if cur.rowcount == 0:
        return False
    db.execute("INSERT OR IGNORE INTO suggestions VALUES (?,?,?,?,?,?,?)", (order.message_id, decision.decision,
               decision.est_carbs_g, decision.text, "\n".join(decision.notes), decision.rule, decision.reason))   # notes = rules applied, e.g. zero-sugar drink
    db.commit(); return True

def save_answer(db, a):
    """One answer per user per receipt; source says whether the user gave it or a backtest simulated it."""
    db.execute("INSERT OR REPLACE INTO answers VALUES (?,?,?,?,?,?,?)", (a.user_id, a.message_id, a.at.isoformat(), a.chain,
               a.store, int(a.all_mine), a.source))
    db.commit()

def load_answers(db, user_id):
    from datetime import datetime
    from .learned import Answer
    return [Answer(user_id=u, message_id=m, at=datetime.fromisoformat(t), chain=c, store=s, all_mine=bool(x), source=src)
            for u, m, t, c, s, x, src in db.execute("SELECT * FROM answers WHERE user_id=? ORDER BY at", (user_id,))]
