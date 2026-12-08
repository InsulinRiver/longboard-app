"""Behaviour tests on synthetic data (plus a few real receipts when the private data and local/private_cases.json are present)."""
import io, json, os, sqlite3
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo
import pytest
from conftest import DATA, DUMMY_HOST, private_cases
from cairn.engine import Config, decide
from cairn.models import Item, Modifier, Order
from cairn.nightscout import CarbEntry, match, read_carb_entries
from cairn.report import NOT_JUDGED, RIGHT, UNNEEDED, WRONG, Row, classify, render
from cairn import store

TZ = ZoneInfo("America/Boise")
NUT = {"x.burger": {"carbs_g": 40.0}, "x.fries": {"carbs_g": 30.0}, "x.syrup_bound": {"carbs_g": 12.0}}
IMAP = {("x", "Burger"): {"nutrition_key": "x.burger", "role": "main"}, ("x", "Fries"): {"nutrition_key": "x.fries", "role": "side"}}
MMAP = {("x", "Add Flavor"): {"class": "unknown_could_matter", "nutrition_key": "x.syrup_bound"},
        ("x", "No Pickle"): {"class": "negligible", "nutrition_key": ""}}

def order(items, mid="m1", num="1"):
    return Order(message_id=mid, chain="x", store="Test St", local_time=datetime(2026, 10, 1, 12, 0, tzinfo=TZ),
                 time_source="receipt", order_number=num, items=items)

def test_wendys_known_good_fixture():
    pc = private_cases()                                     # real ids and expected values stay out of git
    p = os.path.join(DATA, "receipts", pc["wendys_receipt"] + ".json")
    if not os.path.exists(p): pytest.skip("private receipt not present")
    from cairn.parsers import parse
    from cairn.nutrition import load_item_map, load_modifier_map, load_nutrition
    o = parse(json.load(open(p, encoding="utf-8")))
    assert (o.chain, o.order_number) == ("wendys", pc["wendys_order_number"])
    assert o.local_time == datetime(*pc["wendys_local_time"], tzinfo=TZ) and pc["wendys_store_number"] in o.store
    assert [(i.name, i.qty) for i in o.items] == [("Spcy chk", 2)]
    assert [m.text for m in o.items[0].modifiers] == ["No mayo", "No shredded lettuce", "No tomato", "No pickle"]
    d = decide(o, load_nutrition(), load_item_map(), load_modifier_map())
    assert d.decision == "ASK" and d.questions == ["Your order had 2x Spcy chk. How many were yours?"]
    assert d.known_carbs_g == 110   # 2 x 55 g, official Wendy's US Spicy Chicken Sandwich

def test_main_item_qty_over_one_asks_how_many_were_yours():
    d = decide(order([Item(name="Burger", qty=2)]), NUT, IMAP, MMAP)
    assert d.decision == "ASK" and d.questions[0] == "Your order had 2x Burger. How many were yours?"

def test_side_qty_over_one_does_not_ask():
    assert decide(order([Item(name="Fries", qty=2)]), NUT, IMAP, MMAP).decision == "INFORM"

def test_unknown_item_is_not_counted_and_never_asks_for_grams():
    d = decide(order([Item(name="Mystery Wrap", qty=1), Item(name="Fries", qty=1)]), NUT, IMAP, MMAP)
    assert d.decision == "INFORM" and d.questions == [] and d.est_carbs_g is None and d.known_carbs_g == 30
    assert d.uncounted == ['"Mystery Wrap": carbs unknown, nothing was counted for it.']
    assert "Not counted: \"Mystery Wrap\": carbs unknown, nothing was counted for it." in d.text
    assert d.rule == "inform_with_unknown" and "how many carbs" not in d.text.lower() and "about how many" not in d.text.lower()

def test_unknown_modifier_respects_configurable_threshold():
    o = order([Item(name="Fries", qty=1, modifiers=[Modifier(text="Add Flavor", action="add")])])
    d = decide(o, NUT, IMAP, MMAP, Config(modifier_threshold_g=10))                         # could add 12 g >= 10 -> named, not counted
    assert d.decision == "INFORM" and d.uncounted and d.est_carbs_g is None and not d.questions
    d = decide(o, NUT, IMAP, MMAP, Config(modifier_threshold_g=15))                         # 12 g < 15 -> ignored as before
    assert d.decision == "INFORM" and not d.uncounted and d.est_carbs_g == 30
    assert Config().modifier_threshold_g == 10

def test_unmapped_modifier_is_treated_as_could_matter():
    o = order([Item(name="Fries", qty=1, modifiers=[Modifier(text="Add Mystery", action="add")])])
    d = decide(o, NUT, IMAP, MMAP)
    assert d.decision == "INFORM" and d.uncounted == ['"Add Mystery" on "Fries": carbs unknown, nothing was counted for it.']

def test_negligible_modifier_and_inform_text():
    d = decide(order([Item(name="Burger", qty=1, modifiers=[Modifier(text="No Pickle", action="remove")])]), NUT, IMAP, MMAP)
    assert d.decision == "INFORM" and d.est_carbs_g == 40 and "about 40 g carbs" in d.text

def test_skip_below_configurable_floor():
    nut = {"x.water": {"carbs_g": 0.0}}; imap = {("x", "Water"): {"nutrition_key": "x.water", "role": "drink"}}
    assert decide(order([Item(name="Water", qty=1)]), nut, imap, {}).decision == "SKIP"

def test_same_receipt_twice_is_one_record(tmp_path):
    db = store.connect(str(tmp_path / "t.sqlite")); o = order([Item(name="Fries", qty=1)]); d = decide(o, NUT, IMAP, MMAP)
    assert store.save(db, o, d) is True and store.save(db, o, d) is False
    assert store.save(db, o.model_copy(update={"message_id": "m2"}), d) is False   # same chain + order number, re-sent email
    assert db.execute("select count(*) from orders").fetchone()[0] == 1
    assert db.execute("select count(*) from suggestions").fetchone()[0] == 1

def test_pipeline_dedupes_same_file_fed_twice(tmp_path):
    p = os.path.join(DATA, "receipts", private_cases()["wendys_receipt"] + ".json")
    if not os.path.exists(p): pytest.skip("private receipt not present")
    from cairn.parsers import parse
    db = store.connect(str(tmp_path / "t.sqlite")); rec = json.load(open(p, encoding="utf-8"))
    for _ in range(2):
        o = parse(rec); store.save(db, o, decide(o, NUT, {}, {}))
    assert db.execute("select count(*) from orders").fetchone()[0] == 1

def test_reader_uses_injected_fetch_and_reads_only_carbs():
    calls = []
    def fake(path, params):
        calls.append(path)
        return [{"_id": "a", "created_at": "2026-10-01T18:10:00Z", "carbs": 60}, {"_id": "b", "created_at": "2026-10-01T18:20:00Z", "carbs": 0},
                {"_id": "c", "created_at": "2026-10-01T18:30:00Z"}]
    t = datetime(2026, 10, 1, 12, 0, tzinfo=TZ)
    e = read_carb_entries(t - timedelta(hours=1), t + timedelta(hours=3), fetch=fake)
    assert calls == ["/api/v1/treatments.json"] and [x.carbs_g for x in e] == [60.0]

