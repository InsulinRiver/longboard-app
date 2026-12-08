package io.insulinriver.cairn.test.net

import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The only Nightscout pages this app reads.
 * The treatments-create check is a read that asks whether the token may write.
 * This app never sends a treatment.
 */
const val PATH_STATUS = "/api/v1/status.json"
const val PATH_ENTRIES = "/api/v1/entries.json"
const val PATH_DEVICE = "/api/v1/devicestatus.json"
const val PATH_TREATMENTS = "/api/v1/treatments.json"
const val PATH_PROFILE = "/api/v1/profile.json"
const val PATH_WRITE_CHECK = "/api/v2/authorization/debug/check/api:treatments:create"

val WRITE_PROBES = listOf(
    "api:treatments:create",
    "api:entries:create",
    "api:devicestatus:create",
    "api:profile:create",
    "api:food:create",
    "admin:api:subjects:read",
)

fun writeCheckPath(permission: String) = "/api/v2/authorization/debug/check/$permission"

val ALLOWED_PATHS = setOf(PATH_STATUS, PATH_ENTRIES, PATH_DEVICE, PATH_TREATMENTS, PATH_PROFILE, PATH_WRITE_CHECK)

fun isAllowedNightscoutPath(path: String): Boolean =
    path in ALLOWED_PATHS || path in WRITE_PROBES.map { writeCheckPath(it) }

/** Survives across refreshes. A 401 holds further reads for several minutes. */
class NightscoutBackoff(var untilMs: Long = 0) {
    fun blocked(nowMs: Long): Boolean = nowMs < untilMs
    fun trip(nowMs: Long) {
        untilMs = nowMs + BACKOFF_MS
    }

    companion object {
        const val BACKOFF_MS = 5L * 60L * 1000L
    }
}

private val TOKEN_SHAPE = Regex("^[a-z0-9_]{1,10}-[0-9a-f]{16}$")

data class Origin(val host: String, val port: Int) {
    fun base(): String = if (port == 443) "https://$host" else "https://$host:$port"
}

data class ReadRequest(val path: String, val query: Map<String, String>)

data class GetResult(
    val code: Int,
    val body: String,
    val problem: String? = null,
    val exceptionClass: String? = null,
    val remoteStatus: String? = null,
    val remoteReason: String? = null,
    val remoteLegacyReason: String? = null,
    val projectNumber: String? = null,
)

data class Decision(val ok: Boolean, val message: String)

fun interface NightscoutTransport {
    fun get(url: String, token: String): GetResult
}

fun isReadTokenShape(token: String): Boolean = TOKEN_SHAPE.matches(token.trim())

/** Header for a readable access token. Null when the value is not that shape, so an API secret is not sent. */
fun nightscoutAuthHeader(token: String): Pair<String, String>? {
    if (!isReadTokenShape(token)) return null
    return "api-secret" to token
}

/**
 * Accepts https://host or https://host:port and nothing else.
 * A path, a query, a fragment, or a user name is refused so a token cannot hide in the address.
 */
fun parseOrigin(raw: String): Origin? {
    val text = raw.trim()
    if (text.isEmpty() || text.any { it.code < 32 || it.code == 127 }) return null
    val uri = try {
        URI(text)
    } catch (_: Exception) {
        return null
    }
    if (uri.scheme != "https") return null
    if (uri.rawUserInfo != null) return null
    if (!uri.rawQuery.isNullOrEmpty() || uri.rawFragment != null) return null
    val path = uri.path
    if (!path.isNullOrEmpty() && path != "/") return null
    val host = uri.host ?: return null
    if (host.isBlank() || host.contains(':')) return null
    val port = if (uri.port == -1) 443 else uri.port
    if (port !in 1..65535) return null
    return Origin(host, port)
}

fun profileRequest(): ReadRequest = ReadRequest(PATH_PROFILE, emptyMap())

fun overviewRequests(now: Instant): List<ReadRequest> {
    val entriesSince = now.minus(Duration.ofHours(19)).toEpochMilli().toString()
    val treatmentsSince = DateTimeFormatter.ISO_INSTANT.format(now.minus(Duration.ofDays(21)))
    return listOf(
        ReadRequest(PATH_STATUS, emptyMap()),
        ReadRequest(PATH_ENTRIES, mapOf(findGte("date") to entriesSince, "count" to "400")),
        ReadRequest(PATH_DEVICE, mapOf("count" to "72")),
        ReadRequest(PATH_TREATMENTS, mapOf(findGte("created_at") to treatmentsSince, "count" to "1500")),
    )
}

fun readOnlyDecision(writeCode: Int): Decision = when (writeCode) {
    401 -> Decision(true, "Saved on this phone.")
    200 -> Decision(false, "This token can create treatments. It was not saved. Use a read-only token.")
    else -> Decision(false, "Longboard could not confirm this token is read-only, so it was not saved.")
}

private fun findGte(field: String): String = "find[$field][\$gte]"

