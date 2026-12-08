package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import io.insulinriver.cairn.test.net.PATH_DEVICE
import io.insulinriver.cairn.test.net.PATH_ENTRIES
import io.insulinriver.cairn.test.net.PATH_STATUS
import io.insulinriver.cairn.test.net.PATH_TREATMENTS
import io.insulinriver.cairn.test.net.ReadRequest
import io.insulinriver.cairn.test.net.parseOrigin
import io.insulinriver.cairn.test.net.url
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Locale

object GlassesFetch {
    private const val WINDOW_MS = 3L * 60L * 60L * 1000L
    private const val PROOF_MS = 5L * 60L * 1000L

    fun pull(transport: NightscoutTransport, origin: String, token: String, nowMillis: Long): PullResult {
        val parsed = parseOrigin(origin) ?: return PullResult(null, null, null, emptyList())
        val entriesUrl = ReadRequest(
            PATH_ENTRIES,
            mapOf(
                GlassesStrings.FIND_DATE to (nowMillis - WINDOW_MS).toString(),
                GlassesStrings.KEY_COUNT to GlassesStrings.COUNT_100,
            ),
        ).url(parsed)
        val deviceUrl = ReadRequest(
            PATH_DEVICE,
            mapOf(GlassesStrings.KEY_COUNT to GlassesStrings.COUNT_1),
        ).url(parsed)
        val entries = transport.get(entriesUrl, token)
        val device = transport.get(deviceUrl, token)
        val deviceBody = ok(device)
        val iobAt = deviceBody?.let { iobMillis(it) } ?: nowMillis
        val treatmentsUrl = ReadRequest(
            PATH_TREATMENTS,
            mapOf(
                GlassesStrings.FIND_CREATED to Instant.ofEpochMilli(iobAt - PROOF_MS).toString(),
                GlassesStrings.KEY_COUNT to GlassesStrings.COUNT_200,
            ),
        ).url(parsed)
        val treatments = transport.get(treatmentsUrl, token)
        return PullResult(ok(entries), deviceBody, ok(treatments), listOf(entriesUrl, deviceUrl, treatmentsUrl), entries, device, treatments)
    }

    fun pullWithStatus(transport: NightscoutTransport, origin: String, token: String, nowMillis: Long): StatusPull {
        val parsed = parseOrigin(origin) ?: return StatusPull(null, null, null, emptyList(), false, true, GlassesStrings.EMPTY)
        val statusUrl = ReadRequest(PATH_STATUS, emptyMap()).url(parsed)
        val status = transport.get(statusUrl, token)
        val base = pull(transport, origin, token, nowMillis)
        val mgdl = ok(status)?.let { unitIsMgdl(it) }
        val urls = listOf(statusUrl) + base.urls
        val report = GlassesStrings.fetchLine(slot(base.entryResult), slot(base.deviceResult), slot(base.treatmentResult), slot(status))
        return if (mgdl == null) {
            StatusPull(base.entries, base.device, base.treatments, urls, true, true, report)
        } else {
            StatusPull(base.entries, base.device, base.treatments, urls, true, mgdl, report)
        }
    }

    private fun slot(result: GetResult?): String {
        if (result == null) return GlassesStrings.FETCH_UNREACHABLE
        val name = result.exceptionClass
        if (result.problem == GlassesStrings.FETCH_TIMEOUT || (name != null && name.endsWith(GlassesStrings.FETCH_TIMEOUT_CLASS))) {
            return GlassesStrings.FETCH_TIMEOUT
        }
        if (result.problem == GlassesStrings.FETCH_UNREACHABLE) return GlassesStrings.fetchProblem(GlassesStrings.FETCH_UNREACHABLE, name)
        if (result.problem != null) return result.problem
        return if (result.code == 200) GlassesStrings.COUNT_200 else result.code.toString()
    }

    private fun unitIsMgdl(body: String): Boolean? {
        val obj = try {
            JSONObject(body)
        } catch (_: Exception) {
            return null
        }
        val settings = obj.optJSONObject(GlassesStrings.KEY_SETTINGS) ?: return null
        val units = text(settings, GlassesStrings.KEY_UNITS) ?: return null
        return !units.lowercase(Locale.US).startsWith(GlassesStrings.UNIT_MMOL)
    }

    private fun ok(result: GetResult): String? = if (result.code == 200 && result.problem == null) result.body else null

    private fun iobMillis(body: String): Long? {
        val rows = try {
            val trimmed = body.trim()
            if (!trimmed.startsWith(GlassesStrings.ARRAY_OPEN)) return null
            JSONArray(trimmed)
        } catch (_: Exception) {
            return null
        }
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val openaps = row.optJSONObject(GlassesStrings.KEY_OPENAPS) ?: continue
            if (!openaps.has(GlassesStrings.KEY_IOB) || openaps.isNull(GlassesStrings.KEY_IOB)) continue
            val raw = openaps.get(GlassesStrings.KEY_IOB)
            val obj = when (raw) {
                is JSONObject -> raw
                is JSONArray -> raw.optJSONObject(0) ?: continue
                else -> continue
            }
            iso(text(obj, GlassesStrings.KEY_TIME))?.let { return it }
            iso(text(obj, GlassesStrings.KEY_TIMESTAMP))?.let { return it }
            iso(text(row, GlassesStrings.KEY_CREATED))?.let { return it }
        }
        return null
    }

    private fun text(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.get(key) as? String
    }

    private fun iso(text: String?): Long? {
        if (text.isNullOrEmpty()) return null
        return try {
            Instant.parse(text).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}
