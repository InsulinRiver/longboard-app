package io.insulinriver.cairn.test.shadow

import org.json.JSONObject

/** Skip is stored as skip. It is not a yes, and it does not connect anything. */
data class SetupState(
    val promise: Boolean = false,
    val gmail: String = "unset",
    val nightscout: String = "unset",
    val notifications: String = "unset",
    val baseline: String = "unset",
    val portal: String = "unset",
    val usualNoted: Boolean = false,
    val done: Boolean = false,
    val mailCheck: String = "on",
) {
    fun ready(): Boolean = promise && done
}

fun SetupState.toJson(): String = JSONObject()
    .put("promise", promise)
    .put("gmail", gmail)
    .put("nightscout", nightscout)
    .put("notifications", notifications)
    .put("baseline", baseline)
    .put("portal", portal)
    .put("usualNoted", usualNoted)
    .put("done", done)
    .put("mailCheck", mailCheck)
    .toString()

fun setupFrom(json: String?): SetupState {
    if (json.isNullOrBlank()) return SetupState()
    val o = try {
        JSONObject(json)
    } catch (_: Exception) {
        return SetupState()
    }
    return SetupState(
        promise = o.optBoolean("promise", false),
        gmail = o.optString("gmail", "unset"),
        nightscout = o.optString("nightscout", "unset"),
        notifications = o.optString("notifications", "unset"),
        baseline = o.optString("baseline", "unset"),
        portal = o.optString("portal", "unset"),
        usualNoted = o.optBoolean("usualNoted", false),
        done = o.optBoolean("done", false),
        mailCheck = o.optString("mailCheck", "on").ifBlank { "on" },
    )
}
