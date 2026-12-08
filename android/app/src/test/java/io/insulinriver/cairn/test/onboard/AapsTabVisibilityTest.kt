package io.insulinriver.cairn.test.onboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AapsTabVisibilityTest {
    @Test fun visibilityTruthTable() {
        assertFalse(aapsTabVisible(null, aapsSkipped = true, aapsDirectHasData = false, nightscoutSaved = false, localSendReady = false))
        assertFalse(aapsTabVisible(null, aapsSkipped = false, aapsDirectHasData = false, nightscoutSaved = false, localSendReady = false))
        assertTrue(aapsTabVisible("direct", aapsSkipped = false, aapsDirectHasData = false, nightscoutSaved = false, localSendReady = false))
        assertFalse(aapsTabVisible("direct", aapsSkipped = true, aapsDirectHasData = false, nightscoutSaved = false, localSendReady = false))
        assertTrue(aapsTabVisible("nightscout", aapsSkipped = false, aapsDirectHasData = false, nightscoutSaved = true, localSendReady = false))
        assertFalse(aapsTabVisible("nightscout", aapsSkipped = false, aapsDirectHasData = false, nightscoutSaved = false, localSendReady = false))
        assertTrue(aapsTabVisible(null, aapsSkipped = true, aapsDirectHasData = true, nightscoutSaved = false, localSendReady = false))
        assertTrue(aapsTabVisible(null, aapsSkipped = true, aapsDirectHasData = false, nightscoutSaved = false, localSendReady = true))
    }

    @Test fun disconnectAapsClearsChoiceAndSetsSkipped() {
        val board = OnboardingBoard(aapsChoice = "direct", aapsSkipped = false).disconnectAaps()
        assertNull(board.aapsChoice)
        assertTrue(board.aapsSkipped)
    }
}
