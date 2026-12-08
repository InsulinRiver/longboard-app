# The ONLY file in Cairn allowed to touch the network or read a credential. It can only READ (HTTP GET).
# It needs two settings: NIGHTSCOUT_URL, and the token in NIGHTSCOUT_READ_TOKEN (or a private file; see TESTS.md).
# The one site it may talk to is read once, at start-up, from local/allowed_host.txt (private, never put in git).
# Promise: every failure, of any kind, comes out as NightscoutError, whose message never holds the address or the token.
import json  # json turns the text Nightscout sends back into Python lists/dicts
import os  # os lets us read environment variables (settings kept outside the code) and check the token file
import re  # re checks the exact shape of the site name and of Nightscout's access tokens
import ssl  # ssl holds the encryption rules for the connection
import threading  # threading lets a helper do the request while we hold a stopwatch over the WHOLE call
import time  # time gives us a stopwatch, so a slow server can't keep us waiting forever
import urllib.parse  # urllib.parse safely takes web addresses apart and builds them
import urllib.request  # urllib.request is Python's built-in tool for making web requests
HOST_FILE = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "local", "allowed_host.txt")  # private
#   (git-ignored) file holding the user's Nightscout site name, one line such as "ns.example.test": no https://, port or path
HOST_SHAPE = r"(?=.{4,253}\Z)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z](?:[a-z0-9-]{0,61}[a-z0-9])?"  # lower-case
#   name parts joined by dots; the last part starts with a letter, so an IP address like 127.0.0.1 never fits
ALLOWED_PATHS = ("/api/v1/treatments.json", "/api/v1/entries.json")  # the only two Nightscout pages we may read
WRITE_CHECK = "/api/v2/authorization/debug/check/api:treatments:create"  # asks "may this token write?"; writes nothing
TOKEN_SHAPE = r"[a-z0-9_]{1,10}-[0-9a-f]{16}"  # Nightscout access token: short name, "-", 16 hex (an API secret is not)
AUTH = "header"  # token goes in: "header" = api-secret header (Nightscout 13.0.0+) or "query" = ?token= (in logs)
MAX_BYTES, DEADLINE_S, WAIT_S = 2_000_000, 30, 10  # biggest reply (2 MB), limit for the WHOLE call, longest single wait
CA_FILE = "/etc/ssl/certs/ca-certificates.crt"  # the system's list of trusted certificate authorities, named on purpose
from cairn.errors import NightscoutError  # our own error type (cairn/errors.py); its message never holds address or token
def _load_host(path):  # read the one allowed site name from the private file; any problem stops Cairn from starting
    try:  # catch reading problems ourselves, so the message stays short and safe
        with open(path, encoding="ascii", newline="") as f:  # ascii: look-alike letters fail; newline="": keep \r as-is
            text = f.read(300)  # a real site name is far shorter than this, so never read more
    except (OSError, ValueError):  # the file is missing or unreadable (OSError), or not plain ascii (ValueError)
        raise NightscoutError("local/allowed_host.txt is missing or unreadable; Cairn will not run") from None  # stop
    host = text[:-1] if text.endswith("\n") else text  # one trailing newline is fine; any other extra character is not
    if not re.fullmatch(HOST_SHAPE, host):  # the whole text must be exactly one site name, nothing before or after
        raise NightscoutError("local/allowed_host.txt must hold one site name only; Cairn will not run")  # never echo it
    return host  # the checked site name
ALLOWED_HOSTS = (_load_host(HOST_FILE),)  # read ONCE, now; the only site we may talk to; any other site is refused
class _GetOnly(urllib.request.HTTPRedirectHandler):  # two rules our request-sender checks on EVERY request it handles
    def redirect_request(self, req, fp, code, msg, headers, newurl):  # Python asks this before following ANY redirect
        raise NightscoutError("refused a redirect (HTTP %d); nothing was sent onward" % code)  # never follow (could leak the token)
    def https_request(self, req):  # Python calls this just before sending, even for a request some other code built
        if req.get_method() != "GET" or req.data is not None:  # anything but a plain read with no body ...
            raise NightscoutError("refused a request that was not a plain GET")  # ... is stopped, so this sender can't write
        return req  # a plain GET goes ahead unchanged
