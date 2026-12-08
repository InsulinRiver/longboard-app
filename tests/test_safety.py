"""Safety tests. Words that the tests forbid are assembled from pieces so this file doesn't trip its own checks."""
import glob, hashlib, json, os, re
import pytest
from conftest import DATA, ROOT

def code_files():
    out = []
    for pat in ("**/*.py", "**/*.sh", "**/*.md", "**/*.csv", "**/*.toml", "**/*.cfg", "**/*.txt"):
        out += glob.glob(os.path.join(ROOT, pat), recursive=True)
    skip = (os.sep + ".venv" + os.sep, os.sep + "data" + os.sep, os.sep + ".pytest_cache" + os.sep, os.sep + "local" + os.sep)
    return sorted(f for f in set(out) if not any(s in f for s in skip))

def rel(f): return os.path.relpath(f, ROOT)

NET_MODULES = ["requ" + "ests", "htt" + "px", "url" + "lib", "soc" + "ket", "http" + ".client", "aio" + "http", "subpro" + "cess"]

# Offline catalog refresh. urllib here fetches public pages when regenerating the catalog; the app never imports this file.
CATALOG_BUILDER = os.path.join("scripts", "catalog", "generate_catalog.py")
# Design measurement scripts. importlib loads a sibling art module; not app code.
ART_MEASURE_URGENT = os.path.join("design", "watchface", "art", "states", "urgent-v2", "measure_urgent.py")
ART_MEASURE_V2B = os.path.join("design", "watchface", "art", "states", "urgent-v2", "measure_v2b.py")

def test_only_boundary_touches_network():
    bad = []
    for f in code_files():
        if rel(f) in (os.path.join("cairn", "boundary.py"), CATALOG_BUILDER) or not f.endswith(".py"):
            continue
        src = open(f, encoding="utf-8").read()
        for m in NET_MODULES:
            if re.search(rf"^\s*(import|from)\s+{re.escape(m)}\b", src, re.M):
                if m == "subpro" + "cess":
                    continue    # checked strictly by AST in test_subprocess_used_only_by_make_tls_pair (2026-10-31)
                bad.append(f"{rel(f)} imports {m}")
    assert not bad, bad

def test_tripwire_dynamic_imports_and_shell_escapes():
    """Tripwire (not proof): ways to reach the network or a shell without a plain import line."""
    pats = ["__imp" + "ort__", "import" + "lib", "subpro" + "cess", r"os\.sys" + "tem", r"os\.pop" + "en", "exe" + "c("]
    bad = []
    for f in code_files():
        if not f.endswith(".py") or rel(f) in (
            os.path.join("cairn", "boundary.py"),
            os.path.join("tests", "test_safety.py"),
            ART_MEASURE_URGENT,
            ART_MEASURE_V2B,
        ):
            continue
        src = open(f, encoding="utf-8").read()
        bad += [f"{rel(f)}: {p}" for p in pats if re.search(p.replace("(", r"\("), src)]
    assert not bad, bad

# ---- 2026-10-31: the ONLY subprocess use outside cairn/boundary.py is _make_tls_pair (checked by AST) ----
SP = "subpro" + "cess"
ALLOWED_SP = (os.path.join("tests", "test_safety.py"), "_make_tls_pair")
SHELL_MODULES = {SP, "pty", "pexpect", "commands", "popen2", "sh", "plumbum"}
OS_SHELL_FUNCS = {"sys" + "tem", "pop" + "en", "fork", "forkpty", "posix_spawn", "posix_spawnp", "startfile",
                  "spawnl", "spawnle", "spawnlp", "spawnlpe", "spawnv", "spawnve", "spawnvp", "spawnvpe",
                  "execl", "execle", "execlp", "execlpe", "execv", "execve", "execvp", "execvpe"}
ASYNC_SHELL_FUNCS = {"create_" + SP + "_exec", "create_" + SP + "_shell"}

