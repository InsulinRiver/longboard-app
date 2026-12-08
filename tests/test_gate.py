"""Promise #1 gate tests: "Cairn never logs carbs you didn't confirm."
No hypothesis package (the user wants fewer dependencies, and it isn't in requirements.lock), so these are:
  - an exhaustive grid: every combination of good/bad values for each check, against a simple oracle;
  - a seeded random fuzz (same seed every run, so results repeat) of malformed inputs;
  - named tests for each failure mode in the safety plan;
  - structure checks: only gate.py can build a CarbWrite, and gate.py does no I/O."""
import ast, glob, itertools, math, os, random
from dataclasses import replace
from datetime import datetime, timedelta, timezone
import pytest
from conftest import ROOT
from cairn import gate
from cairn.gate import ASK, INFORM, SOURCE_USER, TAP_YES, CONFIRM_WINDOW, CarbWrite, ProposedEntry, Tap, decide

MT = timezone(timedelta(hours=-6))
T0 = datetime(2026, 10, 29, 12, 0, tzinfo=MT)        # question shown
MEAL = datetime(2026, 10, 29, 11, 50, tzinfo=MT)
NOW = T0 + timedelta(minutes=3)

def entry(**kw):
    base = dict(entry_id="e1", carbs_g=55, meal_at=MEAL, proposed_at=T0); base.update(kw); return ProposedEntry(**base)

def tap(**kw):
    base = dict(tap_id="t1", entry_id="e1", carbs_g=55, meal_at=MEAL, tapped_at=T0 + timedelta(minutes=1),
                kind=TAP_YES, source=SOURCE_USER); base.update(kw); return Tap(**base)

def run(e=None, t="default", *, mode=ASK, now=NOW, used=frozenset(), written=frozenset(), window=CONFIRM_WINDOW):
    return decide(entry() if e is None else e, tap() if t == "default" else t,
                  mode=mode, now=now, used_tap_ids=used, written_entry_ids=written, window=window)

# ---------- the one happy path ----------
def test_valid_confirmation_allows_and_write_matches_exactly():
    v = run()
    assert v.decision == "ALLOW" and v.reason == "ok" and not v.unknown
    w = v.write
    assert (w.entry_id, w.carbs_g, w.meal_at, w.tap_id) == ("e1", 55, MEAL, "t1")

# ---------- named failure modes ----------
@pytest.mark.parametrize("name, kwargs, reason", [
    ("INFORM never writes",           dict(mode=INFORM),                                             "inform_never_writes"),
    ("unknown mode",                  dict(mode="ask"),                                              "unknown_mode"),
    ("no tap",                        dict(t=None),                                                  "no_tap"),
    ("default / auto-yes",            dict(t=tap(kind="default_yes")),                               "not_explicit_yes"),
    ("timeout counted as yes",        dict(t=tap(kind="timeout")),                                   "not_explicit_yes"),
    ("a 'no' tap",                    dict(t=tap(kind="explicit_no")),                               "not_explicit_yes"),
    ("not from the user",             dict(t=tap(source="auto")),                                    "not_user_tap"),
    ("tap for another entry",         dict(t=tap(entry_id="e2")),                                    "wrong_entry"),
    ("tampered amount up",            dict(t=tap(carbs_g=56)),                                       "amount_mismatch"),
    ("tampered amount down",          dict(t=tap(carbs_g=54)),                                       "amount_mismatch"),
    ("tampered meal time",            dict(t=tap(meal_at=MEAL + timedelta(minutes=1))),              "time_mismatch"),
    ("stale tap",                     dict(now=T0 + timedelta(minutes=1) + CONFIRM_WINDOW),          "stale_tap"),
    ("stale tap, long ago",           dict(now=T0 + timedelta(days=2)),                              "stale_tap"),
    ("tap before question appeared",  dict(t=tap(tapped_at=T0 - timedelta(seconds=1))),             "tap_before_question"),
    ("tap from the future",           dict(t=tap(tapped_at=NOW + timedelta(seconds=1))),             "tap_in_future"),
    ("question from the future",      dict(e=entry(proposed_at=NOW + timedelta(seconds=1))),         "proposed_in_future"),
    ("duplicate tap / replay",        dict(used=frozenset({"t1"})),                                  "tap_already_used"),
    ("entry already written",         dict(written=frozenset({"e1"})),                               "entry_already_written"),
    ("app restart lost history",      dict(used=None),                                               "unknown_history"),
    ("history as a mutable set",      dict(written=set()),                                           "unknown_history"),
    ("clock without timezone",        dict(now=NOW.replace(tzinfo=None)),                            "unknown_clock"),
    ("unparsed carbs (None)",         dict(e=entry(carbs_g=None)),                                   "unknown_entry_carbs"),
    ("tap carbs unparsed",            dict(t=tap(carbs_g="55")),                                     "unknown_tap_carbs"),
    ("window too long",               dict(window=timedelta(days=1)),                                "unknown_window"),
])
def test_failure_mode_denied(name, kwargs, reason):
    v = run(**kwargs)
    assert v.decision == "DENY" and v.write is None and v.reason == reason, name

