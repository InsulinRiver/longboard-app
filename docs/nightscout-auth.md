# How boundary.py sends the Nightscout token (finding H2), 2026-10-28

## Decision
`AUTH = "header"` in `cairn/boundary.py` (one setting). The read token goes in the `api-secret` request header,
not in the URL, so it stays out of the Nightscout host's access and router logs.

Fallback: `AUTH = "query"` puts it back in the URL as `?token=`. The Nightscout docs describe this method; it leaks into server
logs. the user accepted that for Stage 0 ("Read-only token, revoke after Stage 0").

Rejected: exchanging the token for a JWT at `/api/v2/authorization/request/<token>` and sending `Authorization: Bearer`.
That exchange puts the raw token in the URL *path*, which gets logged the same way as `?token=`, and it adds a second network call.

## What is documented vs. what is verified (no guessing)
- **Documented (official):** the API v1 swagger (`lib/server/swagger.yaml`, `securitySchemes`) lists `api_secret` (header
  `api-secret`, described as "The hash of the API_SECRET env var"), `token_in_url` (query `token`) and `jwtoken` (Bearer). The swagger does
  **not** say that an access token works in the `api-secret` header.
- **Verified in the source:** `lib/authorization/index.js`, `apiSecretFromRequest()` plus `doesAccessTokenExist()`. A value in the
  `api-secret` header that matches an access token is treated as that token. This was added in Nightscout commit `7b58a225`
  (PR #5214), first released in **13.0.0**.
- **Verified upstream:** `tests/api.security.test.js` in the Nightscout repo covers an access token in the `api-secret` header.
- **Verified locally:** I ran Nightscout 15.0.9 (git `c6a0d8ed`) with an in-memory MongoDB and `AUTH_DEFAULT_ROLES=denied`.
  I used a fake `readable` subject and made no calls to the user's site.
  Probe: a small mocha test I wrote that runs inside a local Nightscout checkout. It boots Nightscout's API in memory,
  creates a `readable` subject named `cairn`, and sends the requests in the table below. Because it uses Nightscout's
  own internal modules and follows the setup pattern of Nightscout's AGPL-licensed tests, it is **not** kept in this
  repo; a copy stays in the git-ignored `local/h2-auth-probe/`. Output (our run log): `docs/h2-auth-probe/result-2026-10-28.txt`.

  | Request | Result |
  |---|---|
  | no credential | 401 |
  | token in `api-secret` header (treatments, entries) | 200 |
  | wrong token in header | 401 |
  | `?token=` | 200 |
  | raw token as Bearer | 401 |
  | JWT as Bearer | 200 (8 h life) |
  | readable token trying to create a treatment | 401 |

## First run on the user's Nightscout (do once, by hand)
1. Check the version is **13.0.0 or newer**. It's in the site's About/menu, or under `version` in `/api/v1/status.json`.
2. Run Longboard once with `AUTH = "header"` and a one-row read (`entries.json?count=1`).
   - If it returns 200, keep header mode.
   - If it returns 401, first make sure the token is the `readable` one. If it still fails, or the version is under 13,
     set `AUTH = "query"` and note that in the run log.
3. If `AUTH_DEFAULT_ROLES` on the site is `readable`, a 200 proves nothing, because anonymous reads also work. Check that a
   deliberately wrong token gets a 401 before trusting the result.

4. **Role check (read-only, N2).** Call `cairn.boundary.first_run_role_check()` once, in header mode. It makes two
   GETs and writes nothing: a one-row `entries.json` read (must work), then
   `/api/v2/authorization/debug/check/api:treatments:create`, which asks Nightscout whether this token may create
   treatments. Only `401` passes. A `200` (admin, careportal or any write role) or any other answer stops the run.
   - Source for this (local 15.0.9 tree, `lib/authorization/endpoints.js` and `index.js`): the check endpoint runs
     `isPermitted()`, which reads the `api-secret` header, resolves a valid token without counting a failed login
     (so no fail delay or "failed authentication" notice), and answers 401 if the permission is missing.
     **Checked in the source only; not run against a live Nightscout.** Confirm on the user's site at first run.
   - Also confirm by eye in Nightscout Admin Tools that the `cairn` subject has only the `readable` role
     (for Stage 2: only the custom carbs-only role).
   - Don't use `/api/v1/status.json` for this: it reads the token only from `?token=` and sends back a JWT.
5. The token must have the shape Nightscout gives access tokens: up to 10 lower-case letters, digits or `_`, a `-`, then
   16 lower-case hex digits (`storage.js`). The API_SECRET, or its 40-hex SHA-1 hash (what AAPS and xDrip call the "API
   secret"), is refused before anything is sent, because in header mode Nightscout would treat it as **admin**.

## Known limits
- Nightscout can't scope a token to carbs only, or to particular pages. `readable` lets it read everything on the site.
- The site is pinned in `ALLOWED_HOSTS`, a one-element tuple read once at start-up from the git-ignored
  `local/allowed_host.txt` (one bare site name: no `https://`, port or path). A missing or malformed file stops Longboard
  from loading. the user should confirm the value before the first run. A wrong value fails closed (every request is refused).
- **Token storage (L4).** For Stage 0 the token may come from the `NIGHTSCOUT_READ_TOKEN` setting (the box secret). A
  process setting is inherited by child processes and readable in `/proc/<pid>/environ` by the same user. The safer
  option is `NIGHTSCOUT_READ_TOKEN_FILE`: a file owned by the user with mode 600, read just before each request (any
  other owner or mode is refused). On Android: the Keystore (EncryptedSharedPreferences), never an Intent or a log.
  Revoke the Stage 0 read token when Stage 0 ends.
- **Token in memory after a timeout or Ctrl-C.** The request runs in a helper thread so the whole call can be cut off at
  30 s. If the call times out, or Ctrl-C / exit arrives during the network wait, the main code never held the token, so
  its traceback is clean. But the abandoned helper thread still holds the token in its local variables until it ends:
  after its next 10 s single-wait timeout, when the body stopwatch runs out, or when the server stops. It is a
  background thread, its result is thrown away, and it ends with the Longboard process. A crash reporter that dumps every
  thread's variables could capture it in that window.
- **Anyone who can write to Nightscout can blank Longboard's results.** One row that fails the checks stops the whole read
  (fail closed, on purpose: Longboard never judges on data it doesn't trust). So the run never shows a quiet empty result:
  `cairn.run.nightscout_entries()` turns the failure into an `⚠ ALERT` line at the top of the report, saying no receipt
  was judged and why. Treat that alert as "look at Nightscout", never as a clean run.
- **Whole-call deadline (M2).** Connect, TLS handshake, headers and body together get at most 30 s, measured by the
  caller, so a slow handshake or a header drip can't hold a call longer. The cut-off thread is the limit above.
- **Pinned versions (L5).** Python 3.13 (`.python-version`; the plan's earlier "3.12" is superseded, and a test checks
  it), and every dependency is hash-locked in `requirements.lock` (`pip install --require-hashes -r requirements.lock`).
  `pip-audit` on the lock file found no known vulnerabilities on 2026-10-28. There is no CI, so re-run it by hand
  before each stage gate.