def _subprocess_findings(sources):
    """sources: {relative path: python source}. Returns (allowed, bad): allowed lists the permitted openssl calls
    (path, function, line); bad lists every other way to start a process or shell. Only sound for plain code; the
    regex tripwire above covers dynamic tricks in the other files."""
    import ast
    allowed, bad = [], []
    for path, src in sources.items():
        tree = ast.parse(src)
        parent = {}
        for node in ast.walk(tree):
            for child in ast.iter_child_nodes(node):
                parent[child] = node
        def func_of(node):
            while node in parent:
                node = parent[node]
                if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)):
                    return node.name
            return None
        def where(node): return f"{path}:{getattr(node, 'lineno', '?')}"
        in_allowed = lambda node: (path, func_of(node)) == ALLOWED_SP
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                for a in node.names:
                    top = a.name.split(".")[0]
                    if top == SP and a.asname is None and in_allowed(node):
                        continue                                   # the one plain "import <it>" inside _make_tls_pair
                    if top in SHELL_MODULES:
                        bad.append(f"{where(node)}: import {a.name}")
            elif isinstance(node, ast.ImportFrom):
                mod = (node.module or "").split(".")[0]
                names = {a.name for a in node.names}
                if mod in SHELL_MODULES:
                    bad.append(f"{where(node)}: from {node.module} import ...")
                if mod == "os" and (names & OS_SHELL_FUNCS or "*" in names):
                    bad.append(f"{where(node)}: from os import {sorted(names)}")
                if mod == "asyncio" and (names & ASYNC_SHELL_FUNCS or "*" in names):
                    bad.append(f"{where(node)}: from asyncio import {sorted(names)}")
            elif isinstance(node, ast.Attribute):
                v = node.value
                if isinstance(v, ast.Name) and v.id == "os" and node.attr in OS_SHELL_FUNCS:
                    bad.append(f"{where(node)}: os.{node.attr}")
                if node.attr in ASYNC_SHELL_FUNCS:
                    bad.append(f"{where(node)}: {node.attr}")
                if isinstance(v, ast.Name) and v.id == SP and not isinstance(parent.get(node), ast.Call):
                    bad.append(f"{where(node)}: {SP}.{node.attr} used without calling it")
            elif isinstance(node, ast.Name) and node.id == SP:
                p = parent.get(node)
                if not (isinstance(p, ast.Attribute) and p.value is node):
                    bad.append(f"{where(node)}: bare name {SP}")
            elif isinstance(node, ast.Call):
                fn = node.func
                if isinstance(fn, ast.Name) and fn.id == "__imp" + "ort__" or (isinstance(fn, ast.Attribute) and fn.attr == "import_module"):
                    if any(isinstance(a, ast.Constant) and isinstance(a.value, str) and a.value.split(".")[0] in SHELL_MODULES | {"os"}
                           for a in node.args):
                        bad.append(f"{where(node)}: dynamic import of a shell module")
                if isinstance(fn, ast.Attribute) and isinstance(fn.value, ast.Name) and fn.value.id == SP:
                    shell = [k for k in node.keywords if k.arg == "shell"]
                    shell_ok = not shell or (isinstance(shell[0].value, ast.Constant) and shell[0].value.value is False)
                    argv = node.args[0] if node.args else None
                    argv_ok = (isinstance(argv, ast.List) and argv.elts and isinstance(argv.elts[0], ast.Constant)
                               and argv.elts[0].value == "openssl" and not any(isinstance(e, ast.Starred) for e in argv.elts))
                    no_kw_argv = not any(k.arg in ("args", None) for k in node.keywords)
                    if in_allowed(node) and fn.attr == "run" and shell_ok and argv_ok and no_kw_argv:
                        allowed.append((path, func_of(node), node.lineno))
                    else:
                        bad.append(f"{where(node)}: {SP}.{fn.attr} (shell_ok={shell_ok}, literal openssl argv={argv_ok}, "
                                   f"in {func_of(node)})")
    if len(allowed) > 1:                                           # exactly one call, not one shape
        bad += [f"{p}:{n}: extra {SP} call (only one is allowed)" for p, _, n in allowed]
    return allowed, bad

def _repo_py_sources():
    return {rel(f): open(f, encoding="utf-8").read() for f in code_files()
            if f.endswith(".py") and rel(f) != os.path.join("cairn", "boundary.py")}

def test_subprocess_used_only_by_make_tls_pair():
    """Exactly one process call in the whole repo outside cairn/boundary.py: subprocess.run inside _make_tls_pair,
    with a literal list argv starting with "openssl" and shell absent or False. Anything else fails."""
    allowed, bad = _subprocess_findings(_repo_py_sources())
    assert not bad, bad
    assert [(p, fn) for p, fn, _ in allowed] == [ALLOWED_SP], allowed