# [M4] Nightscout rows are untrusted: check each strictly, never guess, never silently drop
from cairn.nightscout import BadNightscoutData, MAX_ROWS

def _read(rows):
    t = datetime(2026, 10, 1, 12, 0, tzinfo=TZ)
    return read_carb_entries(t - timedelta(hours=1), t + timedelta(hours=3), fetch=lambda p, q: rows)

@pytest.mark.parametrize("row,why", [
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": float("inf")}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": float("nan")}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": 1e308}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": True}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": False}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": "50"}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": -20}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T18:10:00Z", "carbs": [60]}, "carbs"),
    ({"_id": "x", "created_at": "2026-10-01T12:00:00", "carbs": 60}, "time zone"),
    ({"_id": "x", "carbs": 60}, "created_at"),
    ({"_id": "x", "created_at": 1759341000000, "carbs": 60}, "created_at")])
def test_reader_refuses_bad_carb_rows_and_names_them(row, why):
    good = {"_id": "ok", "created_at": "2026-10-01T18:00:00Z", "carbs": 30}
    with pytest.raises(BadNightscoutData) as e:
        _read([good, row])
    assert "row 1" in str(e.value) and why in str(e.value) and "nothing was reported" in str(e.value)

def test_reader_accepts_aware_timestamps_and_float_carbs():
    e = _read([{"_id": "a", "created_at": "2026-10-01T12:10:00-06:00", "carbs": 42.5, "enteredBy": "x"}])
    assert [(x.at.isoformat(), x.carbs_g, x.raw_id) for x in e] == [("2026-10-01T18:10:00+00:00", 42.5, "a")]

@pytest.mark.parametrize("rows", [{"carbs": 60}, [["not", "a", "record"]], ["text"]])
def test_reader_refuses_non_list_or_non_record_rows(rows):
    with pytest.raises(BadNightscoutData):
        _read(rows)

def test_reader_refuses_a_possibly_truncated_window():
    rows = [{"_id": str(i), "created_at": "2026-10-01T18:00:00Z"} for i in range(MAX_ROWS)]   # exactly count rows
    with pytest.raises(BadNightscoutData, match="cut off"):
        _read(rows)
    assert _read(rows[:-1]) == []

def test_reader_never_touches_network_in_tests(monkeypatch):
    import cairn.boundary as b
    def boom(*a, **k): raise AssertionError("network called")
    monkeypatch.setattr(b._OPENER, "open", boom)
    t = datetime(2026, 10, 1, tzinfo=TZ)
    assert read_carb_entries(t, t, fetch=lambda p, q: []) == []

def test_match_window_edges_and_config():
    t = datetime(2026, 10, 1, 12, 0, tzinfo=TZ)
    es = [CarbEntry(at=t + timedelta(minutes=m), carbs_g=m) for m in (-31, -30, 0, 120, 121)]
    assert [e.carbs_g for e in match(t, es)] == [-30, 0, 120]
    assert [e.carbs_g for e in match(t, es, before_min=0, after_min=60)] == [0]

def test_classification_and_report_order():
    inform = decide(order([Item(name="Burger", qty=1)]), NUT, IMAP, MMAP)                       # 40 g, INFORM
    ask_qty = decide(order([Item(name="Burger", qty=2)]), NUT, IMAP, MMAP)                      # 80 g, ASK
    assert classify(inform, 80)[0] == WRONG and classify(inform, 45)[0] == RIGHT
    assert classify(ask_qty, 80)[0] == UNNEEDED and classify(ask_qty, 40)[0] == RIGHT and classify(inform, None)[0] == NOT_JUDGED
    rows = [Row(order_label=l, decision="X", cairn_text="t", est_carbs_g=1, user_carbs_g=1, user_entries=1, verdict=v, why="w")
            for l, v in (("A", RIGHT), ("B", WRONG), ("C", UNNEEDED))]
    out = render(rows, "T", 10, (30, 120))
    assert out.index("### B") < out.index("### C") < out.index("### A")
    assert "%" not in out and "accuracy" not in out.lower() and "better" not in out.lower()


# ---- Shared meals: 2+ mains of ANY kind (standalone or inside a meal) ask "How many were yours?" ----
MEALS = {**IMAP, ("x", "Burger Meal"): {"nutrition_key": "MEAL", "role": "main"},
         ("x", "Chicken"): {"nutrition_key": "x.burger", "role": "main"}}

def test_meal_component_plus_standalone_main_asks():
    # meal container + its own burger + a separate burger = 2 burgers
    d = decide(order([Item(name="Burger Meal", qty=1), Item(name="Burger", qty=1), Item(name="Fries", qty=1),
                      Item(name="Burger", qty=1)]), NUT, MEALS, MMAP)
    assert d.decision == "ASK" and d.questions[0] == "Your order had 2x Burger. How many were yours?"

def test_two_different_mains_ask():
    d = decide(order([Item(name="Burger", qty=1), Item(name="Chicken", qty=1)]), NUT, MEALS, MMAP)
    assert d.decision == "ASK" and "1x Burger and 1x Chicken" in d.questions[0] and "How many were yours" in d.questions[0]
    assert decide(order([Item(name="Burger", qty=1), Item(name="Chicken", qty=1)]), NUT, MEALS, MMAP,
                  Config(ask_on_mixed_mains=False)).decision == "INFORM"

def test_one_meal_with_its_own_main_does_not_ask_how_many():
    d = decide(order([Item(name="Burger Meal", qty=1), Item(name="Burger", qty=1), Item(name="Fries", qty=1)]), NUT, MEALS, MMAP)
    assert d.decision == "INFORM" and d.est_carbs_g == 70

# ---- Zero-sugar drink RULE (not a nutrition value) ----
def test_plain_diet_drink_without_official_number_gets_no_question_and_a_log_note():
    d = decide(order([Item(name="Burger", qty=1), Item(name="Medium Diet Coke", qty=1)]), NUT, IMAP, MMAP)
    assert d.decision == "INFORM" and d.questions == [] and d.est_carbs_g == 40
    assert any(n.startswith("zero_sugar_drink:") and "not by a nutrition value" in n for n in d.notes)

def test_diet_drink_with_an_unclear_flavor_is_named_not_counted():
    d = decide(order([Item(name="Diet Coke", qty=1, modifiers=[Modifier(text="Add Flavor", action="add")])]), NUT, IMAP, MMAP)
    assert d.decision == "INFORM" and not d.questions and d.uncounted and d.est_carbs_g is None

def test_regular_drink_without_official_number_is_named_not_asked():
    d = decide(order([Item(name="Medium Coke", qty=1)]), NUT, IMAP, MMAP)
    assert d.decision == "INFORM" and not d.questions and d.uncounted == ['"Medium Coke": carbs unknown, nothing was counted for it.']