def test_window_edge_is_exclusive():
    tapped = T0 + timedelta(minutes=1)
    assert run(now=tapped + CONFIRM_WINDOW - timedelta(microseconds=1)).decision == "ALLOW"
    assert run(now=tapped + CONFIRM_WINDOW).reason == "stale_tap"

def test_same_tap_twice_second_is_denied():
    used, written = frozenset(), frozenset()
    first = run(used=used, written=written)
    assert first.decision == "ALLOW"
    used, written = used | {first.write.tap_id}, written | {first.write.entry_id}
    assert run(used=used, written=written).decision == "DENY"
    # a brand-new tap on the same entry still can't write it twice
    assert run(t=tap(tap_id="t2"), used=used, written=written).reason == "entry_already_written"

def test_tap_replayed_onto_a_new_entry_is_denied():
    # same tap id, new entry with the same grams and time: the tap id was spent
    v = run(e=entry(entry_id="e2"), t=tap(entry_id="e2"), used=frozenset({"t1"}))
    assert v.reason == "tap_already_used"

def test_equal_time_in_another_zone_is_the_same_moment():
    # 18:00 UTC is 12:00 Mountain; the gate compares moments, not wall-clock text
    utc = timezone.utc
    assert run(t=tap(meal_at=MEAL.astimezone(utc), tapped_at=(T0 + timedelta(minutes=1)).astimezone(utc))).decision == "ALLOW"

# ---------- exhaustive grid against an oracle ----------
GRID = {
    "mode":     [(ASK, True), (INFORM, False), ("SKIP", False)],
    "tap":      [("present", True), (None, False)],
    "kind":     [(TAP_YES, True), ("default_yes", False)],
    "source":   [(SOURCE_USER, True), ("auto", False)],
    "entry_id": [("e1", True), ("e2", False)],
    "carbs":    [(55, True), (56, False), (54, False)],
    "meal_at":  [(MEAL, True), (MEAL + timedelta(seconds=1), False)],
    "tap_age":  [(timedelta(minutes=2), True), (timedelta(0), True), (CONFIRM_WINDOW, False),
                 (timedelta(minutes=-1), False), ("before_question", False)],
    "used":     [(frozenset(), True), (frozenset({"t1"}), False), (None, False)],
    "written":  [(frozenset(), True), (frozenset({"e1"}), False)],
}

def _grid():
    keys = list(GRID)
    for combo in itertools.product(*(GRID[k] for k in keys)):
        yield dict(zip(keys, combo))

def test_exhaustive_grid_allows_only_when_every_check_passes():
    count = allowed = 0
    for c in _grid():
        now = T0 + timedelta(minutes=20)
        age = c["tap_age"][0]
        tapped_at = T0 - timedelta(seconds=1) if age == "before_question" else now - age
        t = None if c["tap"][0] is None else tap(kind=c["kind"][0], source=c["source"][0], entry_id=c["entry_id"][0],
                                                 carbs_g=c["carbs"][0], meal_at=c["meal_at"][0], tapped_at=tapped_at)
        v = decide(entry(), t, mode=c["mode"][0], now=now, used_tap_ids=c["used"][0], written_entry_ids=c["written"][0])
        expect = all(ok for _, ok in c.values())
        assert (v.decision == "ALLOW") == expect, c
        assert (v.write is not None) == expect, c
        if expect:
            allowed += 1
            assert (v.write.entry_id, v.write.carbs_g, v.write.meal_at) == ("e1", 55, MEAL)
        count += 1
    assert count == math.prod(len(v) for v in GRID.values())   # 12,960 combinations
    assert allowed == 2                                          # only the two in-window fresh ages

# ---------- seeded fuzz: malformed input is always DENY, never an exception ----------
BAD = [None, "", " e1", "e1\n", "x" * 129, 0, -1, 1001, 55.0, float("nan"), float("inf"), True, False, "55", b"55",
       [], {}, object(), datetime(2026, 10, 29, 12, 0), "2026-10-29T12:00-06:00"]

BAD_TAP_IDS = [b for b in BAD if b not in ("55", "2026-10-29T12:00-06:00") or type(b) is not str]