_T = os.path.join("tests", "test_safety.py")
_OK = "def _make_tls_pair(d):\n    import " + SP + "\n    " + SP + ".run(['openssl', 'version'], shell=False)\n"
@pytest.mark.parametrize("label,src", [
    ("top-level import", "import " + SP + "\n"),
    ("from-import", "from " + SP + " import run\n"),
    ("aliased import in the allowed function", "def _make_tls_pair(d):\n    import " + SP + " as s\n    s.run(['openssl'])\n"),
    ("shell=True", _OK.replace("shell=False", "shell=True")),
    ("shell from a variable", _OK.replace("shell=False", "shell=x")),
    ("argv not a literal list", "def _make_tls_pair(d):\n    import " + SP + "\n    " + SP + ".run(cmd)\n"),
    ("argv not openssl", _OK.replace("'openssl'", "'bash'")),
    ("Popen instead of run", _OK.replace(".run(", ".Popen(")),
    ("second call", _OK + "    " + SP + ".run(['openssl', 'x'])\n"),
    ("call in another function", _OK + "def other():\n    import " + SP + "\n    " + SP + ".run(['openssl'])\n"),
    ("os.system", "import os\nos." + "sys" + "tem('ls')\n"),
    ("os.popen", "import os\nos." + "pop" + "en('ls')\n"),
    ("os.execvp", "import os\nos.execvp('ls', ['ls'])\n"),
    ("os.posix_spawn", "import os\nos.posix_spawn('/bin/ls', ['ls'], {})\n"),
    ("from os import system", "from os import " + "sys" + "tem\n"),
    ("pty", "import pty\npty.spawn('sh')\n"),
    ("asyncio process", "import asyncio\nasyncio.create_" + SP + "_shell('ls')\n"),
    ("dynamic import", "m = __imp" + "ort__('" + SP + "')\n"),
    ("module passed around", "def _make_tls_pair(d):\n    import " + SP + "\n    f(" + SP + ")\n"),
])
def test_subprocess_checker_catches(label, src):
    """Red team for the checker: each of these must be refused (placed in the allowed file, the hardest case)."""
    allowed, bad = _subprocess_findings({_T: src})
    assert bad, label

def test_subprocess_checker_accepts_only_the_exact_allowed_shape():
    allowed, bad = _subprocess_findings({_T: _OK})
    assert not bad and len(allowed) == 1
    allowed, bad = _subprocess_findings({os.path.join("tests", "test_other.py"): _OK})   # same code, wrong file
    assert bad and not allowed

def test_no_shell_network_tools_in_codebase():
    words = ["cu" + "rl", "wg" + "et", "google-" + "chrome", "chrom" + "ium"]
    skip = {os.path.join("tests", "test_safety.py")}
    bad = [rel(f) for f in code_files() if f.endswith((".py", ".sh"))
           and rel(f) not in skip
           and any(re.search(rf"\b{w}\b", open(f, encoding="utf-8").read()) for w in words)]
    assert not bad, bad

def test_no_write_http_methods_anywhere():
    verbs = ["PO" + "ST", "P" + "UT", "DEL" + "ETE", "PAT" + "CH"]
    bad = []
    for f in code_files():
        if rel(f) == os.path.join("tests", "test_safety.py"):
            continue
        for v in verbs:
            if re.search(rf"\b{v}\b", open(f, encoding="utf-8").read()):
                bad.append(f"{rel(f)}: {v}")
    assert not bad, bad

def test_boundary_is_get_only_small_and_commented():
    lines = open(os.path.join(ROOT, "cairn", "boundary.py"), encoding="utf-8").read().splitlines()
    assert 20 <= len(lines) <= 130   # 29 -> 85 (review) -> 114 (re-review) -> 129 (site name from local/allowed_host.txt)
    code = [l for l in lines if l.strip()]
    assert all("#" in l for l in code), "every non-blank line in boundary.py must carry a plain-English comment"
    assert 'method="GET"' in "\n".join(lines)
    assert "NIGHTSCOUT_URL" in "\n".join(lines) and "NIGHTSCOUT_READ_TOKEN" in "\n".join(lines)

def test_boundary_refuses_other_paths():
    from cairn.boundary import nightscout_get
    with pytest.raises(ValueError):
        nightscout_get("/api/v1/devicestatus.json", {})

# ---- Review (2026-10-28): structure, not grep [M6] and real TLS [L1] ----
import ast

def _boundary():
    import cairn.boundary as b
    return b

def test_nothing_outside_boundary_reaches_its_internals():
    """[M6] Only nightscout_get / NightscoutError may be used from boundary; its opener, urllib and ssl stay private."""
    private = {"_OPENER", "OPENER", "_GetOnly", "_get", "_fetch", "_token", "_host", "_read_rows", "_strict_tls", "urllib", "ssl"}
    bad = []
    for f in code_files():
        r = rel(f)
        if not f.endswith(".py") or r == os.path.join("cairn", "boundary.py"):
            continue
        in_tests = r.startswith("tests" + os.sep)
        for node in ast.walk(ast.parse(open(f, encoding="utf-8").read())):
            if isinstance(node, ast.ImportFrom) and (node.module or "").endswith("boundary"):
                bad += [f"{r}: imports {a.name}" for a in node.names if a.name not in ("nightscout_get", "NightscoutError", "first_run_role_check")]
            if isinstance(node, ast.Attribute) and node.attr in ("urllib", "ssl"):
                bad.append(f"{r}:{node.lineno}: .{node.attr}")           # e.g. b.urllib, banned everywhere
            # The catalog builder's own urllib import is not boundary.urllib.
            if not in_tests and r != CATALOG_BUILDER and isinstance(node, (ast.Name, ast.Attribute)) and \
                    (getattr(node, "id", None) or getattr(node, "attr", None)) in private:
                bad.append(f"{r}:{node.lineno}: uses a boundary internal")   # tests may patch _OPENER; product code may not
    assert not bad, bad