def test_official_zero_is_used_when_listed():
    nut = {**NUT, "x.diet": {"carbs_g": 0.0}}
    imap = {**IMAP, ("x", "Lg drink"): {"nutrition_key": "FLAVOR_CHOICE", "role": "drink"}}
    mmap = {**MMAP, ("x", "diet coke"): {"class": "known", "nutrition_key": "x.diet"}}
    d = decide(order([Item(name="Lg drink", qty=1, modifiers=[Modifier(text="diet coke", action="choice")])]), nut, imap, mmap)
    assert d.decision == "SKIP" and d.est_carbs_g == 0 and not d.notes and not d.questions   # 0 g < skip floor
    d = decide(order([Item(name="Lg drink", qty=1)]), nut, imap, mmap)                     # no flavor -> unknown, named, not asked
    assert d.decision == "INFORM" and d.uncounted and not d.questions

# ---- boundary.py (fake transport; nothing leaves the box). Review findings in brackets. ----
TOKEN = "cairnfake-4242deadbeef0000"   # fake; has the Nightscout access-token shape boundary.py accepts (N2)
HOST = DUMMY_HOST   # made-up site from conftest; the user's real one is only in git-ignored local/allowed_host.txt

class FakeReply(io.BytesIO):
    """Stands in for a server reply. Tests here never import a network module (see the tripwire)."""
    def __init__(self, code, headers=None, body=b"[]"):
        super().__init__(body); self.code, self.status, self.msg = code, code, "fake"
        self.headers = {"Content-Type": "application/json; charset=utf-8"} if headers is None else headers
    def info(self): return self.headers

def _fake_transport(monkeypatch, behave, auth="header"):
    import cairn.boundary as b
    monkeypatch.setattr(b, "ALLOWED_HOSTS", (HOST,))
    monkeypatch.setattr(b, "AUTH", auth)
    monkeypatch.setenv("NIGHTSCOUT_URL", "https://" + HOST)
    monkeypatch.setenv("NIGHTSCOUT_READ_TOKEN", TOKEN)
    calls = []
    def fake_https_open(req):
        assert req.get_method() == "GET" and req.data is None, "transport saw a non-GET request"   # [M6]
        calls.append((req.full_url, dict(req.header_items())))
        return behave(req, b)
    handler = next(h for h in b._OPENER.handlers if type(h).__name__ == "HTTPSHandler")
    monkeypatch.setattr(handler, "https_open", fake_https_open)
    return b, calls

def _reply(code, headers=None, body=b"[]"):
    return lambda req, b: FakeReply(code, headers, body)

def _frames(tb):
    while tb is not None:
        yield tb.tb_frame; tb = tb.tb_next

def _no_token(err):
    """[M1, M3] the message names no secret, nothing is chained, and no frame in the traceback holds the token."""
    assert TOKEN not in str(err) and TOKEN not in repr(err) and HOST not in str(err)
    assert err.__cause__ is None and err.__suppress_context__
    frames = list(_frames(err.__traceback__))[1:]          # skip the test function's own frame
    assert frames, "expected the boundary frame in the traceback"
    for f in frames:
        assert TOKEN not in repr(f.f_locals), f"token in locals of {f.f_code.co_name}"

def _fails(b, path="/api/v1/treatments.json", params=None):
    with pytest.raises(b.NightscoutError) as e:
        b.nightscout_get(path, params or {"count": 1})
    _no_token(e.value)
    return str(e.value)

@pytest.mark.parametrize("code", [301, 302, 303, 307, 308])
@pytest.mark.parametrize("where", ["location", "uri"])                       # [L3] both headers Python follows
def test_boundary_refuses_every_redirect_and_sends_nothing_onward(monkeypatch, code, where):
    b, calls = _fake_transport(monkeypatch, _reply(code, {where: "http://evil.example/steal"}))
    assert "redirect" in _fails(b)
    assert len(calls) == 1 and calls[0][0].startswith("https://ns.example.test/")   # never re-sent to evil.example

def test_boundary_3xx_without_location_is_an_error_not_a_follow(monkeypatch):   # [L3]
    b, calls = _fake_transport(monkeypatch, _reply(302, {}))
    assert _fails(b) == "Nightscout answered HTTP 302" and len(calls) == 1

@pytest.mark.parametrize("code", [300, 304, 401, 404, 500])
def test_boundary_http_errors_never_carry_the_token(monkeypatch, code):
    b, calls = _fake_transport(monkeypatch, _reply(code, {"location": "http://evil.example/"}))
    assert _fails(b) == "Nightscout answered HTTP %d" % code and len(calls) == 1

@pytest.mark.parametrize("exc", [ConnectionRefusedError, TimeoutError, OSError])
def test_boundary_connection_errors_never_carry_the_token(monkeypatch, exc):
    def behave(req, b):
        raise exc("failed for " + req.full_url + " " + repr(req.header_items()))   # the original DOES contain the token
    b, calls = _fake_transport(monkeypatch, behave)
    assert _fails(b, "/api/v1/entries.json") == "could not reach Nightscout (%s)" % exc.__name__
    assert TOKEN in repr(calls[0])    # proves the fake saw the token, so the checks above mean something

def test_boundary_success_path_token_in_header_not_url(monkeypatch):          # [H2] default AUTH = "header"
    b, calls = _fake_transport(monkeypatch, _reply(200, body=b'[{"carbs": 5}]'))
    assert b.nightscout_get("/api/v1/treatments.json", {"count": 1}) == [{"carbs": 5}] and len(calls) == 1
    url, headers = calls[0]
    assert TOKEN not in url and url == "https://ns.example.test/api/v1/treatments.json?count=1"
    assert headers.get("Api-secret") == TOKEN   # urllib capitalizes header names; Node lower-cases them on arrival

def test_boundary_query_fallback_puts_token_in_url(monkeypatch):              # [H2] documented fallback
    b, calls = _fake_transport(monkeypatch, _reply(200), auth="query")
    assert b.nightscout_get("/api/v1/entries.json", {"count": 1}) == []
    url, headers = calls[0]
    assert url.endswith("?count=1&token=" + TOKEN) and "Api-secret" not in headers

def test_boundary_unknown_auth_setting_fails_closed(monkeypatch):
    b, calls = _fake_transport(monkeypatch, _reply(200), auth="bearer")
    assert "AUTH" in _fails(b) and calls == []

@pytest.mark.parametrize("url", [
    "https://ns.example.test/ns ", "https://ns.example.test\r", "https://ns.example.test\n",   # [H1] stray whitespace
    " https://ns.example.test", "https://ns.example.test/x/api/v1/devicestatus.json?a=",          # [M5] path bypass
    "https://ns.example.test?a=1", "https://ns.example.test#f", "https://ns.example.test/ns",
    "https://u@ns.example.test", "https://ns@evil.example", "https://ns.example.test:8443",
    "https://127.0.0.1", "https://[::1]", "https://evil.example", "http://ns.example.test",
    "https://ns.example.test.evil.example", "https://ns.exämple.test", "ns.example.test", ""])
