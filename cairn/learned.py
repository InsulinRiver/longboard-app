"""Learned "all mine" places (the user, 2026-10-28: "Cairn should learn this stuff about everybody").
There are no rules written for one person. Each user's OWN past answers to Cairn's "How many were yours?" questions teach it
where that user eats alone. A context is: chain + store (as printed on the receipt) + weekday + time band, in the order's
own time zone. After the last N answers in the same context all said "all mine" (N is a setting, default 3), Cairn may
state the total there instead of asking. One "not all mine" in the last N stops it. 2+ of the same main always still asks."""
from datetime import datetime, time
from typing import Literal
from zoneinfo import ZoneInfo
from pydantic import BaseModel

# Time bands: (name, start "HH:MM"); a time belongs to the last band whose start is at or before it. A setting, not a fact about anyone.
DEFAULT_BANDS = [("night", "00:00"), ("breakfast", "05:00"), ("lunch", "10:30"), ("afternoon", "14:30"),
                 ("dinner", "17:00"), ("late", "21:30")]
WEEKDAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]

class Answer(BaseModel):
    user_id: str
    message_id: str            # the receipt Cairn asked about
    at: datetime               # the order's time (timezone-aware)
    chain: str
    store: str
    all_mine: bool             # True: the user said everything on the order was theirs
    source: Literal["user", "simulated"] = "user"   # "simulated" = made up for a backtest from facts the user stated

def norm_store(text):
    return " ".join(str(text).split()).casefold()

def band(t: time, bands=DEFAULT_BANDS):
    name = bands[0][0]
    for n, start in bands:
        if t >= time.fromisoformat(start):
            name = n
    return name

def context(chain, store, at: datetime, tz: str, bands=DEFAULT_BANDS):
    local = at.astimezone(ZoneInfo(tz))
    return (chain, norm_store(store), WEEKDAYS[local.weekday()], band(local.time().replace(tzinfo=None), bands))

def describe(ctx):
    chain, store, day, b = ctx
    return f"{chain} at '{store}', {day} {b}"

def learned_solo(history, chain, store, at: datetime, tz: str, user_id: str, n: int, bands=DEFAULT_BANDS):
    """True when this user's last n answers (before `at`) in the same context all said "all mine". n < 1 turns learning off."""
    if n < 1:
        return False
    ctx = context(chain, store, at, tz, bands)
    same = sorted((a for a in history if a.user_id == user_id and a.at < at
                   and context(a.chain, a.store, a.at, tz, bands) == ctx), key=lambda a: a.at)
    last = same[-n:]
    return len(last) == n and all(a.all_mine for a in last)
