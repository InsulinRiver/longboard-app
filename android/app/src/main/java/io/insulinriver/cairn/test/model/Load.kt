package io.insulinriver.cairn.test.model

import io.insulinriver.cairn.test.net.PATH_DEVICE
import io.insulinriver.cairn.test.net.PATH_ENTRIES
import io.insulinriver.cairn.test.net.PATH_STATUS
import io.insulinriver.cairn.test.net.PATH_TREATMENTS
import io.insulinriver.cairn.test.net.ReadOutcome
import java.time.Instant
import java.time.ZoneId

fun outcomeToPresented(outcome: ReadOutcome, now: Instant, zone: ZoneId): Presented {
    val bodies = outcome.snapshotBodies ?: return blankPresented(outcome.banner)
    val snapshot = parseBodies(
        bodies[PATH_STATUS],
        bodies[PATH_ENTRIES],
        bodies[PATH_DEVICE],
        bodies[PATH_TREATMENTS],
    )
    val banner = when {
        outcome.banner != null && snapshot.notes.isNotEmpty() ->
            outcome.banner + " " + snapshot.notes.joinToString(" ")
        outcome.banner != null -> outcome.banner
        snapshot.notes.isNotEmpty() -> snapshot.notes.joinToString(" ")
        else -> null
    }
    return present(snapshot, now, example = false, banner = banner, zone = zone)
}