def test_boundary_rejects_every_bad_base_url_before_sending(monkeypatch, url):   # [H1, M5]
    b, calls = _fake_transport(monkeypatch, _reply(200))
    monkeypatch.setenv("NIGHTSCOUT_URL", url)
    assert "NIGHTSCOUT_URL" in _fails(b) and calls == []

@pytest.mark.parametrize("url", ["https://ns.example.test", "https://ns.example.test/",
                                 "https://NS.example.test", "https://ns.example.test:443"])
def test_boundary_accepts_the_plain_base_url(monkeypatch, url):
    b, calls = _fake_transport(monkeypatch, _reply(200))
    monkeypatch.setenv("NIGHTSCOUT_URL", url)
    assert b.nightscout_get("/api/v1/entries.json", {}) == [] and calls[0][0].startswith("https://ns.example.test")

def test_boundary_pins_exactly_one_host():   # [M5] the allowed site is a constant, not a setting
    import cairn.boundary as b
    assert len(b.ALLOWED_HOSTS) == 1 and "." in b.ALLOWED_HOSTS[0]

@pytest.mark.parametrize("missing", ["NIGHTSCOUT_URL", "NIGHTSCOUT_READ_TOKEN"])
def test_boundary_missing_setting_is_nightscout_error_not_keyerror(monkeypatch, missing):   # [M3]
    b, calls = _fake_transport(monkeypatch, _reply(200))
    monkeypatch.delenv(missing)
    _fails(b); assert calls == []

@pytest.mark.parametrize("tok", ["short", "has space in it 12345", "x" * 300, "tok\r\nX-Evil: 1aaaaaaaaaaa",
    "a94a8fe5ccb19ba61c4c0873d391e987982fbbd3",                      # [N2] a SHA-1 of an API secret (admin!) is refused
    "this is my long pass phrase", "Cairn-0123456789abcdef",          # [N2] a raw API secret; capital letters
    "elevenchars-0123456789abcdef", "cairn-0123456789abcde", "cairn-0123456789abcdeg", " cairn-0123456789abcdef"])
def test_boundary_malformed_token_refused_without_echo(monkeypatch, tok):
    b, calls = _fake_transport(monkeypatch, _reply(200))
    monkeypatch.setenv("NIGHTSCOUT_READ_TOKEN", tok)
    msg = _fails(b); assert tok not in msg and calls == []

def test_boundary_accepts_real_nightscout_token_shapes(monkeypatch):   # [N2] storage.js: name[:10] + "-" + 16 hex
    for tok in ("cairn-0123456789abcdef", "a-0123456789abcdef", "user_read-0123456789abcdef"):
        b, calls = _fake_transport(monkeypatch, _reply(200))
        monkeypatch.setenv("NIGHTSCOUT_READ_TOKEN", tok)
        assert b.nightscout_get("/api/v1/entries.json", {}) == [] and calls[0][1]["Api-secret"] == tok

def test_boundary_bad_token_message_explains_without_echo(monkeypatch):   # [N2]
    b, calls = _fake_transport(monkeypatch, _reply(200))
    monkeypatch.setenv("NIGHTSCOUT_READ_TOKEN", "a94a8fe5ccb19ba61c4c0873d391e987982fbbd3")
    msg = _fails(b)
    assert "not a Nightscout access token" in msg and "hash is refused" in msg and "a94a8f" not in msg and calls == []

def _role_server(check_reply):
    """Fake Nightscout for the role check: a normal read works; the write-permission check answers `check_reply`."""
    def behave(req, b):
        return check_reply(req, b) if "/debug/check/" in req.full_url else FakeReply(200)
    return behave

def test_role_check_passes_only_when_nightscout_refuses_write(monkeypatch):   # [N2] first-run check, GET only
    b, calls = _fake_transport(monkeypatch, _role_server(_reply(401)))
    b.first_run_role_check()
    assert [c[0].split("?")[0] for c in calls] == ["https://ns.example.test/api/v1/entries.json",
        "https://ns.example.test/api/v2/authorization/debug/check/api:treatments:create"]   # the fake also proves both were GETs
    assert all(c[1]["Api-secret"] == TOKEN and TOKEN not in c[0] for c in calls)

@pytest.mark.parametrize("check,want", [(_reply(200, body=b'{"check": true}'), "may be able to write"),   # admin / careportal
                                        (_reply(404), "HTTP 404"), (_reply(500), "HTTP 500")])        # check didn't run
def test_role_check_fails_closed_otherwise(monkeypatch, check, want):
    b, _ = _fake_transport(monkeypatch, _role_server(check))
    with pytest.raises(b.NightscoutError, match=want) as e:
        b.first_run_role_check()
    assert TOKEN not in str(e.value)

def test_role_check_needs_header_mode(monkeypatch):   # in ?token= mode Nightscout's check would say 401 for any token
    b, calls = _fake_transport(monkeypatch, _role_server(_reply(401)), auth="query")
    with pytest.raises(b.NightscoutError, match="AUTH = header"):
        b.first_run_role_check()
    assert calls == []

def test_token_file_is_used_only_if_private(monkeypatch, tmp_path):   # [L4] read just before use from a chmod 600 file
    b, calls = _fake_transport(monkeypatch, _reply(200))
    monkeypatch.delenv("NIGHTSCOUT_READ_TOKEN")
    f = tmp_path / "token"; f.write_text("cairn-0123456789abcdef\n"); f.chmod(0o600)
    monkeypatch.setenv("NIGHTSCOUT_READ_TOKEN_FILE", str(f))
    assert b.nightscout_get("/api/v1/entries.json", {}) == [] and calls[0][1]["Api-secret"] == "cairn-0123456789abcdef"
    f.chmod(0o644)
    msg = _fails(b); assert "chmod 600" in msg and "0123456789abcdef" not in msg and len(calls) == 1

# [M2] size cap, total deadline, status and content type
def test_boundary_refuses_oversized_content_length(monkeypatch):
    b, _ = _fake_transport(monkeypatch, _reply(200, {"Content-Type": "application/json", "Content-Length": "2000001"}))
    assert "too large" in _fails(b)

def test_boundary_refuses_oversized_body_without_length(monkeypatch):
    b, _ = _fake_transport(monkeypatch, _reply(200, body=b"[" + b"0," * 1_100_000 + b"0]"))
    assert "too large" in _fails(b)

class SlowReply(FakeReply):
    def read1(self, n=-1):
        import time; time.sleep(0.02); return super().read1(1)          # one byte at a time, slowly

def test_boundary_total_deadline_stops_a_slow_drip(monkeypatch):
    b, _ = _fake_transport(monkeypatch, lambda req, b: SlowReply(200, body=b"[" + b" " * 500 + b"]"))
    monkeypatch.setattr(b, "DEADLINE_S", 0.1)
    import time; t0 = time.monotonic()
    assert "too slow" in _fails(b) and time.monotonic() - t0 < 2