def test_opener_has_only_the_four_pieces_and_no_proxy():
    """[M6, L2] hand-built opener: no FTP/File/Data/plain-http handlers, no ProxyHandler (so HTTPS_PROXY is ignored)."""
    b = _boundary()
    assert sorted(type(h).__name__ for h in b._OPENER.handlers) == \
        ["HTTPDefaultErrorHandler", "HTTPErrorProcessor", "HTTPSHandler", "_GetOnly"]
    assert any(type(h).__name__ == "_GetOnly" for h in b._OPENER.process_request["https"])
    assert not hasattr(b, "OPENER")

def test_opener_can_only_open_https():
    """No handler for http, ftp, file or data: the opener has exactly one way to open anything, and it is https."""
    b = _boundary()
    assert set(b._OPENER.handle_open) == {"https"}
    assert b._OPENER.open("file:///etc/passwd", timeout=1) is None and b._OPENER.open("data:,hi", timeout=1) is None

def test_opener_refuses_a_request_with_a_body_before_connecting():
    """[M6] open(..., data=...) would have sent a write. It is stopped before any socket."""
    b = _boundary()
    with pytest.raises(b.NightscoutError, match="not a plain GET"):
        b._OPENER.open("https://localhost:1/api/v1/treatments.json", data=b"{}", timeout=1)

class _FakeReq:
    def __init__(self, method, data): self.method, self.data = method, data
    def get_method(self): return self.method

@pytest.mark.parametrize("method,data", [("PO" + "ST", b"{}"), ("P" + "UT", b"{}"), ("DEL" + "ETE", None),
                                         ("PAT" + "CH", b"{}"), ("GET", b"x"), ("HEAD", None)])
def test_get_only_rule_refuses_everything_but_plain_get(method, data):
    b = _boundary()
    with pytest.raises(b.NightscoutError):
        b._GetOnly().https_request(_FakeReq(method, data))
    assert b._GetOnly().https_request(_FakeReq("GET", None)).method == "GET"

def _make_tls_pair(d):
    """The ONLY process start in the repo outside cairn/boundary.py (2026-10-31; enforced by
    test_subprocess_used_only_by_make_tls_pair). Runs the system openssl with a fixed argument list, no shell, and
    writes only inside the temp dir d: a throwaway 2048-bit RSA key and 1-day self-signed certificate for localhost."""
    import subprocess
    cert, key = os.path.join(d, "selfsigned-localhost.crt"), os.path.join(d, "selfsigned-localhost.key")
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-sha256", "-nodes", "-days", "1",
                    "-keyout", key, "-out", cert, "-subj", "/CN=localhost/O=Longboard test-only self-signed",
                    "-addext", "subjectAltName=DNS:localhost,IP:127.0.0.1",
                    "-addext", "basicConstraints=critical,CA:TRUE"],
                   shell=False, cwd=d, check=True, capture_output=True, timeout=60)
    assert sorted(os.listdir(d)) == ["selfsigned-localhost.crt", "selfsigned-localhost.key"]
    return cert, key

@pytest.fixture(scope="session")
def tls_pair():
    """2026-10-31: no private key is ever committed. A fresh temp dir per test session, deleted afterwards."""
    import shutil, tempfile
    d = tempfile.mkdtemp(prefix="cairn-tls-")
    try:
        yield _make_tls_pair(d)
    finally:
        shutil.rmtree(d, ignore_errors=True)

def test_tls_context_is_strict():
    """[L1] explicit CA file, certificate + hostname checks on, TLS 1.2 minimum."""
    import ssl
    b = _boundary()
    ctx = next(h for h in b._OPENER.handlers if type(h).__name__ == "HTTPSHandler")._context
    assert ctx.verify_mode == ssl.CERT_REQUIRED and ctx.check_hostname
    assert ctx.minimum_version >= ssl.TLSVersion.TLSv1_2 and len(ctx.get_ca_certs()) > 50

def test_tls_ignores_ssl_cert_file_and_dir(tls_pair, monkeypatch):
    """[L1] SSL_CERT_FILE pointing at an attacker CA must not be trusted. With a named CA file it is ignored."""
    b = _boundary()
    monkeypatch.setenv("SSL_CERT_FILE", tls_pair[0])
    monkeypatch.setenv("SSL_CERT_DIR", os.path.dirname(tls_pair[0]))
    subjects = repr([c["subject"] for c in b._strict_tls().get_ca_certs()])
    assert "Longboard test-only" not in subjects

