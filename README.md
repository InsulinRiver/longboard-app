<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/readme/hero-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/readme/hero-light.png">
    <img src="docs/readme/hero-light.png" alt="Longboard by Insulin River. Longboard rides the wave. Research software, not FDA-cleared or approved. It doesn't dose insulin. Glucose values are example data." width="100%">
  </picture>
</p>

<h3 align="center">A companion app for anyone who counts carbs. It never doses.</h3>

<p align="center">
  <a href="LICENSE"><img alt="License: Apache 2.0" src="https://img.shields.io/badge/license-Apache%202.0-1F92B1?style=flat-square&labelColor=1C1951"></a>
  <img alt="Status: research build" src="https://img.shields.io/badge/status-research%20build-FAA826?style=flat-square&labelColor=1C1951">
  <img alt="Not a medical device" src="https://img.shields.io/badge/not%20a-medical%20device-A8204E?style=flat-square&labelColor=1C1951">
  <img alt="Read only" src="https://img.shields.io/badge/mode-read%20only-826C9C?style=flat-square&labelColor=1C1951">
  <a href="https://insulinriver.io"><img alt="insulinriver.io" src="https://img.shields.io/badge/insulinriver.io-visit-EB5A71?style=flat-square&labelColor=1C1951"></a>
</p>

## What Longboard does

Longboard is a companion app for anyone who counts carbs. It reads a fast-food receipt email and asks you, with one tap, only what it can't know ("Two Spicy Chicken sandwiches. How many were yours? [1] [2]"). Then it shows you the meal and its carbs, with the chain's own published source. It writes no carbs and never doses insulin. If you loop with AAPS, Longboard can open AAPS so you type the carbs in yourself.

If you use Nightscout, xDrip+ or AAPS, Longboard can also show your glucose, IOB, COB and an 18-hour graph. Without them, you still get meal carbs.

This build runs on Android phones and Wear OS watches. It reads receipts from Gmail, read-only. Chains with official carb data in this build are Chick-fil-A, Burger King, Sonic and McDonald's.

## Not a medical device

Longboard is not a medical device. It is experimental research software, not cleared or approved by the FDA or any regulator, and is not for diagnosing, treating, or making insulin or other dosing decisions. This public build is read-only: it contains no code that sends data to AndroidAPS or any insulin-dosing app, and it does not dose insulin. Nutrition values come from public restaurant data and may be wrong or out of date. Provided AS IS under the Apache 2.0 License, without warranties of any kind; use at your own risk. Not affiliated with or endorsed by any restaurant, Google, Meta, Tidepool, Nightscout, xDrip or AndroidAPS.

Use at your own risk. Always check carbs against your own count, and follow your care team's plan.

## Status

An early research build, **read-only**, in **Internal testing**. In this build Longboard writes nothing: it shows you the carb grams, and if you use AAPS it opens AAPS, where you type them yourself. It sends no bolus and writes no carbs.

This project states no result for glucose or for how often a carb number matches a meal.

<table align="center">
  <tr>
    <td align="center" width="50%"><img src="docs/readme/screen-why.png" alt="Longboard Why screen on a Google Pixel phone. Example data: what Longboard did with each receipt, and why."></td>
    <td align="center" width="50%"><img src="docs/readme/screen-watch.png" alt="Longboard watch face on a Google Pixel Watch. Example data: time, glucose, trend, IOB, heart rate and steps."></td>
  </tr>
</table>

<p align="center"><sub>All screens show example data. No real health data.</sub></p>

## How it works

<p align="center"><img src="docs/readme/how-it-works.png" alt="How Longboard works. 1 A receipt email arrives in your Gmail. 2 Longboard reads it, read only, and finds the official carb count. 3 One tap: it asks only what it can't know. 4 You say yes. Nothing moves on without your yes. Longboard never doses." width="100%"></p>

## What is in this repo

- `cairn/`: receipt parsing, official nutrition lookup, the ASK / INFORM / SKIP decision, and the confirm gate (`gate.py`). `boundary.py` is the only Python file that opens a network connection, and it only does read-only GETs.
- `tests/`: Python tests. `TESTS.md` explains them. Some tests skip when private fixtures are not present.
- `tools/`: scripts that build nutrition snapshots and reports.
- `android/`: the phone app. It can read one Nightscout site over HTTPS and show glucose, loop status, and an 18-hour graph. It can read Gmail with the read-only scope, ask one question, and open AAPS on its main screen. It does not write to Nightscout, AAPS, or Gmail. Gmail setup is `android/SETUP.md`.
- `docs/`: Nightscout auth notes, the phone erase spec, and what a Nightscout profile read does and does not include.
- `android/app/src/main/assets/nutrition/`: carb grams with the chain URL and the date each value was retrieved. Mappings are marked not yet reviewed.

## Build from source

Python tests:

```
python3.13 -m venv .venv && .venv/bin/pip install --require-hashes -r requirements.lock
mkdir -p local && echo ns.example.test > local/allowed_host.txt
.venv/bin/python -m pytest -q
```

Android: build and run the unit tests from `android/`:

```
cd android
./gradlew :app:testDebugUnitTest :wear:testDebugUnitTest :watch-core:test --console=plain
```

Release signing is optional. Put an uncommitted `android/signing.properties` next to the Gradle project, or set `LONGBOARD_SIGNING_PROPERTIES` to such a file. The file has `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. The same four values can be passed as `LONGBOARD_STORE_FILE`, `LONGBOARD_STORE_PASSWORD`, `LONGBOARD_KEY_ALIAS`, and `LONGBOARD_KEY_PASSWORD`.

If none of those are set, the release build uses the standard Android debug key so a source checkout still builds. Debug builds use that debug key as well. See `android/SETUP.md` for the Gmail client.

## Privacy

Gmail access is read-only, and your data stays on your phone. Longboard never writes to Gmail. Do not commit health data, receipts, Nightscout addresses, tokens, or keys. Privacy policy: [insulinriver.io/privacy.html](https://insulinriver.io/privacy.html).

## License

Longboard is distributed under the [Apache License, Version 2.0](LICENSE). See [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE). The software is provided as is, without warranty of any kind, as set out in sections 7 and 8 of the license. Third-party notices are in [`THIRD_PARTY.md`](THIRD_PARTY.md).

## Security

To report a security problem, follow [`SECURITY.md`](SECURITY.md). Please do not open a public issue for it.

## Contributing

See [`CONTRIBUTING.md`](CONTRIBUTING.md) for how to build, test, and contribute.

## Credits

Longboard works with, and is not affiliated with, these open projects:

- **[AAPS](https://github.com/nightscout/AndroidAPS)** (AndroidAPS): the open-source loop that does the dosing.
- **[Nightscout](https://nightscout.github.io)**: the open-source glucose and loop data site that Longboard reads.

<br>

<p align="center">
  <a href="https://insulinriver.io"><img src="docs/readme/insulin-river-mark.png" alt="Insulin River" height="56"></a><br>
  <sub><b>Longboard by Insulin River.</b> From the bloodstream to the stars.</sub>
</p>