@pytest.mark.parametrize("headers,code", [({"Content-Type": "text/html"}, 200), ({}, 200),
                                          ({"Content-Type": "application/json"}, 203)])
def test_boundary_requires_status_200_and_json(monkeypatch, headers, code):
    b, _ = _fake_transport(monkeypatch, _reply(code, headers, b"<html>login</html>"))
    assert "without JSON" in _fails(b)

# [M3] every other failure still comes out as NightscoutError with no detail
class IncompleteRead(Exception):
    """Same name and base kind (not an OSError) as Python's truncated-body error, without importing a network module."""

class TruncatedReply(FakeReply):
    def read1(self, n=-1):
        raise IncompleteRead(b'[{"carbs": 60, "secret_health": 1')

@pytest.mark.parametrize("body,want", [
    (b"[" * 200_000 + b"]" * 200_000, "unexpected failure (RecursionError)"),
    (b'[{"carbs": 60, "health": "private"', "unexpected failure (JSONDecodeError)"),
    (b"\xff\xfe[]", "unexpected failure (UnicodeDecodeError)"),
    (b'{"carbs": 60}', "reply was not a list of records"),
    (b"[NaN]", "reply contained NaN"), (b'[{"carbs": Infinity}]', "reply contained Infinity"),
    (b"[-Infinity]", "reply contained -Infinity")])
def test_boundary_bad_bodies_fail_closed_without_detail(monkeypatch, body, want):
    b, _ = _fake_transport(monkeypatch, _reply(200, body=body))
    msg = _fails(b); assert msg == want and "private" not in msg

def test_boundary_truncated_body_fails_closed(monkeypatch):
    b, _ = _fake_transport(monkeypatch, lambda req, b: TruncatedReply(200))
    assert _fails(b) == "unexpected failure (IncompleteRead)"

def test_boundary_token_never_in_frame_locals_query_mode_too(monkeypatch):   # [M1] even when the token is in the URL
    b, _ = _fake_transport(monkeypatch, _reply(500), auth="query")
    _fails(b)

# [N3] a server-controlled _id is cut to about 40 characters in error text
def test_bad_row_error_truncates_long_server_id():
    t = datetime(2026, 10, 1, 18, 0, tzinfo=timezone.utc)
    long_id = "A" * 30 + "TAIL-THAT-MUST-NOT-APPEAR" * 20
    with pytest.raises(BadNightscoutData) as e:
        read_carb_entries(t - timedelta(hours=1), t + timedelta(hours=3),
                          fetch=lambda p, q: [{"_id": long_id, "carbs": "50", "created_at": "2026-10-01T18:00:00Z"}])
    assert "MUST-NOT" not in str(e.value) and "'" + "A" * 30 in str(e.value) and len(str(e.value)) < 200

# Known limit made visible: one bad row blanks the run, so the report must say so loudly (not look empty and clean)
def test_bad_nightscout_data_becomes_a_visible_alert_not_an_empty_result():
    from cairn.run import nightscout_entries
    t = datetime(2026, 10, 1, 18, 0, tzinfo=timezone.utc)
    entries, alert = nightscout_entries(t, t, fetch=lambda p, q: [{"carbs": 40, "created_at": "2026-10-01T18:00:00"}])
    assert entries is None and "NO receipt was judged" in alert and "time zone" in alert
    report = render([], "Stage 0 report", 10, (30, 120), alert)
    assert report.splitlines()[2].startswith("> **⚠ ALERT: Nightscout check failed")
    assert "ALERT" not in render([], "Stage 0 report", 10, (30, 120))

def test_nightscout_error_also_becomes_an_alert():
    from cairn.boundary import NightscoutError
    from cairn.run import nightscout_entries
    def down(p, q): raise NightscoutError("Nightscout answered HTTP 401")
    t = datetime(2026, 10, 1, 18, 0, tzinfo=timezone.utc)
    entries, alert = nightscout_entries(t, t, fetch=down)
    assert entries is None and "HTTP 401" in alert

# ---- Drink add-on rule: zero_sugar_drink_addon / official_addon / unknown_not_counted ----
from cairn.engine import RULES

DRINKS = {("x", "Diet Coke"): {"nutrition_key": "x.diet", "role": "drink"}, ("x", "Coke"): {"nutrition_key": "x.coke", "role": "drink"}}
DNUT = {**NUT, "x.diet": {"carbs_g": 0.0}, "x.coke": {"carbs_g": 40.0}, "x.lime_addin": {"carbs_g": 2.0}, "x.vanilla": {"carbs_g": 12.0}}
DMAP = {**MMAP, ("x", "Add Lime Flavor"): {"class": "known", "nutrition_key": "x.lime_addin"},
        ("x", "Add Vanilla Flavor"): {"class": "known", "nutrition_key": "x.vanilla"}}

def drink(name, *mods):
    return order([Item(name=name, qty=1, modifiers=[Modifier(text=m, action="add") for m in mods])])

@pytest.mark.parametrize("mod", ["Add Regular Lime Fruit", "Add Lime Wedge", "Lemon Wedges", "Add Diet Cherry Flavor",
                                 "Add Sugar-Free Vanilla Flavor", "Add Zero Sugar Mango Add-In"])
def test_zero_sugar_drink_plus_fruit_or_sugar_free_flavor_is_zero_and_never_asks(mod):
    d = decide(drink("Diet Coke", mod), DNUT, DRINKS, DMAP)
    assert d.decision == "SKIP" and d.est_carbs_g == 0 and not d.questions and not d.uncounted
    assert any(n.startswith("zero_sugar_drink_addon:") for n in d.notes)

def test_addon_rule_only_applies_to_zero_sugar_drinks():
    d = decide(drink("Coke", "Add Lime Wedge"), DNUT, DRINKS, DMAP)          # sugared drink: wedge is NOT zeroed by the rule
    assert not any("zero_sugar_drink_addon" in n for n in d.notes) and d.uncounted

def test_sugared_addon_uses_official_number():
    d = decide(drink("Diet Coke", "Add Vanilla Flavor"), DNUT, DRINKS, DMAP)
    assert d.decision == "INFORM" and d.est_carbs_g == 12 and any(n.startswith("official_addon:") for n in d.notes)

def test_flavor_not_called_sugar_free_is_not_zeroed():
    # "Lime Flavor" doesn't say diet/sugar-free -> official value (2 g), never 0 by rule
    d = decide(drink("Diet Coke", "Add Lime Flavor", "Add Vanilla Flavor"), DNUT, DRINKS, DMAP)
    assert d.est_carbs_g == 14 and not any("zero_sugar_drink_addon" in n for n in d.notes)

def test_addon_with_no_official_number_gets_one_unknown_line_not_a_question():
    d = decide(drink("Diet Coke", "Add Mystery Syrup"), DNUT, DRINKS, DMAP)
    assert d.decision == "INFORM" and not d.questions and d.text.count("Not counted:") == 1
    assert d.uncounted == ['"Add Mystery Syrup" on "Diet Coke": carbs unknown, nothing was counted for it.']

