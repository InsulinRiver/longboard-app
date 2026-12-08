package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.time.Instant

/**
 * Status units are a fourth GET on the voice pull. Locked before that GET exists.
 */
class GlassesUnitsTest {
    private val t = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun mmolUnitsGiveTheMmolCard() {
        val transport = nightscout("mmol")
        val ports = play(transport)
        assertTrue(transport.urls.any { it.contains("/api/v1/status.json") })
        assertTrue(ports.spoken.single().contains("mmol/L"))
        assertTrue(ports.spoken.single().contains("7.8"))
    }

    @Test fun mgdlUnitsGiveTheMgdlCard() {
        val transport = nightscout("mg/dl")
        val ports = play(transport)
        assertTrue(transport.urls.any { it.contains("/api/v1/status.json") })
        assertTrue(ports.spoken.single().contains("mg/dL"))
        assertTrue(ports.spoken.single().contains("140"))
        assertTrue(!ports.spoken.single().contains("mmol"))
    }

    @Test fun statusFailureIsNoNetwork() {
        val transport = nightscout("mg/dl")
        transport.failStatus = true
        val ports = play(transport)
        val spoken = ports.spoken.single()
        assertTrue(spoken.contains("140"))
        assertTrue(spoken.contains("mg/dL"))
        org.junit.Assert.assertFalse(spoken.contains("Can't reach"))
    }

    private fun play(transport: StatusTransport): StatusPorts {
        val ports = StatusPorts(t)
        val portsCls = Class.forName("io.insulinriver.cairn.test.glasses.SessionPorts")
        val sessionCls = Class.forName("io.insulinriver.cairn.test.glasses.GlassesSession")
        val proxy = Proxy.newProxyInstance(portsCls.classLoader, arrayOf(portsCls), ports)
        val session = sessionCls.getConstructor(NightscoutTransport::class.java, portsCls).newInstance(transport, proxy)
        sessionCls.getMethod("onLaunch").invoke(session)
        return ports
    }

    private fun nightscout(units: String): StatusTransport {
        val glucoseAt = t - 3 * 60_000
        val iobAt = t - 4 * 60_000
        val stamp = Instant.ofEpochMilli(iobAt).toString()
        return StatusTransport().also {
            it.entries = """[{"type":"sgv","sgv":140,"date":$glucoseAt,"direction":"Flat"}]"""
            it.device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
            it.treatments = "[]"
            it.status = """{"settings":{"units":"$units"}}"""
        }
    }
}

private class StatusTransport : NightscoutTransport {
    val urls = ArrayList<String>()
    var entries: String = "[]"
    var device: String = "[]"
    var treatments: String = "[]"
    var status: String = "{}"
    var failStatus: Boolean = false

    override fun get(url: String, token: String): GetResult {
        urls += url
        if (url.contains("/api/v1/status.json")) {
            return if (failStatus) GetResult(500, "") else GetResult(200, status)
        }
        val body = when {
            url.contains("entries") -> entries
            url.contains("devicestatus") -> device
            url.contains("treatments") -> treatments
            else -> ""
        }
        return GetResult(200, body)
    }
}

private class StatusPorts(private val now: Long) : InvocationHandler {
    val spoken = ArrayList<String>()

    override fun invoke(proxy: Any, method: Method, args: Array<out Any>?): Any? {
        return when (method.name) {
            "equals" -> proxy === args?.get(0)
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "status-ports"
            "nowMillis" -> now
            "speak" -> { spoken += args!![0] as String; null }
            "sendCard", "clear", "removeDisplay", "stopSession", "sendSuccess", "sendFailure" -> null
            "schedule" -> null
            "origin" -> "https://example.invalid"
            "token" -> "example-0123456789abcdef"
            "unitIsMgdl" -> true
            "rangeLow" -> 70.0
            "rangeHigh" -> 180.0
            "tieDyeEnabled" -> true
            "readUnits" -> true
            else -> when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                java.lang.Long.TYPE -> 0L
                java.lang.Double.TYPE -> 0.0
                else -> null
            }
        }
    }
}
