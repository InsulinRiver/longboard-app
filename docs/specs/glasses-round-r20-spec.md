# Glasses round r20

Behavior for the glasses card when Nightscout status is missing or incomplete. Sample readings in tests are synthetic.

## N1

Keep a good glasses pull when `/status` lacks units. `GlassesFetch.pullWithStatus` must keep `entries`, `device`, and `treatments` when status is missing, non-200, or has no readable `settings.units`, and fall back to mg/dL (`unitIsMgdl = true`). The live card and the spoken line include mg/dL. When status says mmol, keep mmol. An unparseable or empty origin still gives all-nulls. The IOB gate is unchanged.

Tests: `GlassesUnitsTest.statusFailureIsNoNetwork`, `statusWithoutUnitsKeepsLiveCard`, `statusMissingKeepsLiveCard`. A stale IOB on that fixture still shows "Can't confirm IOB. Check AAPS."

## N2

Paint `EXAMPLE DATA` only when the card is from the bundled example or demo source. `GlassesCard` has `example: Boolean = false`, set at the paint edge. The live path is never example.

## N3

`linkStatusLine` uses the words "Registered" and "Not registered". After a successful send, show "Last sent to glasses h:mm" in device-local time. Do not show a raw link-state enum, and do not show "Developer Mode off" except for a definitive typed developer-mode error.

## N4

The phone glucose plate always draws a unit, falling back to mg/dL when `unitsLabel` is null.

## N5

After a `BLUETOOTH_CONNECT` grant, resume one pending connect, voice, or callback action once. Denial clears the pending action. A later grant does not repeat it.

Accepted limit: the mg/dL fallback mislabels a mmol site that omits units. mmol still wins when status says mmol.