def test_unknown_item_blocks_skip():
    # counted part is 0 g (< skip floor) but something is unknown: Cairn must still say so, not stay silent
    d = decide(drink("Diet Coke", "Add Mystery Syrup"), DNUT, DRINKS, DMAP)
    assert d.decision != "SKIP"

def test_ask_text_has_no_gram_questions_and_lists_unknowns():
    d = decide(order([Item(name="Burger", qty=2), Item(name="Mystery Wrap", qty=1)]), NUT, IMAP, MMAP)
    assert d.decision == "ASK" and d.questions == ["Your order had 2x Burger. How many were yours?"]
    assert "Not counted: \"Mystery Wrap\"" in d.text

def test_every_decision_has_a_rule_and_one_sentence_reason():
    cases = [order([Item(name="Burger", qty=1)]), order([Item(name="Burger", qty=2)]),
             order([Item(name="Burger", qty=1), Item(name="Chicken", qty=1)]), drink("Diet Coke", "Add Lime Wedge"),
             order([Item(name="Mystery Wrap", qty=1)])]
    got = set()
    for o in cases:
        d = decide(o, {**DNUT}, {**MEALS, **DRINKS}, DMAP)
        assert d.rule in RULES and d.reason == RULES[d.rule] and d.reason.endswith(".") and d.reason.count(". ") == 0
        got.add(d.rule)
    assert got == {"all_official", "multiple_of_one_main", "mixed_mains", "under_skip_floor", "inform_with_unknown"}
    for name, sentence in RULES.items():
        assert sentence.endswith(".") and sentence.count(". ") == 0, name

def test_report_shows_rule_and_reason():
    d = decide(order([Item(name="Mystery Wrap", qty=1), Item(name="Fries", qty=1)]), NUT, IMAP, MMAP)
    v, why = classify(d, 80, 10)
    assert v == WRONG and "not counted" in why
    assert classify(d, 35, 10)[0] == RIGHT
    r = Row(order_label="A", decision=d.decision, cairn_text=d.text, est_carbs_g=d.est_carbs_g, user_carbs_g=80, user_entries=1,
            verdict=v, why=why, rule=d.rule, reason=d.reason, known_carbs_g=d.known_carbs_g, uncounted=d.uncounted)
    out = render([r], "T", 10, (30, 120))
    assert "- Rule: `inform_with_unknown` — " + d.reason in out and "counted 30 g; 1 item not counted" in out

def _real_sonic(case):
    p = os.path.join(DATA, "receipts", private_cases()[case] + ".json")
    if not os.path.exists(p): pytest.skip("private receipt not present")
    from cairn.parsers import parse
    from cairn.nutrition import load_item_map, load_modifier_map, load_nutrition
    return decide(parse(json.load(open(p, encoding="utf-8"))), load_nutrition(), load_item_map(), load_modifier_map())

def test_real_sonic_diet_coke_with_lime_fruit_is_not_asked():
    d = _real_sonic("sonic_diet_coke_lime_fruit")         # RT 44 Diet Coke + Easy Ice + Regular Lime Fruit
    assert d.decision == "SKIP" and d.est_carbs_g == 0 and not d.questions and not d.uncounted
    assert any(n.startswith("zero_sugar_drink_addon:") and "Lime Fruit" in n for n in d.notes)

def test_real_sonic_diet_cherry_drops_and_extra_lime_uses_official_value():
    d = _real_sonic("sonic_diet_cherry_extra_lime")         # RT 44 Diet Cherry Limeade + Extra Diet Cherry Flavor + Extra Lime Flavor
    assert not d.questions and not d.uncounted and d.decision == "INFORM"
    assert any(n.startswith("zero_sugar_drink_addon:") and "Diet Cherry Flavor" in n for n in d.notes)
    assert any(n.startswith("official_addon:") and "Extra Lime Flavor" in n and "2 g" in n for n in d.notes)
    assert d.est_carbs_g == 6                     # 4 g drink + 2 g Lime Add-In RT 44, both from the Sept 2026 Sonic brochure

# ---- Stage 0 with NO Nightscout (the user, 2026-10-28): no token, no allowed_host.txt, boundary.py never imported ----
import sys

class _BlockBoundary:
    """A meta-path finder that makes any import of cairn.boundary fail loudly, as if local/allowed_host.txt were missing."""
    def find_spec(self, name, path=None, target=None):
        if name == "cairn.boundary":
            raise ImportError("cairn.boundary must not be imported in Stage 0")
        return None

@pytest.fixture
def no_boundary(monkeypatch):
    for k in ("NIGHTSCOUT_URL", "NIGHTSCOUT_READ_TOKEN", "NIGHTSCOUT_READ_TOKEN_FILE", "CAIRN_USE_NIGHTSCOUT"):
        monkeypatch.delenv(k, raising=False)
    for m in ("cairn.boundary", "cairn.run", "cairn.nightscout", "cairn.user_entries", "cairn.errors"):
        monkeypatch.delitem(sys.modules, m, raising=False)       # restored after the test
    monkeypatch.setattr(sys, "meta_path", [_BlockBoundary()] + sys.meta_path)
    yield
    assert "cairn.boundary" not in sys.modules

def _fixture_data(tmp_path):
    """SYNTHETIC fixtures only: an invented Burger King-shaped receipt, invented item names and invented carb numbers."""
    d = tmp_path / "data"; (d / "receipts").mkdir(parents=True); (d / "nutrition").mkdir(); (d / "mappings").mkdir()
    (d / "nutrition" / "nutrition.json").write_text(json.dumps([{"key": "test.burger", "carbs_g": 40.0}, {"key": "test.fries", "carbs_g": 30.0}]))
    (d / "mappings" / "item_map.csv").write_text("chain,receipt_name,nutrition_key,role,status,note\n"
                                                  "burger_king,Test Burger,test.burger,main,synthetic,\n"
                                                  "burger_king,Test Fries,test.fries,side,synthetic,\n")
    (d / "mappings" / "modifier_map.csv").write_text("chain,modifier,class,nutrition_key,status,note\n")
    def receipt(mid, when, lines):
        body = "\n".join(["Thanks", "located at", "1 Test Way.", "five! survey", *lines, "Subtotal", "$9.00"])
        (d / "receipts" / f"{mid}.json").write_text(json.dumps({"message_id": mid, "from": "receipts@bk.com", "subject": "t",
                                                                "date_utc": when, "body": body, "truncated": False}))
    receipt("syn-1", "2026-01-05T19:00:00Z", ["1", "Test Burger", "$5.00", "1", "Test Fries", "$4.00"])   # INFORM 70 g
    receipt("syn-2", "2026-01-06T19:00:00Z", ["2", "Test Burger", "$10.00"])                              # ASK (qty 2)
    receipt("syn-3", "2026-01-07T19:00:00Z", ["1", "Mystery Wrap", "$6.00"])                              # nothing official
    return d