@pytest.fixture
def selfsigned_server(tls_pair):
    """A local https server on 127.0.0.1 with a self-signed cert. Only this test process talks to it."""
    import http.server, ssl, threading
    class H(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            self.send_response(200); self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", "2"); self.end_headers(); self.wfile.write(b"[]")
        def log_message(self, *a): pass
    srv = http.server.HTTPServer(("127.0.0.1", 0), H)
    sctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); sctx.load_cert_chain(*tls_pair)
    srv.socket = sctx.wrap_socket(srv.socket, server_side=True)
    t = threading.Thread(target=srv.serve_forever, daemon=True); t.start()
    yield "https://localhost:%d/api/v1/entries.json" % srv.server_address[1]
    srv.shutdown(); srv.server_close()

def _opener_with(b, ctx):
    """A copy of boundary's opener using another TLS context (built from boundary's own pieces; no new network import)."""
    o = type(b._OPENER)()
    for h in b._OPENER.handlers:
        o.add_handler(type(h)(context=ctx) if type(h).__name__ == "HTTPSHandler" else type(h)())
    return o

def test_tls_rejects_a_self_signed_server_even_with_ssl_cert_file_set(selfsigned_server, tls_pair, monkeypatch):
    """[L1] the real TLS code runs here (no fake transport): the self-signed server is refused."""
    b = _boundary()
    with pytest.raises(OSError, match="CERTIFICATE_VERIFY_FAILED"):
        b._OPENER.open(selfsigned_server, timeout=5)
    monkeypatch.setenv("SSL_CERT_FILE", tls_pair[0])           # attacker CA via SSL_CERT_FILE
    with pytest.raises(OSError, match="CERTIFICATE_VERIFY_FAILED"):
        _opener_with(b, b._strict_tls()).open(selfsigned_server, timeout=5)

def test_tls_positive_control_trusting_the_fixture_works(selfsigned_server, tls_pair, monkeypatch):
    """Control: if boundary's own CA_FILE were the fixture cert, the same server is accepted, so the refusal above is TLS."""
    b = _boundary()
    monkeypatch.setattr(b, "CA_FILE", tls_pair[0])
    with _opener_with(b, b._strict_tls()).open(selfsigned_server, timeout=5) as r:
        assert r.status == 200 and r.read() == b"[]"

# ---- Re-review (2026-10-28): whole-call deadline [M2], debug printing [N1], pinned versions [L5] ----
def _port(url):
    return int(url.split(":")[2].split("/")[0])

@pytest.fixture
def slow_servers(tls_pair):
    """Two local servers on 127.0.0.1 that never finish: one drips HTTP headers after a real TLS handshake, the other
    accepts the connection and never answers the TLS handshake at all. Only this test process talks to them."""
    import http.server, socketserver, ssl, threading, time
    stop = threading.Event()
    class Drip(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            self.wfile.write(b"HTTP/1.1 200 OK\r\n")
            while not stop.is_set():                       # one header line every 0.2 s, forever (until the test ends)
                self.wfile.write(b"X-Drip: 1\r\n"); time.sleep(0.2)
        def log_message(self, *a): pass
    class Stall(socketserver.BaseRequestHandler):
        def handle(self): stop.wait(20)                    # say nothing: the client's handshake just waits
    drip = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Drip)
    sctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); sctx.load_cert_chain(*tls_pair)
    drip.socket = sctx.wrap_socket(drip.socket, server_side=True)
    stall = socketserver.ThreadingTCPServer(("127.0.0.1", 0), Stall); stall.daemon_threads = True
    drip.daemon_threads = True
    for s in (drip, stall):
        threading.Thread(target=s.serve_forever, daemon=True).start()
    yield {"header drip": drip.server_address[1], "stalled handshake": stall.server_address[1]}
    stop.set()
    for s in (drip, stall):
        s.shutdown(); s.server_close()

def _point_at_localhost(b, monkeypatch, port, cert):
    """Real boundary code and real TLS, aimed at a local test server: trust the test certificate, use localhost:port."""
    monkeypatch.setattr(b, "CA_FILE", cert)
    handler = next(h for h in b._OPENER.handlers if type(h).__name__ == "HTTPSHandler")
    monkeypatch.setattr(handler, "_context", b._strict_tls())
    monkeypatch.setattr(b, "_host", lambda: "localhost:%d" % port)
    monkeypatch.setenv("NIGHTSCOUT_READ_TOKEN", "cairnfake-4242deadbeef0000")
    return handler

@pytest.mark.parametrize("which", ["header drip", "stalled handshake"])
def test_whole_call_deadline_covers_handshake_and_headers(slow_servers, tls_pair, monkeypatch, which):
    """[M2] A call held 350 s with a header drip. Now the WHOLE call (connect, handshake, headers, body) is
    bounded: with a 1 s limit and a 10 s single-wait limit, the call gives up after about 1 s."""
    import time
    b = _boundary()
    _point_at_localhost(b, monkeypatch, slow_servers[which], tls_pair[0])
    monkeypatch.setattr(b, "DEADLINE_S", 1)
    t0 = time.monotonic()
    with pytest.raises(b.NightscoutError, match="too slow") as e:
        b.nightscout_get("/api/v1/entries.json", {"count": 1})
    assert 0.9 <= time.monotonic() - t0 < 3 and "cairnfake" not in str(e.value)

