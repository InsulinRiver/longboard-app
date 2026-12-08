# Tests

Python tests:

```
python3.13 -m venv .venv && .venv/bin/pip install --require-hashes -r requirements.lock
mkdir -p local && echo ns.example.test > local/allowed_host.txt
.venv/bin/python -m pytest -q
```

Tests that need private receipts or nutrition snapshots under `data/` or `local/` skip when those folders are absent.

`cairn/boundary.py` is the only Python module that opens a network connection, and it only does read-only GETs. The tests load it with the made-up host `ns.example.test`.

Android unit tests are the Gradle `testDebugUnitTest` tasks for `:app`, `:wear`, and `:watch-core`. Run them with `TZ=America/Denver` and again with `TZ=UTC`. Release signing is optional; see the README.

Do not put real health data, receipts, addresses, or tokens in fixtures.