def test_stage0_dry_run_without_nightscout_or_host_file(no_boundary, tmp_path):
    from cairn.run import GRADING_SKIPPED, run, stage0_entries
    entries, alert, note = stage0_entries(str(tmp_path / "absent.csv"))
    assert (entries, alert, note) == (None, None, GRADING_SKIPPED)
    orders, failures, rows, asks, report = run(str(_fixture_data(tmp_path)), str(tmp_path / "t.sqlite"), entries=entries,
                                               alert=alert, note=note)
    assert len(orders) == 3 and failures == [] and len(rows) == 3
    assert "> Grading against your own carb entries was skipped" in report and "ALERT" not in report
    assert all(r.verdict == NOT_JUDGED and r.rule and r.reason for r in rows)
    assert all("grading skipped" in r.why for r in rows) and "the user logged: not checked" in report and "none found" not in report
    assert report.count("- Rule: `") == 3 and len(asks) == 3
    inform = next(r for r in rows if "syn-1" in r.order_label)
    assert inform.decision == "INFORM" and inform.est_carbs_g == 70.0

def test_real_reader_is_off_by_default_and_never_imports_boundary(no_boundary):
    from cairn.errors import NightscoutError
    from cairn.nightscout import read_carb_entries as rce
    t = datetime(2026, 10, 1, tzinfo=TZ)
    with pytest.raises(NightscoutError, match="Nightscout is off"):
        rce(t, t)
    assert rce(t, t, fetch=lambda p, q: []) == []   # a passed-in fake fetch still works (tests only)

def test_boundary_still_reexports_the_shared_error():
    import cairn.boundary as b
    from cairn.errors import NightscoutError
    assert b.NightscoutError is NightscoutError

def test_user_entries_file_absent_means_none(tmp_path):
    from cairn.user_entries import load_user_entries
    assert load_user_entries(str(tmp_path / "nope.csv")) is None

def test_user_entries_file_parses_strictly(tmp_path):
    from cairn.user_entries import load_user_entries
    f = tmp_path / "b.csv"; f.write_text("time,carbs_g\n2026-01-05T12:10:00-07:00,42.5\n2026-01-04T18:00:00Z,10\n")
    e = load_user_entries(str(f))
    assert [(x.at.isoformat(), x.carbs_g) for x in e] == [("2026-01-04T18:00:00+00:00", 10.0), ("2026-01-05T19:10:00+00:00", 42.5)]

@pytest.mark.parametrize("row,why", [("2026-01-05T12:10:00,40", "no time zone"), ("yesterday,40", "not an ISO"),
                                     ("2026-01-05T12:10:00Z,forty", "not a number"), ("2026-01-05T12:10:00Z,0", "above 0"),
                                     ("2026-01-05T12:10:00Z,nan", "above 0"), ("2026-01-05T12:10:00Z,600", "at most")])
def test_user_entries_bad_rows_fail_closed_with_row_number(tmp_path, row, why):
    from cairn.user_entries import BadEntriesFile, load_user_entries
    f = tmp_path / "b.csv"; f.write_text("time,carbs_g\n2026-01-05T12:00:00Z,30\n" + row + "\n")
    with pytest.raises(BadEntriesFile, match="row 3") as e:
        load_user_entries(str(f))
    assert why in str(e.value)

def test_user_entries_bad_header(tmp_path):
    from cairn.user_entries import BadEntriesFile, load_user_entries
    f = tmp_path / "b.csv"; f.write_text("when,grams\n2026-01-05T12:00:00Z,30\n")
    with pytest.raises(BadEntriesFile, match="header"):
        load_user_entries(str(f))

def test_stage0_grades_against_entries_file_when_present(no_boundary, tmp_path):
    from cairn.run import run, stage0_entries
    f = tmp_path / "b.csv"; f.write_text("time,carbs_g\n2026-01-05T12:10:00-07:00,70\n")   # synthetic: matches syn-1 only
    entries, alert, note = stage0_entries(str(f))
    assert alert is None and note is None and len(entries) == 1
    _, _, rows, _, report = run(str(_fixture_data(tmp_path)), str(tmp_path / "t.sqlite"), entries=entries)
    by = {r.order_label.split("msg ")[1].rstrip(")"): r for r in rows}
    assert by["syn-1"].verdict == RIGHT and by["syn-2"].verdict == NOT_JUDGED and "skipped" not in report

def test_stage0_bad_entries_file_is_a_loud_alert(no_boundary, tmp_path):
    from cairn.run import run, stage0_entries
    f = tmp_path / "b.csv"; f.write_text("time,carbs_g\n2026-01-05T12:10:00,70\n")
    entries, alert, note = stage0_entries(str(f))
    assert entries is None and "NO receipt was graded" in alert and "time zone" in alert
    _, _, rows, _, report = run(str(_fixture_data(tmp_path)), str(tmp_path / "t.sqlite"), entries=entries, alert=alert, note=note)
    assert "⚠ ALERT" in report and all("refused" in r.why for r in rows)

def test_entries_file_is_git_ignored():
    from cairn.user_entries import USER_CSV
    from conftest import ROOT
    assert os.path.relpath(USER_CSV, ROOT) == os.path.join("local", "user_carbs.csv")
    assert "local/" in open(os.path.join(ROOT, ".gitignore"), encoding="utf-8").read().splitlines()


# ---- Learned "all mine" contexts (the user, 2026-10-28: "Cairn should learn this stuff about everybody") ----
from cairn.learned import Answer, band, context, learned_solo
from cairn.simulate import BadFactsFile, load_facts, simulated_answer

MIXED = [Item(name="Burger", qty=1), Item(name="Chicken", qty=1)]

def at(items, when, store="Test St", mid="o1"):
    return Order(message_id=mid, chain="x", store=store, local_time=when, time_source="receipt", order_number=mid, items=items)

def thu(day, h=12, m=0):                                    # Oct 1/8/15/22/29 2026 are Thursdays
    return datetime(2026, 10, day, h, m, tzinfo=TZ)

def ans(when, mine=True, store="Test St", user="u1", mid=None):
    return Answer(user_id=user, message_id=mid or f"a{when:%m%d%H%M}", at=when, chain="x", store=store, all_mine=mine)

THREE = [ans(thu(1)), ans(thu(8)), ans(thu(15))]

def test_three_all_mine_answers_in_same_context_inform_with_learned_rule():
    d = decide(at(MIXED, thu(22)), NUT, MEALS, MMAP, history=THREE, user_id="u1")
    assert d.decision == "INFORM" and d.rule == "learned_solo_context" and d.questions == [] and d.est_carbs_g == 80
    assert d.reason == "You've said these were all yours the last 3 times here."
    assert any(n.startswith("learned_solo_context:") for n in d.notes)

def test_fewer_than_n_answers_still_asks_and_n_is_a_setting():
    assert decide(at(MIXED, thu(22)), NUT, MEALS, MMAP, history=THREE[:2], user_id="u1").rule == "mixed_mains"
    d = decide(at(MIXED, thu(22)), NUT, MEALS, MMAP, Config(learn_solo_after=2), history=THREE[:2], user_id="u1")
    assert d.rule == "learned_solo_context" and d.reason == "You've said these were all yours the last 2 times here."
    assert decide(at(MIXED, thu(22)), NUT, MEALS, MMAP, Config(learn_solo_after=0), history=THREE, user_id="u1").rule == "mixed_mains"