def test_debug_printing_pinned_off_even_if_switched_on_globally(selfsigned_server, tls_pair, monkeypatch, capfd):
    """[N1] http.client debuglevel = 1 set BEFORE boundary loads printed 'Api-Secret: <token>'. We load a fresh
    copy of boundary.py after switching debug on everywhere, make a real request, and check nothing is printed."""
    import importlib.util, sys
    hc = sys.modules["http" + ".client"]
    monkeypatch.setattr(hc.HTTPConnection, "debuglevel", 1)          # switched on globally, before boundary loads
    spec = importlib.util.spec_from_file_location("boundary_fresh_copy", os.path.join(ROOT, "cairn", "boundary.py"))
    fresh = importlib.util.module_from_spec(spec); spec.loader.exec_module(fresh)
    handler = _point_at_localhost(fresh, monkeypatch, _port(selfsigned_server), tls_pair[0])
    assert handler._debuglevel == 0
    capfd.readouterr()
    assert fresh.nightscout_get("/api/v1/entries.json", {"count": 1}) == []
    out = capfd.readouterr(); printed = out.out + out.err
    assert "cairnfake" not in printed and "send:" not in printed and "Api-Secret" not in printed
    monkeypatch.setattr(handler, "_debuglevel", 1)                     # control: unpinned, the token WOULD be printed
    fresh.nightscout_get("/api/v1/entries.json", {"count": 1})
    assert "cairnfake-4242deadbeef0000" in capfd.readouterr().out

def test_python_version_and_dependencies_are_pinned():
    """[L5] stdlib URL/redirect behaviour differs between Python versions, so the minor version is pinned, and every
    dependency is locked to one version with hashes (pip install --require-hashes -r requirements.lock)."""
    import sys
    assert open(os.path.join(ROOT, ".python-version")).read().strip() == "3.13"
    assert sys.version_info[:2] == (3, 13), "run Longboard on the pinned Python 3.13"
    lock = open(os.path.join(ROOT, "requirements.lock"), encoding="utf-8").read()
    pins = re.findall(r"^([a-z0-9_.-]+)==(\S+) \\$", lock, re.M | re.I)
    blocks = re.split(r"^(?=[a-z0-9_.-]+==)", lock, flags=re.M | re.I)[1:]
    assert {p[0].lower() for p in pins} >= {"pydantic", "pydantic-core", "pytest"}
    assert len(blocks) == len(pins) and all("--hash=sha256:" in blk for blk in blocks)

# Exact paths only. A copy of one of these names anywhere else is still scanned.
DOSING_WORD_EXEMPT = {"README.md", "THIRD_PARTY.md", "LICENSE", "NOTICE", "SECURITY.md"}

def test_no_dosing_concept_anywhere():
    words = ["bo" + "lus", "insu" + "lin", "do" + "se", "do" + "sing", "units of"]
    bad = [f"{rel(f)}: {w}" for f in code_files() for w in words
           if rel(f) not in DOSING_WORD_EXEMPT and rel(f) != os.path.join("tests", "test_safety.py")
           and re.search(rf"\b{w}\b", open(f, encoding="utf-8").read(), re.I)]
    assert not bad, bad

def test_readme_keeps_the_research_software_line():
    """The public README is exempt from the dosing-word scan only because this sentence has to stay, word for word."""
    line = (
        "Longboard is not a medical device. It is experimental research software, not cleared or approved by the FDA "
        "or any regulator, and is not for diagnosing, treating, or making insulin or other dosing decisions. "
        "This public build is read-only: it contains no code that sends data to AndroidAPS or any insulin-dosing app, "
        "and it does not dose insulin. Nutrition values come from public restaurant data and may be wrong or out of date. "
        "Provided AS IS under the Apache 2.0 License, without warranties of any kind; use at your own risk. "
        "Not affiliated with or endorsed by any restaurant, Google, Meta, Tidepool, Nightscout, xDrip or AndroidAPS."
    )
    text = open(os.path.join(ROOT, "README.md"), encoding="utf-8").read()
    assert line in text

def _receipts():
    files = glob.glob(os.path.join(DATA, "receipts", "*.json"))
    if not files: pytest.skip("private receipts not present")
    return files

