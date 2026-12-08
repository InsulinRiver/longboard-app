package io.insulinriver.cairn.test.glasses

import com.meta.wearable.dat.core.types.LinkState
import com.meta.wearable.dat.core.types.RegistrationState
import io.insulinriver.cairn.test.ui.linkStatusLine
import io.insulinriver.cairn.test.ui.registrationLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GlassesConnectTest {
    @Test fun registrationEntryPointAndCallbackAreWired() {
        val dat = source("glasses/DatWearables.kt").readText()
        val activity = source("MainActivity.kt").readText()
        val phone = source("ui/GlassesViewScreen.kt").readText()
        assertTrue(dat.contains("Wearables.startRegistration(activity)"))
        assertTrue(dat.contains("Wearables.handleIntent(intent)"))
        assertTrue(dat.contains("request.continueRegistration(activity)"))
        assertTrue(dat.contains("GlassesStrings.CALLBACK_SCHEME"))
        assertTrue(activity.contains("DatWearables.onCallback(this, intent)"))
        assertTrue(phone.contains("DatWearables.connect(activity)"))
        assertTrue(phone.contains("Connect glasses"))
    }

    @Test fun registrationLineUsesTheThreeStates() {
        assertEquals("Connected", registrationLine(true, "META_AI_NOT_INSTALLED"))
        assertEquals("Not connected", registrationLine(false, null))
        assertEquals("Error META_AI_NOT_INSTALLED", registrationLine(false, "META_AI_NOT_INSTALLED"))
    }

    @Test fun sendNeverRegistersWhenRegistered() {
        val send = functionBody(source("glasses/DatWearables.kt").readText(), "fun sendNow")
        assertTrue(send.isNotEmpty())
        org.junit.Assert.assertFalse(send.contains("startRegistration"))
    }

    @Test fun connectSkipsRegistrationWhenRegistered() {
        val connect = functionBody(source("glasses/DatWearables.kt").readText(), "fun connect")
        assertTrue(connect.contains("RegistrationState.REGISTERED"))
        assertTrue(connect.contains("Wearables.startRegistration(activity)"))
        assertTrue(connect.indexOf("REGISTERED") < connect.indexOf("Wearables.startRegistration"))
    }

    @Test fun autoStartDoesNotPromptOrRegister() {
        val body = functionBody(source("glasses/DatWearables.kt").readText(), "fun autoStartOnLaunch")
        assertTrue(body.isNotEmpty())
        org.junit.Assert.assertFalse(body.contains("startRegistration"))
        org.junit.Assert.assertFalse(body.contains("nearbyPermission.launch"))
        org.junit.Assert.assertFalse(body.contains("nearbyRequest"))
        val watch = functionBody(source("glasses/DatWearables.kt").readText(), "fun installForegroundWatch")
        assertTrue(watch.contains("autoStartOnLaunch"))
        val resume = functionBody(source("MainActivity.kt").readText(), "fun onResume")
        org.junit.Assert.assertFalse(resume.contains("DatWearables.autoStartOnLaunch"))
    }

    @Test fun noInitializeBeforeBluetoothGranted() {
        val dat = source("glasses/DatWearables.kt").readText()
        val phone = source("ui/GlassesViewScreen.kt").readText()
        org.junit.Assert.assertFalse(phone.contains("Wearables.initialize"))
        val prepare = functionBody(dat, "fun prepare")
        assertTrue(prepare.contains("BLUETOOTH_CONNECT"))
        assertTrue(prepare.contains("Wearables.initialize"))
        assertTrue(prepare.indexOf("BLUETOOTH_CONNECT") < prepare.indexOf("Wearables.initialize"))
        assertEquals(1, Regex("Wearables\\.initialize").findAll(dat).count())
    }

    @Test fun deniedBluetoothShowsAllowLine() {
        val strings = source("glasses/GlassesStrings.kt").readText()
        val dat = source("glasses/DatWearables.kt").readText()
        val activity = source("MainActivity.kt").readText()
        assertTrue(strings.contains("Allow Nearby devices for Longboard in phone settings."))
        assertTrue(dat.contains("GlassesStrings.ALLOW_NEARBY"))
        assertTrue(activity.contains("BLUETOOTH_CONNECT"))
        assertTrue(activity.contains("RequestPermission"))
    }

    @Test fun linkStateShownOnGlassesView() {
        assertEquals("Registered", linkStatusLine(RegistrationState.REGISTERED, null, false))
        assertEquals("Not registered", linkStatusLine(RegistrationState.AVAILABLE, null, null))
        assertEquals("Not registered", linkStatusLine(RegistrationState.REGISTERING, null, true))
        assertEquals("Registered, glasses linked", linkStatusLine(RegistrationState.REGISTERED, LinkState.CONNECTED, false))
        assertEquals("Registered, glasses linking", linkStatusLine(RegistrationState.REGISTERED, LinkState.CONNECTING, false))
        assertEquals("Registered, glasses not linked", linkStatusLine(RegistrationState.REGISTERED, LinkState.DISCONNECTED, false))
        val linked = linkStatusLine(RegistrationState.REGISTERED, LinkState.CONNECTED, false)
        org.junit.Assert.assertFalse(linked.contains("CONNECTED"))
        org.junit.Assert.assertFalse(linked.contains("DISCONNECTED"))
        org.junit.Assert.assertFalse(linked.contains("Developer Mode off"))
    }

    private fun functionBody(text: String, signature: String): String {
        val start = text.indexOf(signature)
        if (start < 0) return ""
        val brace = text.indexOf('{', start)
        if (brace < 0) return ""
        var depth = 0
        for (i in brace until text.length) {
            if (text[i] == '{') depth += 1
            if (text[i] == '}') {
                depth -= 1
                if (depth == 0) return text.substring(brace, i + 1)
            }
        }
        return ""
    }

    private fun source(rel: String): File {
        val direct = File("src/main/java/io/insulinriver/cairn/test/$rel")
        if (direct.isFile) return direct
        return File("app/src/main/java/io/insulinriver/cairn/test/$rel")
    }
}