fun ReadRequest.url(origin: Origin): String {
    if (!isAllowedNightscoutPath(path)) error("path not allowed")
    val base = origin.base() + path
    if (query.isEmpty()) return base
    val q = query.entries.joinToString("&") { (key, value) -> encode(key) + "=" + encode(value) }
    return "$base?$q"
}

private fun encode(text: String): String = buildString {
    for (ch in text) {
        if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == '~') append(ch)
        else append("%" + "%02X".format(Locale.US, ch.code))
    }
}


fun describeGetFailure(result: GetResult): String = when (result.problem) {
    "unreachable" -> "network error"
    "refused" -> "the request was refused"
    "too-large" -> "the reply was too large"
    else -> when (result.code) {
        401, 403 -> "HTTP ${result.code}, not authorized"
        0 -> "the read failed"
        else -> "HTTP ${result.code}"
    }
}

fun allFailedBanner(results: List<GetResult>): String {
    val reasons = results.map(::describeGetFailure).distinct()
    return if (reasons.size == 1) "Couldn't read Nightscout (${reasons[0]})."
    else "Couldn't read Nightscout (${reasons.joinToString("; ")})."
}

class NightscoutReader(private val transport: NightscoutTransport) {
    fun read(originRaw: String, token: String, now: Instant, backoff: NightscoutBackoff = NightscoutBackoff()): ReadOutcome {
        val origin = parseOrigin(originRaw) ?: return ReadOutcome(null, "Couldn't read Nightscout. The address isn't a valid https site.")
        if (!isReadTokenShape(token)) return ReadOutcome(null, "Couldn't read Nightscout. The saved token isn't a Nightscout read token.")
        if (backoff.blocked(now.toEpochMilli())) {
            return ReadOutcome(null, "Couldn't read Nightscout (HTTP 401, not authorized).")
        }
        val bodies = linkedMapOf<String, String?>()
        val failed = ArrayList<String>()
        val problems = ArrayList<GetResult>()
        for (request in overviewRequests(now)) {
            val result = call(request.url(origin), token)
            if (result.code == 401) {
                backoff.trip(now.toEpochMilli())
                return ReadOutcome(null, "Couldn't read Nightscout (HTTP 401, not authorized).")
            }
            val name = when (request.path) {
                PATH_STATUS -> "settings"
                PATH_ENTRIES -> "glucose"
                PATH_DEVICE -> "pump status"
                PATH_TREATMENTS -> "treatments"
                else -> "data"
            }
            if (result.code == 200 && result.problem == null) bodies[request.path] = result.body
            else {
                failed += "$name (${describeGetFailure(result)})"
                problems += result
            }
        }
        return ReadOutcome(
            snapshotBodies = bodies,
            banner = when {
                failed.size == overviewRequests(now).size -> allFailedBanner(problems)
                failed.isNotEmpty() -> "Some data didn't load: ${failed.joinToString(", ")}."
                else -> null
            },
        )
    }

    /** One GET of the stored profile. A missing profile is not filled in. A 401 starts the same backoff as a refresh. */
    fun readProfile(originRaw: String, token: String, backoff: NightscoutBackoff = NightscoutBackoff(), nowMs: Long = System.currentTimeMillis()): String? {
        val origin = parseOrigin(originRaw) ?: return null
        if (!isReadTokenShape(token)) return null
        if (backoff.blocked(nowMs)) return null
        val result = call(profileRequest().url(origin), token)
        if (result.code == 401) {
            backoff.trip(nowMs)
            return null
        }
        if (result.code != 200 || result.problem != null) return null
        return result.body
    }

    fun check(originRaw: String, token: String): Decision {
        val origin = parseOrigin(originRaw)
            ?: return Decision(false, "The address has to be an https site, with no token and no extra path.")
        if (!isReadTokenShape(token)) {
            return Decision(
                false,
                "That is not a Nightscout read token. It should be a short name, a dash, and 16 digits or letters a through f. An API secret is refused, and nothing was saved.",
            )
        }
        val read = call(ReadRequest(PATH_ENTRIES, mapOf("count" to "1")).url(origin), token)
        if (read.code != 200 || !read.body.trim().startsWith("[")) {
            return Decision(false, "The read did not succeed, so nothing was saved.")
        }
        for (permission in WRITE_PROBES) {
            val write = call(ReadRequest(writeCheckPath(permission), emptyMap()).url(origin), token)
            if (write.code != 401) {
                val why = if (permission == "api:treatments:create") {
                    "This token can create treatments. It was not saved. Use a read-only token."
                } else {
                    "This token was not denied for $permission. It was not saved. Use a read-only token."
                }
                return Decision(false, why)
            }
        }
        return Decision(true, "Saved on this phone.")
    }

    private fun call(url: String, token: String): GetResult = try {
        transport.get(url, token)
    } catch (_: Exception) {
        GetResult(0, "", "unreachable")
    }
}

data class ReadOutcome(val snapshotBodies: Map<String, String?>?, val banner: String?)