def _strict_tls():  # the encryption rules; they ignore SSL_CERT_FILE / SSL_CERT_DIR and similar outside settings
    ctx = ssl.create_default_context(cafile=CA_FILE)  # trust only CA_FILE, check the certificate and the site's name
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2  # refuse old, weak versions of the encryption protocol
    if ctx.verify_mode != ssl.CERT_REQUIRED or not ctx.check_hostname:  # if checking were ever switched off ...
        raise NightscoutError("TLS checking is off; refusing to start")  # ... stop rather than connect unchecked
    return ctx  # hand back the finished rules
_OPENER = urllib.request.OpenerDirector()  # an EMPTY, private request-sender: no FTP, files, proxies or plain http
for _h in (urllib.request.HTTPSHandler(context=_strict_tls(), debuglevel=0),  # https with our rules; debug printing
           _GetOnly(), urllib.request.HTTPDefaultErrorHandler(), urllib.request.HTTPErrorProcessor()):  # pinned OFF
    _OPENER.add_handler(_h)  # plug each piece in; nothing else is added, so HTTPS_PROXY settings are ignored too
def nightscout_get(path, params):  # fetch one read-only Nightscout page and return its list of records
    if path not in ALLOWED_PATHS:  # refuse anything that is not on the short allow-list above
        raise ValueError("path not allowed: " + path)  # stop with a clear message instead of guessing
    rows, problem = _get(path, params)  # all the risky work happens in a helper that never lets an error escape
    if problem:  # raise HERE, in a function that never held the token, so no traceback or crash report can show it
        raise NightscoutError(problem) from None  # short reason only; "from None" attaches no original error
    return rows  # the list of records
def first_run_role_check():  # run once before the backtest: the token must read, and must NOT be allowed to write
    if AUTH != "header":  # Nightscout only answers this check correctly for a token sent in the header
        raise NightscoutError("the role check needs AUTH = header")  # so refuse rather than report a false pass
    nightscout_get("/api/v1/entries.json", {"count": 1})  # 1) one tiny read must work (raises if it doesn't)
    rows, problem = _get(WRITE_CHECK, {})  # 2) ask Nightscout if this token may create treatments (a GET; no write)
    if problem != "Nightscout answered HTTP 401":  # "401 Unauthorized" is the only good answer: it can't write
        raise NightscoutError("role check failed: the token may be able to write (%s); use a readable-only token"  # the reason, and ...
                              % (problem or "Nightscout said yes"))  # stop the run; never say what the token was
def _get(path, params):  # runs the request in a helper thread and waits at most DEADLINE_S for ALL of it
    done = []  # the helper puts its (rows, problem) answer here
    worker = threading.Thread(target=lambda: done.append(_fetch(path, params)), daemon=True)  # daemon: dies with Cairn
    worker.start()  # connect, encryption handshake, headers and body all happen in the helper ...
    worker.join(DEADLINE_S)  # ... and we wait for it at most DEADLINE_S seconds in total, however slowly it drips
    if done:  # the helper finished in time (with records or with a safe reason)
        return done[0]  # pass its answer on
    return None, "Nightscout was too slow (no full answer within %g s); gave up" % DEADLINE_S  # nothing is used
