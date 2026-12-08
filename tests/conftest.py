import os, sys
import pytest
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, ROOT)
DATA = os.path.join(ROOT, "data")
LOCAL = os.path.join(ROOT, "local")          # private, git-ignored: allowed_host.txt, private_cases.json
DUMMY_HOST = "ns.example.test"               # tests only ever talk about this made-up site, never the user's real one

def pytest_configure(config):
    """cairn/boundary.py reads local/allowed_host.txt once at import and refuses to load without it. Stage 0 product code
    never imports boundary.py (no Nightscout, the user 2026-10-28), but the boundary tests here still need the file.
    In a fresh clone, create it first (any valid name works for tests): echo ns.example.test > local/allowed_host.txt"""
    if not os.path.exists(os.path.join(LOCAL, "allowed_host.txt")):
        pytest.exit("local/allowed_host.txt is missing; create it (e.g. 'ns.example.test') before running tests", 2)

@pytest.fixture(autouse=True)
def dummy_host(monkeypatch):
    """Every test sees ALLOWED_HOSTS = (DUMMY_HOST,), whatever the private file says."""
    import cairn.boundary as b
    monkeypatch.setattr(b, "ALLOWED_HOSTS", (DUMMY_HOST,))
    return DUMMY_HOST

def private_cases():
    """Real-receipt ids and expected values live in git-ignored local/private_cases.json; skip if absent."""
    import json
    p = os.path.join(LOCAL, "private_cases.json")
    if not os.path.exists(p): pytest.skip("private test cases not present")
    return json.load(open(p, encoding="utf-8"))