def test_no_card_digits_or_payment_lines_in_saved_receipts():
    pats = [r"\b\d{13,19}\b", r"\b\d{4}[ -]\d{4}[ -]\d{4}[ -]\d{1,7}\b", r"[*xX•]{2,}\s*\d{2,4}\b", r"ending (in )?\d{2,4}",
            r"(?i)\b(visa|mastercard|amex|american express|discover|debit|credit)\b[^\n]{0,20}\d", r"(?i)paid with", r"(?i)auth(orization)? code",
            r"(?i)card (number|type)", r"(?i)google_pay|apple_pay"]
    bad = []
    for f in _receipts():
        body = json.load(open(f, encoding="utf-8"))["body"]
        for p in pats:
            for m in re.finditer(p, body):
                if p == pats[0] and re.search(r"(Order|Receipt|#)\D{0,20}$", body[max(0, m.start() - 25):m.start()]):
                    continue   # long order numbers (e.g. a 13-digit Sonic order #) are not card numbers
                bad.append((os.path.basename(f), m.group(0)))
    assert not bad, bad

def test_payment_stripper_on_synthetic_text():
    from cairn.ingest import strip_payment
    s = strip_payment("Total $9.00\nVisa ending in 4242\nCard Number: 4111 1111 1111 1111\n$9.00 Paid with\nAPPLE_PAY\nThanks")
    assert not re.search(r"4242|4111|APPLE_PAY|Visa", s), s

def _manifest():
    p = os.path.join(DATA, "nutrition_sources", "manifest.json")
    if not os.path.exists(p): pytest.skip("private nutrition snapshots not present")
    return json.load(open(p))

OFFICIAL = ("www.mcdonalds.com", "www.chick-fil-a.com", "www.starbucks.com", "bk-use1-prod.sites.rbictg.com", "www.bk.com",
            "assets.ctfassets.net", "www.sonicdrivein.com", "www.wendys.com")
THIRD_PARTY = ("menu", "calorie", "fastfoodnutrition", "nutritionix", "myfooddiary", "nutritionvalue", "fatsecret")

def test_sources_are_official_and_hashes_match():
    for sid, m in _manifest().items():
        host = re.match(r"https://([^/]+)/", m["url"]).group(1)
        assert host in OFFICIAL, (sid, host)
        assert not any(t in host for t in THIRD_PARTY), (sid, host)
        for kind in ("raw", "text"):
            b = open(os.path.join(DATA, "nutrition_sources", m[kind + "_file"]), "rb").read()
            assert hashlib.sha256(b).hexdigest() == m["sha256_" + kind], (sid, kind)

def test_every_nutrition_number_is_verbatim_in_its_snapshot():
    man = _manifest()
    rows = json.load(open(os.path.join(DATA, "nutrition", "nutrition.json"), encoding="utf-8"))
    for r in rows:
        m = man[r["source_id"]]
        txt = open(os.path.join(DATA, "nutrition_sources", m["text_file"]), encoding="utf-8").read()
        raw = open(os.path.join(DATA, "nutrition_sources", m["raw_file"]), encoding="utf-8", errors="ignore").read()
        for field, ev in (("carbs_g", r["evidence_carbs"]), ("fiber_g", r["evidence_fiber"])):
            if r[field] is None: continue
            assert ev in txt or ev in raw, (r["key"], ev)
            assert re.search(rf"(?<![\d.]){re.escape(format(r[field], 'g'))}(?:\.0+)?(?![\d.])", ev), (r["key"], field, ev)
        if r["chain"] == "chick_fil_a":   # CFA evidence is a generic JSON label; prove it sits inside this item's object
            i = raw.find(json.dumps(r["source_item"])[:-1] + '"'); j = raw.find(r["evidence_carbs"], i)
            assert i >= 0 and 0 < j - i < 3000, r["key"]

def test_private_snapshots_do_not_use_order_hosts():
    """Order hosts are not an accepted nutrition source, including in private snapshots."""
    man = _manifest()
    for sid, entry in man.items():
        host = re.match(r"https://([^/]+)/", entry["url"]).group(1).lower()
        assert not host.startswith("order."), (sid, host)
        assert not host.endswith("wendys.digital"), (sid, host)

def test_every_mapping_row_needs_review():
    import csv
    for name in ("item_map.csv", "modifier_map.csv"):
        p = os.path.join(DATA, "mappings", name)
        if not os.path.exists(p): pytest.skip("mappings not present")
        rows = list(csv.DictReader(open(p, encoding="utf-8")))
        assert rows and all(r["status"] == "needs_review" for r in rows), name

# ---- The allowed site comes from git-ignored local/allowed_host.txt (2026-10-28, legal/CISO repo conditions) ----
def _fresh_boundary_in(tmp_path, host_text):
    """Copy boundary.py into tmp_path/cairn/ and (unless host_text is None) write tmp_path/local/allowed_host.txt,
    then load that copy, so the real private file is never read or changed."""
    import importlib.util, shutil
    (tmp_path / "cairn").mkdir()
    shutil.copy(os.path.join(ROOT, "cairn", "boundary.py"), tmp_path / "cairn" / "boundary.py")
    if host_text is not None:
        (tmp_path / "local").mkdir()
        (tmp_path / "local" / "allowed_host.txt").write_bytes(host_text.encode("utf-8"))
    spec = importlib.util.spec_from_file_location("boundary_host_copy", str(tmp_path / "cairn" / "boundary.py"))
    mod = importlib.util.module_from_spec(spec); spec.loader.exec_module(mod)
    return mod

