# Contributing

Build the Python package and the Android app with the steps in `README.md`.

Tests must pass before a change is merged: Python `pytest`, and the Android unit tests for `:app`, `:wear`, and `:watch-core` in `TZ=America/Denver` and again in `TZ=UTC`.

Do not put real health data, receipts, addresses, phone numbers, or tokens in fixtures. Use invented values.

A Developer Certificate of Origin sign-off is optional. Add `Signed-off-by: Your Name <you@example.com>` to the commit message if you want to certify the contribution.