def _fetch(path, params):  # does the work; returns (rows, None) or (None, short reason) and never raises
    try:  # from here on, catch EVERY failure ourselves, so no message can carry the address or token
        host, token, stop = _host(), _token(), time.monotonic() + DEADLINE_S  # check settings; stopwatch on
        if not re.fullmatch(TOKEN_SHAPE, token) or AUTH not in ("header", "query"):  # wrong shape, or odd setting
            return None, ("NIGHTSCOUT_READ_TOKEN is missing or is not a Nightscout access token (name-16hex); "  # explain the rule ...
                          "an API secret or its hash is refused, or AUTH is not header/query")  # never say what it was
        query = urllib.parse.urlencode(dict(params, token=token) if AUTH == "query" else params)  # token in URL only if "query"
        url = urllib.parse.urlunsplit(("https", host, path, query, ""))  # build the address from checked parts only
        headers = {"Accept": "application/json", **({"api-secret": token} if AUTH == "header" else {})}  # token in a header
        request = urllib.request.Request(url, headers=headers, method="GET")  # GET = read only (address is never printed)
        with _OPENER.open(request, timeout=WAIT_S) as reply:  # connect; any single wait gives up after WAIT_S seconds
            return _read_rows(reply, stop), None  # read and check the reply (below)
    except NightscoutError as err:  # one of our own refusals: its message is already safe
        return None, str(err)  # pass the safe message on
    except urllib.request.HTTPError as err:  # the server answered with an error code (this includes any other 3xx)
        return None, "Nightscout answered HTTP %d" % err.code  # the number only
    except OSError as err:  # could not connect (bad name, timeout, refused, bad certificate): all are OSError underneath
        return None, "could not reach Nightscout (%s)" % type(err).__name__  # the error type only, no address
    except Exception as err:  # anything else at all (odd URL, broken or truncated reply, too-deep JSON ...)
        return None, "unexpected failure (%s)" % type(err).__name__  # the error type only; the original is dropped
def _token():  # read the token just before use: from a private file if one is named, else from the environment
    path = os.environ.get("NIGHTSCOUT_READ_TOKEN_FILE")  # preferred: a file only the user can read (chmod 600)
    if not path:  # no file named, so use the Stage 0 box secret ...
        return os.environ.get("NIGHTSCOUT_READ_TOKEN", "")  # ... (a process setting; see the known limits)
    info = os.stat(path)  # who owns the file, and who else may read it
    if info.st_uid != os.getuid() or info.st_mode & 0o077:  # someone else's file, or readable by others ...
        raise NightscoutError("the token file must be yours and chmod 600")  # ... is refused, without its contents
    with open(path, encoding="ascii") as f:  # open it only now, right before the request
        return f.read().strip()  # the token, without the trailing newline
def _host():  # check NIGHTSCOUT_URL strictly and return just the site name (raises NightscoutError otherwise)
    raw = os.environ.get("NIGHTSCOUT_URL", "").rstrip("/")  # e.g. https://ns.example.test (a trailing "/" is fine)
    parts = urllib.parse.urlsplit(raw)  # split into scheme, site name, port, path, ?query and #fragment
    host = parts.hostname or ""  # the site name on its own, in lower case
    if (not raw.isascii() or not raw.isprintable() or " " in raw or "?" in raw or "#" in raw  # spaces, \r, \n, odd letters
            or parts.scheme != "https" or host not in ALLOWED_HOSTS  # encrypted, and only the allowed site
            or parts.netloc.lower() not in (host, host + ":443") or parts.path):  # no user@, no other port, no extra path
        raise NightscoutError("NIGHTSCOUT_URL must be exactly https://<allowed site>")  # never echo the value
    return host  # safe to use
def _read_rows(reply, stop):  # read at most MAX_BYTES before the stopwatch runs out, then parse strictly
    if reply.status != 200 or "application/json" not in reply.headers.get("Content-Type", ""):  # must be a normal JSON reply
        raise NightscoutError("Nightscout sent HTTP %d without JSON" % reply.status)  # status number only
    if int(reply.headers.get("Content-Length") or 0) > MAX_BYTES:  # the server says up front it is too big
        raise NightscoutError("reply too large")  # refuse before reading any of it
    body = b""  # the reply so far
    while chunk := reply.read1(65536):  # read whatever has arrived (up to 64 KB) until the server is done
        body += chunk  # add it on
        if len(body) > MAX_BYTES or time.monotonic() > stop:  # too big, or taking too long (the helper stops too)
            raise NightscoutError("reply too large or too slow")  # stop reading
    rows = json.loads(body.decode("utf-8"), parse_constant=_no_nan)  # text to Python data, refusing NaN and Infinity
    if not isinstance(rows, list):  # Nightscout always answers these pages with a list
        raise NightscoutError("reply was not a list of records")  # anything else is refused
    return rows  # the records, still untrusted: cairn/nightscout.py checks each one
def _no_nan(word):  # json calls this for the non-numbers NaN, Infinity and -Infinity
    raise NightscoutError("reply contained %s" % word)  # they are never valid data, so refuse the whole reply
