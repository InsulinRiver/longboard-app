# Autotune and what Nightscout will show this build

Checked 2026-11-14 against public docs, not against a live site.

Nightscout's read API returns stored profiles from `GET /api/v1/profile.json`. A profile has basal segments, `sens` (ISF), and `carbratio`. That is the profile someone saved or uploaded. The API description does not include an Autotune suggestion table.

AAPS's Autotune page (https://androidaps.readthedocs.io/en/latest/AdvancedOptions/Autotune.html) says the comparison is inside AAPS: a Profile column, a Tuned column, and a percent column, shown after a run in the Autotune plugin. Activate creates or updates a local profile named Tuned. Uploading local profiles to Nightscout, described in the AAPS Nightscout setup, uploads profiles. It does not describe a separate document for the percent table.

This build therefore:

- reads the stored profile with the existing GET-only Nightscout path
- compares ISF, carb ratio, and basal segments that share a start time with the baseline the user typed
- shows the percent drift and whether it is at the 20% cap
- does not fill a missing segment
- does not treat any number in the profile as "Autotune suggests"
- does not invent a new setting

If the profile cannot be read, the card says so and suggests nothing. After two weekly checks in a row where a compared value is at or outside the 20% cap, the card says it is time to see the endo. That count is the stored profile against the typed baseline. It is not an Autotune proposal. The OK button only opens AAPS on its main screen.

A third-party tuner that writes a profile back to Nightscout is not called.
