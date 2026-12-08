"""Safety gate for Promise #1: "Cairn never logs carbs you didn't confirm." (the user, 2026-10-29)

decide() is the only code allowed to create a CarbWrite, the request object that a later stage would hand to the loop.
It is pure: no files, no network, no clock, no randomness. The caller passes in everything, including "now" and the
history of used taps, so the same inputs always give the same answer and every case can be tested.

It returns ALLOW (with a CarbWrite) only when ALL of these hold; anything else is DENY with a reason code:
  - the inputs are complete and well-formed (anything malformed or missing is an "unknown_*" DENY, never a pass);
  - the entry came from an ASK (an INFORM never writes);
  - there is a tap, it is an explicit "yes" from the user (not a default, timeout, or auto-answer);
  - the tap names this exact entry: same id, same grams, same meal time, as shown on screen;
  - the tap is fresh: after the question appeared, not in the future, and younger than the confirm window;
  - the tap has never been used before, and this entry has never been written before;
  - the used-tap and written-entry history is known (after an app restart with lost history: DENY).
"""
from dataclasses import dataclass
from datetime import datetime, timedelta
from typing import Optional

CONFIRM_WINDOW = timedelta(minutes=10)    # a tap older than this is stale
_KEY = object()                           # private: only decide() holds it, so only decide() can build a CarbWrite

ASK, INFORM = "ASK", "INFORM"
TAP_YES = "explicit_yes"                  # the only tap kind that counts
SOURCE_USER = "user_tap"                  # the only tap source that counts


@dataclass(frozen=True)
class ProposedEntry:
    entry_id: str            # unique id of this proposed carb entry
    carbs_g: int             # whole grams, as shown to the user
    meal_at: datetime        # meal time, timezone-aware, as shown to the user
    proposed_at: datetime    # when the question was shown


@dataclass(frozen=True)
class Tap:
    tap_id: str              # unique id of this one tap
    entry_id: str            # the entry the tapped question was about
    carbs_g: int             # grams printed on the tapped question
    meal_at: datetime        # meal time printed on the tapped question
    tapped_at: datetime      # when the user tapped
    kind: str                # must be TAP_YES
    source: str              # must be SOURCE_USER


class CarbWrite:
    """The outbound carb-entry request. Not a dataclass on purpose, so dataclasses.replace() can't copy one with new
    grams; attributes can't be changed after creation. Building one without decide()'s private key raises."""
    __slots__ = ("entry_id", "carbs_g", "meal_at", "tap_id")

    def __init__(self, entry_id, carbs_g, meal_at, tap_id, key=None):
        if key is not _KEY:
            raise PermissionError("only cairn.gate.decide may create a CarbWrite")
        for name, value in (("entry_id", entry_id), ("carbs_g", carbs_g), ("meal_at", meal_at), ("tap_id", tap_id)):
            object.__setattr__(self, name, value)

    def __setattr__(self, name, value):
        raise AttributeError("a CarbWrite can't be changed")

    def __delattr__(self, name):
        raise AttributeError("a CarbWrite can't be changed")

    def __repr__(self):
        return f"CarbWrite(entry_id={self.entry_id!r}, carbs_g={self.carbs_g}, meal_at={self.meal_at.isoformat()}, tap_id={self.tap_id!r})"


@dataclass(frozen=True)
class Verdict:
    decision: str                        # "ALLOW" or "DENY"
    reason: str                          # "ok" or a reason code; "unknown_*" means input Cairn couldn't trust
    write: Optional[CarbWrite] = None    # set only on ALLOW

    @property
    def unknown(self) -> bool:
        return self.reason.startswith("unknown_")


def _deny(reason: str) -> Verdict:
    return Verdict("DENY", reason)


def _is_id(x) -> bool:
    return type(x) is str and 0 < len(x) <= 128 and x.strip() == x and x.isprintable()


def _is_grams(x) -> bool:
    return type(x) is int and 0 < x <= 1000      # bool is excluded by the exact type check


def _is_time(x) -> bool:
    return type(x) is datetime and x.tzinfo is not None and x.utcoffset() is not None


def _check_entry(e) -> Optional[str]:
    if type(e) is not ProposedEntry: return "unknown_entry"
    if not _is_id(e.entry_id): return "unknown_entry_id"
    if not _is_grams(e.carbs_g): return "unknown_entry_carbs"
    if not (_is_time(e.meal_at) and _is_time(e.proposed_at)): return "unknown_entry_time"
    return None


def _check_tap(t) -> Optional[str]:
    if type(t) is not Tap: return "unknown_tap"
    if not (_is_id(t.tap_id) and _is_id(t.entry_id)): return "unknown_tap_id"
    if not _is_grams(t.carbs_g): return "unknown_tap_carbs"
    if not (_is_time(t.meal_at) and _is_time(t.tapped_at)): return "unknown_tap_time"
    if type(t.kind) is not str or type(t.source) is not str: return "unknown_tap_kind"
    return None


def decide(entry, tap, *, mode, now, used_tap_ids, written_entry_ids, window=CONFIRM_WINDOW) -> Verdict:
    """ALLOW only for a valid, fresh, single-use, explicit user tap matching this entry exactly; otherwise DENY."""
    # 1) Anything malformed or missing is UNKNOWN, and UNKNOWN never passes.
    if not _is_time(now): return _deny("unknown_clock")
    if type(window) is not timedelta or not (timedelta(0) < window <= timedelta(hours=1)): return _deny("unknown_window")
    if type(used_tap_ids) is not frozenset or type(written_entry_ids) is not frozenset:
        return _deny("unknown_history")              # e.g. app restarted and lost which taps were used
    problem = _check_entry(entry)
    if problem: return _deny(problem)
    # 2) Only an ASK can ever write; INFORM never writes.
    if mode == INFORM: return _deny("inform_never_writes")
    if mode != ASK: return _deny("unknown_mode")
    # 3) There must be an explicit tap by the user.
    if tap is None: return _deny("no_tap")
    problem = _check_tap(tap)
    if problem: return _deny(problem)
    if tap.kind != TAP_YES: return _deny("not_explicit_yes")
    if tap.source != SOURCE_USER: return _deny("not_user_tap")
    # 4) The tap is bound to this exact entry.
    if tap.entry_id != entry.entry_id: return _deny("wrong_entry")
    if tap.carbs_g != entry.carbs_g: return _deny("amount_mismatch")
    if tap.meal_at != entry.meal_at: return _deny("time_mismatch")
    # 5) The tap is fresh.
    if entry.proposed_at > now: return _deny("proposed_in_future")
    if tap.tapped_at < entry.proposed_at: return _deny("tap_before_question")
    if tap.tapped_at > now: return _deny("tap_in_future")
    if now - tap.tapped_at >= window: return _deny("stale_tap")
    # 6) Single use: a tap counts once, an entry is written once.
    if tap.tap_id in used_tap_ids: return _deny("tap_already_used")
    if entry.entry_id in written_entry_ids: return _deny("entry_already_written")
    return Verdict("ALLOW", "ok", CarbWrite(entry.entry_id, entry.carbs_g, entry.meal_at, tap.tap_id, _KEY))
