# Two phone bugs and the fixes

## Swipe on a Today card did nothing

The swipe state was tied to the card's position in the list, not to the row id. After a recompose, the dismiss callback could still close over an id from an earlier composition. `ShadowBook.dismiss` returns false when that id is not a current row, so the card snapped back.

Today is a `LazyColumn`. Each card is keyed by row id, so the swipe callback is the id of that row.

Tests: `TodayScreenTest.oneCardSwipedRightStaysGoneAfterTheModelReloadsSqlite` and `oneCardSwipedLeftStaysGoneAfterTheModelReloadsSqlite`.

## A failed Gmail list looked like an empty day

`pullNote` used one sentence whenever `PullReport.failed` was true. An empty Today list is a different state. A 401 takes the reconnect path and does not use the failure sentence.

An empty OAuth scope list is not a grant. The list result keeps HTTP status, exception class, and the error reason. Addresses and bearer tokens are stripped from the mail log.