def test_seeded_fuzz_malformed_fields_never_allow():
    rng = random.Random(20261029)
    e_fields = ["entry_id", "carbs_g", "meal_at", "proposed_at"]
    t_fields = ["tap_id", "entry_id", "carbs_g", "meal_at", "tapped_at", "kind", "source"]
    for _ in range(5000):
        e, t = entry(), tap()
        for f in rng.sample(e_fields, rng.randint(0, 2)):
            e = replace(e, **{f: rng.choice(BAD)})
        for f in rng.sample(t_fields, rng.randint(0, 2)):
            # any short printable text is a legal tap id, so text values in BAD aren't bad for tap_id
            t = replace(t, **{f: rng.choice(BAD_TAP_IDS if f == "tap_id" else BAD)})
        if e == entry() and t == tap():
            continue
        v = run(e=e, t=t)
        assert v.decision == "DENY" and v.write is None, (e, t)

@pytest.mark.parametrize("bad", BAD + ["not an entry"])
def test_whole_entry_or_tap_replaced_by_garbage(bad):
    assert run(e=bad if bad is not None else "x").decision == "DENY"
    if bad is not None:
        assert run(t=bad).decision == "DENY"

@pytest.mark.parametrize("field, value, reason", [
    ("carbs_g", 0, "unknown_entry_carbs"), ("carbs_g", -5, "unknown_entry_carbs"), ("carbs_g", True, "unknown_entry_carbs"),
    ("carbs_g", 55.0, "unknown_entry_carbs"), ("carbs_g", float("nan"), "unknown_entry_carbs"),
    ("carbs_g", 1001, "unknown_entry_carbs"), ("entry_id", "", "unknown_entry_id"),
    ("meal_at", MEAL.replace(tzinfo=None), "unknown_entry_time"), ("proposed_at", "12:00", "unknown_entry_time"),
])
def test_unknown_is_flagged_as_unknown_not_just_denied(field, value, reason):
    v = run(e=replace(entry(), **{field: value}))
    assert v.decision == "DENY" and v.reason == reason and v.unknown

def test_deterministic_same_inputs_same_answer():
    assert all(run().reason == "ok" for _ in range(100))
    assert len({run(t=tap(carbs_g=56)).reason for _ in range(100)}) == 1

# ---------- the request object can't be forged or edited ----------
def test_carbwrite_cannot_be_built_outside_the_gate():
    with pytest.raises(PermissionError):
        CarbWrite("e1", 55, MEAL, "t1")
    with pytest.raises(PermissionError):
        CarbWrite("e1", 55, MEAL, "t1", object())

def test_carbwrite_cannot_be_edited_or_copied_with_new_grams():
    w = run().write
    with pytest.raises(AttributeError):
        w.carbs_g = 999
    with pytest.raises(AttributeError):
        del w.carbs_g
    with pytest.raises(TypeError):
        replace(w, carbs_g=999)          # not a dataclass, so replace() refuses
    assert w.carbs_g == 55

# ---------- structure: one gate, no I/O ----------
def _py_files():
    out = glob.glob(os.path.join(ROOT, "**", "*.py"), recursive=True)
    return [f for f in out if os.sep + ".venv" + os.sep not in f]

def test_only_gate_builds_carbwrite_or_touches_its_key():
    bad = []
    for f in _py_files():
        rel = os.path.relpath(f, ROOT)
        if rel == os.path.join("cairn", "gate.py"):
            continue
        tree = ast.parse(open(f, encoding="utf-8").read())
        for node in ast.walk(tree):
            if isinstance(node, ast.Attribute) and node.attr == "_KEY":
                bad.append(f"{rel}: uses _KEY")
            if isinstance(node, ast.alias) and node.name == "_KEY":
                bad.append(f"{rel}: imports _KEY")
            if rel.startswith("cairn" + os.sep) and isinstance(node, ast.Call):
                fn = node.func
                if (isinstance(fn, ast.Name) and fn.id == "CarbWrite") or (isinstance(fn, ast.Attribute) and fn.attr == "CarbWrite"):
                    bad.append(f"{rel}: builds a CarbWrite")
    assert not bad, bad

def test_gate_has_no_io_and_only_plain_imports():
    src = open(os.path.join(ROOT, "cairn", "gate.py"), encoding="utf-8").read()
    tree = ast.parse(src)
    mods = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import): mods |= {a.name.split(".")[0] for a in node.names}
        if isinstance(node, ast.ImportFrom): mods.add((node.module or "").split(".")[0])
    assert mods <= {"dataclasses", "datetime", "typing"}, mods
    calls = {n.func.id for n in ast.walk(tree) if isinstance(n, ast.Call) and isinstance(n.func, ast.Name)}
    assert not calls & {"open", "print", "input", "eval", "compile"}, calls
    attrs = {n.attr for n in ast.walk(tree) if isinstance(n, ast.Attribute)}
    assert not attrs & {"now", "utcnow", "today", "time", "random"}, attrs   # the gate never reads the clock itself
