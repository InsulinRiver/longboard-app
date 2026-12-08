package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.shadow.SetupState
import io.insulinriver.cairn.test.shadow.setupFrom
import io.insulinriver.cairn.test.shadow.toJson
import org.junit.Assert.assertEquals
import org.junit.Test

class SetupStateRoundTripTest {
    @Test fun mailCheckOnAndOffRoundTrip() {
        for (mode in listOf("on", "off")) {
            val state = SetupState(
                promise = true,
                gmail = "connected",
                nightscout = "skipped",
                notifications = "on",
                baseline = "done",
                portal = "skipped",
                usualNoted = true,
                done = true,
                mailCheck = mode,
            )
            val restored = setupFrom(state.toJson())
            assertEquals(state, restored)
            assertEquals(mode, restored.mailCheck)
        }
    }
}
