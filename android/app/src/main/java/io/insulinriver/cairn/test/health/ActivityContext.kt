package io.insulinriver.cairn.test.health

import androidx.health.connect.client.HealthConnectClient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class ActivityContext(
    val title: String,
    val rows: List<String>,
    val debug: String,
    val requestAgain: Boolean,
    val action: String = "Checking",
    val sources: List<String> = emptyList(),
)

fun mapActivity(
    availability: String,
    granted: Array<String>,
    exerciseType: String?,
    exerciseStart: Long?,
    exerciseEnd: Long?,
    sleepStart: Long?,
    sleepEnd: Long?,
    steps: Long?,
    calories: Double?,
    heartRate: Int?,
    nowMillis: Long,
    zone: String,
): ActivityContext {
    val title = "Activity context (read-only)"
    when (availability) {
        "not_available" -> return ActivityContext(title, listOf("Health Connect is not available on this phone."), "Health Connect: not available", false, "Install Health Connect")
        "needs_update" -> return ActivityContext(title, listOf("Health Connect needs an install or update."), "Health Connect: needs install or update", false, "Install Health Connect")
        "access_off" -> return ActivityContext(title, listOf("Health Connect access is off."), "Health Connect: access off", true, "Allow Health Connect")
        "read_failed" -> return ActivityContext(title, listOf("Couldn't read Health Connect. Try again."), "Health Connect: read failed", false, healthActionLabel("read_failed", granted.size, false, 0, false))
    }
    val allow = granted.toSet()
    val rows = ArrayList<String>()
    var data = false
    if ("exercise" in allow && exerciseStart != null && exerciseEnd != null) {
        val kind = if (exerciseType.isNullOrBlank()) "Exercise" else exerciseType
        rows += "$kind, ${duration(exerciseStart, exerciseEnd)}, started ${clock(exerciseStart, zone)}"
        data = true
    } else if ("exercise" !in allow) {
        rows += "Exercise access is off."
    }
    val day = 24L * 60L * 60L * 1000L
    if ("sleep" in allow && sleepStart != null && sleepEnd != null && sleepEnd <= nowMillis && sleepEnd >= nowMillis - day) {
        rows += "Sleep, ${duration(sleepStart, sleepEnd)}"
        data = true
    } else if ("sleep" !in allow) {
        rows += "No sleep access."
    }
    if ("steps" !in allow) {
        rows += "Steps access is off."
    } else if (steps != null) {
        rows += "Steps today, $steps"
        data = true
    }
    if ("calories" in allow && calories != null && calories.isFinite()) {
        rows += "Active calories today, ${calories.roundToInt()}"
        data = true
    }
    if ("heart_rate" in allow && heartRate != null) {
        rows += "Last heart rate, $heartRate bpm"
        data = true
    }
    if (!data) rows += "No activity in the last 24 hours."
    val debug = if (data) "Health Connect: available, read 24h ok" else "Health Connect: available, empty 24h"
    return ActivityContext(title, rows, debug, false, healthActionLabel("available", allow.size, data, 0, false))
}

fun healthActionLabel(availability: String, grantedCount: Int, hasData: Boolean, originCount: Int, originFailed: Boolean): String = when {
    availability == "not_available" || availability == "needs_update" -> "Install Health Connect"
    grantedCount < 5 -> "Allow Health Connect"
    hasData || originCount > 0 || originFailed -> "Refresh"
    else -> "Connect a source"
}

fun installHealthConnectUri(marketHandled: Boolean): String = if (marketHandled) {
    "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"
} else {
    "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"
}

fun googleHealthTarget(fitbitInstalled: Boolean): String = if (fitbitInstalled) {
    "android.intent.action.MAIN com.fitbit.FitbitMobile android.intent.category.LAUNCHER"
} else {
    HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS
}

fun sourceLine(packageName: String, appLabel: String?): String {
    val name = if (packageName == "com.fitbit.FitbitMobile") "Google Health" else appLabel?.takeIf { it.isNotBlank() } ?: "Health Connect"
    return "From $name"
}

fun withHealthSetup(view: ActivityContext, grantedCount: Int, origins: Array<String>, originFailed: Boolean, labels: Array<String?>): ActivityContext {
    val hasData = view.rows.any { row ->
        row.startsWith("Steps today") || row.startsWith("Sleep,") || row.startsWith("Active calories today") ||
            row.startsWith("Last heart rate") || row.contains(", started ")
    }
    val availability = when {
        view.debug.contains("not available") -> "not_available"
        view.debug.contains("needs install") -> "needs_update"
        view.debug.contains("access off") -> "access_off"
        view.debug.startsWith("Health Connect: read failed") -> "read_failed"
        else -> "available"
    }
    val action = healthActionLabel(availability, grantedCount, hasData, origins.size, originFailed)
    val sources = origins.mapIndexed { index, pkg -> sourceLine(pkg, labels.getOrNull(index)) }
    return view.copy(action = action, sources = sources)
}

fun activityContextTexts(view: ActivityContext): List<String> = listOf(view.title) + view.rows + listOf(view.debug)

fun applyReadFailures(view: ActivityContext, failed: Array<String>, failureClass: String): ActivityContext {
    if (failed.isEmpty()) return view
    val drop = failed.toSet()
    val kept = view.rows.filterNot { row ->
        ("steps" in drop && row.startsWith("Steps today")) ||
            ("exercise" in drop && (row.startsWith("Walk") || row.startsWith("Run") || row.startsWith("Bike") || row.startsWith("Hike") || row.startsWith("Yoga") || row.startsWith("Exercise,"))) ||
            ("sleep" in drop && row.startsWith("Sleep,")) ||
            ("calories" in drop && row.startsWith("Active calories today")) ||
            ("heart_rate" in drop && row.startsWith("Last heart rate"))
    }
    val notes = failed.map { type ->
        when (type) {
            "steps" -> "Steps couldn't be read."
            "exercise" -> "Exercise couldn't be read."
            "sleep" -> "Sleep couldn't be read."
            "calories" -> "Active calories couldn't be read."
            else -> "Heart rate couldn't be read."
        }
    }
    val dataLeft = kept.any { row ->
        row.startsWith("Steps today") || row.startsWith("Sleep,") || row.startsWith("Active calories today") ||
            row.startsWith("Last heart rate") || row.contains(", started ")
    }
    val listed = failed.joinToString(", ") { type ->
        val name = when (type) {
            "heart_rate" -> "heart rate"
            else -> type
        }
        "$name failed ($failureClass)"
    }
    val debug = if (dataLeft) {
        "Health Connect: partial read, $listed"
    } else {
        "Health Connect: read failed ($failureClass)"
    }
    val rows = if (dataLeft) kept + notes else notes.ifEmpty { listOf("Couldn't read Health Connect. Try again.") }
    return view.copy(rows = rows, debug = debug)
}

private fun duration(start: Long, end: Long): String {
    val minutes = ((end - start) / 60000L).toInt().coerceAtLeast(0)
    val hours = minutes / 60
    val rem = minutes % 60
    return when {
        hours <= 0 -> "$minutes min"
        rem == 0 -> "$hours hr"
        else -> "$hours hr $rem min"
    }
}

private fun clock(millis: Long, zone: String): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