@pytest.mark.parametrize("text", ["ns.example.test", "ns.example.test\n", "a-b.c-d.example", "x1.herokuapp.com\n"])
def test_allowed_host_file_with_one_site_name_loads_once_into_a_one_element_tuple(tmp_path, text):
    b = _fresh_boundary_in(tmp_path, text)
    assert b.ALLOWED_HOSTS == (text.strip(),) and isinstance(b.ALLOWED_HOSTS, tuple)

def test_missing_allowed_host_file_stops_cairn_at_import(tmp_path):
    with pytest.raises(Exception) as e:
        _fresh_boundary_in(tmp_path, None)
    assert type(e.value).__name__ == "NightscoutError" and "missing" in str(e.value)

@pytest.mark.parametrize("text", [
    "", "\n", "https://ns.example.test", "ns.example.test:443", "ns.example.test/", "ns.example.test/api",
    "ns.example.test\n\n", " ns.example.test", "ns.example.test ", "ns.example.test\r\n", "NS.example.test",
    "ns.example.test\nevil.example", "ns.example.test,evil.example", "u@ns.example.test", "localhost", "127.0.0.1",
    "[::1]", "ns..example.test", "-ns.example.test", "ns-.example.test", ".example.test", "ns.example.test.",
    "ns.exämple.test", "ns_x.example.test", "ns.example.test#x", "ns.example.test?x", "a" * 64 + ".example.test",
    ("a" * 60 + ".") * 5 + "test"])
def test_bad_allowed_host_file_stops_cairn_at_import_without_echoing_it(tmp_path, text):
    with pytest.raises(Exception) as e:
        _fresh_boundary_in(tmp_path, text)
    assert type(e.value).__name__ == "NightscoutError" and "will not run" in str(e.value)
    assert (text.strip() or "\n") not in str(e.value) and e.value.__cause__ is None

def test_boundary_has_no_site_name_written_in_it():
    """The pinned site is never a literal in the code: ALLOWED_HOSTS is built only from the private file."""
    src = open(os.path.join(ROOT, "cairn", "boundary.py"), encoding="utf-8").read()
    assert "ALLOWED_HOSTS = (_load_host(HOST_FILE),)" in src and src.count("ALLOWED_HOSTS =") == 1

def test_real_site_name_is_in_no_repo_file():
    """the user's real site name (from the private file) appears in no code, doc or test file outside local/."""
    from conftest import DUMMY_HOST
    real = open(os.path.join(ROOT, "local", "allowed_host.txt"), encoding="ascii").read().strip()
    if real == DUMMY_HOST: pytest.skip("local/allowed_host.txt holds the made-up test site, not a real one")
    others = glob.glob(os.path.join(ROOT, "**", "*"), recursive=True) + glob.glob(os.path.join(ROOT, ".*"))
    skip = (os.sep + ".venv" + os.sep, os.sep + "data" + os.sep, os.sep + "local" + os.sep, os.sep + ".git" + os.sep,
            os.sep + ".pytest_cache" + os.sep, os.sep + "__pycache__" + os.sep)
    hits = [rel(f) for f in others if os.path.isfile(f) and not any(s in f for s in skip)
            and real.encode() in open(f, "rb").read()]
    assert not hits, hits

def test_no_person_specific_rule_in_product_code():
    """the user, 2026-10-28: no rules crafted for one person. Product code holds no office or weekday rule (private store text is checked by the next test); it learns from answers."""
    bad = [rel(f) for f in glob.glob(os.path.join(ROOT, "cairn", "*.py"))
           if re.search(r"office|wednesday|work[- ]from[- ]home", open(f, encoding="utf-8").read(), re.I)]
    assert not bad, bad

def test_private_simulated_facts_are_in_no_repo_file():
    """Store text and receipt ids in the private simulated-answers file appear in no repo file outside local/."""
    p = os.path.join(ROOT, "local", "simulated_answers.json")
    if not os.path.exists(p): pytest.skip("no private simulated-answers file")
    f = json.load(open(p, encoding="utf-8"))
    secrets = [s["store"] for r in f.get("rules", []) for s in r["stores"]] + list(f.get("receipts", {}))
    files = glob.glob(os.path.join(ROOT, "**", "*"), recursive=True)
    skip = (os.sep + ".venv" + os.sep, os.sep + "data" + os.sep, os.sep + "local" + os.sep, os.sep + ".git" + os.sep,
            os.sep + ".pytest_cache" + os.sep, os.sep + "__pycache__" + os.sep)
    hits = [rel(x) for x in files if os.path.isfile(x) and not any(s in x for s in skip)
            for s in secrets if s.encode() in open(x, "rb").read()]
    assert not hits, hits