def test_one_not_all_mine_in_the_last_n_keeps_asking():
    h = [ans(thu(1)), ans(thu(8), mine=False), ans(thu(15))]
    assert decide(at(MIXED, thu(22)), NUT, MEALS, MMAP, history=h, user_id="u1").rule == "mixed_mains"
    h4 = [ans(datetime(2026, 9, 24, 12, 0, tzinfo=TZ), mine=False)] + THREE        # older "no" falls outside the last 3
    assert decide(at(MIXED, thu(29)), NUT, MEALS, MMAP, history=h4, user_id="u1").rule == "learned_solo_context"

def test_two_of_the_same_main_always_asks_even_in_a_learned_context():
    d = decide(at([Item(name="Burger", qty=2)], thu(22)), NUT, MEALS, MMAP, history=THREE, user_id="u1")
    assert d.decision == "ASK" and d.rule == "multiple_of_one_main"

@pytest.mark.parametrize("when,store", [(datetime(2026, 10, 21, 12, 0, tzinfo=TZ), "Test St"),   # different weekday
                                        (thu(22, 19, 0), "Test St"),                             # different time band
                                        (thu(22), "Other Rd")])                                  # different store
def test_learning_does_not_spill_into_other_contexts(when, store):
    assert decide(at(MIXED, when, store=store), NUT, MEALS, MMAP, history=THREE, user_id="u1").rule == "mixed_mains"

def test_learning_is_per_user_and_ignores_future_answers():
    assert decide(at(MIXED, thu(22)), NUT, MEALS, MMAP, history=THREE, user_id="someone-else").rule == "mixed_mains"
    assert decide(at(MIXED, thu(1)), NUT, MEALS, MMAP, history=[ans(thu(8)), ans(thu(15)), ans(thu(22))],
                  user_id="u1").rule == "mixed_mains"

def test_context_normalises_store_text_and_converts_utc():
    h = [ans(thu(1), store="  TEST   st "), ans(thu(8)), ans(thu(15))]
    o = at(MIXED, datetime(2026, 10, 22, 18, 0, tzinfo=timezone.utc))            # 18:00Z = noon Mountain time
    assert decide(o, NUT, MEALS, MMAP, history=h, user_id="u1").rule == "learned_solo_context"
    assert context("x", "Test St", thu(1), "America/Boise") == ("x", "test st", "Thu", "lunch")

def test_time_bands_edges_and_setting():
    from datetime import time as T
    assert [band(T(*hm)) for hm in [(4, 59), (5, 0), (10, 29), (10, 30), (14, 30), (17, 0), (21, 30)]] == \
        ["night", "breakfast", "breakfast", "lunch", "afternoon", "dinner", "late"]
    assert band(T(12, 0), [("all", "00:00")]) == "all"
    assert learned_solo(THREE, "x", "Test St", thu(22, 23, 0), "America/Boise", "u1", 3, [("all", "00:00")])

def test_learned_inform_with_unknown_item_names_it_and_counts_nothing_for_it():
    d = decide(at(MIXED + [Item(name="Mystery Wrap", qty=1)], thu(22)), NUT, MEALS, MMAP, history=THREE, user_id="u1")
    assert d.rule == "learned_solo_context" and d.est_carbs_g is None and d.known_carbs_g == 80 and "Mystery Wrap" in d.text

def test_answers_round_trip_through_sqlite(tmp_path):
    db = store.connect(str(tmp_path / "a.sqlite"))
    for a in THREE + [ans(thu(1), user="u2")]:
        store.save_answer(db, a)
    got = store.load_answers(db, "u1")
    assert [a.at for a in got] == [a.at for a in THREE] and all(a.all_mine and a.source == "user" for a in got)

def test_run_replays_in_order_and_only_learns_from_questions_it_asked(tmp_path, monkeypatch):
    import cairn.run as R
    orders = [at(MIXED, thu(day), mid=f"r{day}") for day in (1, 8, 15, 22, 29)]
    monkeypatch.setattr(R, "load_nutrition", lambda d: NUT); monkeypatch.setattr(R, "load_item_map", lambda d: MEALS)
    monkeypatch.setattr(R, "load_modifier_map", lambda d: MMAP); monkeypatch.setattr(R, "load_orders", lambda d: (orders, []))
    asked = []
    def answer_for(o):
        asked.append(o.message_id)
        return Answer(user_id="u1", message_id=o.message_id, at=o.local_time, chain=o.chain, store=o.store, all_mine=True,
                      source="simulated")
    _, _, rows, asks, _ = R.run(str(tmp_path), str(tmp_path / "r.sqlite"), answer_for=answer_for, user_id="u1")
    assert [r.decision for r in rows] == ["ASK", "ASK", "ASK", "INFORM", "INFORM"] and asked == ["r1", "r8", "r15"]
    assert [r.rule for r in rows][3:] == ["learned_solo_context"] * 2
    assert "SIMULATED answer: all mine" in asks[0] and "answer:" not in asks[3]
    assert len(store.load_answers(store.connect(str(tmp_path / "r.sqlite")), "u1")) == 3

def test_simulated_answers_only_from_stated_facts(tmp_path):
    p = tmp_path / "f.json"
    p.write_text(json.dumps({"user_id": "u1", "rules": [{"days": ["Thu"], "start": "11:00", "end": "13:00", "all_mine": True,
                             "stores": [{"chain": "x", "store": "Test  St"}]}], "receipts": {"r22": False}}))
    f = load_facts(str(p))
    a = simulated_answer(at(MIXED, thu(1)), f)
    assert a.all_mine and a.source == "simulated" and a.user_id == "u1"
    assert simulated_answer(at(MIXED, thu(22), mid="r22"), f).all_mine is False             # a per-receipt fact wins
    assert simulated_answer(at(MIXED, thu(1, 19, 0)), f) is None                             # no stated fact -> no answer
    assert simulated_answer(at(MIXED, thu(1), store="Other Rd"), f) is None
    assert load_facts(str(tmp_path / "none.json")) is None
    for bad in ["{x", json.dumps({"rules": []}), json.dumps({"user_id": "u", "rules": [{"days": ["Funday"], "start": "11:00",
                "end": "12:00", "all_mine": True, "stores": []}]}), json.dumps({"user_id": "u", "receipts": {"m": "yes"}})]:
        p.write_text(bad)
        with pytest.raises(BadFactsFile):
            load_facts(str(p))

def test_example_facts_file_is_valid_and_made_up():
    from conftest import ROOT
    f = load_facts(os.path.join(ROOT, "docs", "simulated_answers.example.json"))
    assert f["user_id"] == "example-user" and all("EXAMPLE" in s["store"] for r in f["rules"] for s in r["stores"])
