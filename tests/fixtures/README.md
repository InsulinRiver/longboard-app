# Test fixtures

No private key or certificate is stored in this repository (2026-10-31).

The local TLS tests in `tests/test_safety.py` need a self-signed certificate for `localhost`. The session fixture
`tls_pair` makes a throwaway one at test time: its helper `_make_tls_pair` (the only process start in the repo
outside `cairn/boundary.py`, enforced by an AST test) runs the system `openssl` (fixed arguments, no shell) to write a
2048-bit RSA key and a 1-day certificate (`CN=localhost, O=Longboard test-only self-signed`, SAN `localhost`, `127.0.0.1`)
into a fresh temp directory, and deletes that directory when the test session ends. It protects nothing and is
trusted by nothing outside those tests. `openssl` must be on the PATH; no Python package is added.
