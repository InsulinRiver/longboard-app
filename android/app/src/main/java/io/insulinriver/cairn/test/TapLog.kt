package io.insulinriver.cairn.test

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pure formatting/parsing, unit-tested. One entry per line: epochMillis|event|detail */
object TapLogFormat {
    fun encode(t: Long, event: String, detail: String): String =
        "$t|${clean(event)}|${clean(detail)}"

    fun decode(line: String): Triple<Long, String, String>? {
        val p = line.split("|", limit = 3)
        if (p.size != 3) return null
        val t = p[0].toLongOrNull() ?: return null
        return Triple(t, p[1], p[2])
    }

    fun append(existing: String, line: String, max: Int = 200): String =
        (existing.lines().filter { it.isNotBlank() } + line).takeLast(max).joinToString("\n")

    private fun clean(s: String) = s.replace("|", "/").replace("\n", " ")
}

/** Local-only storage in SharedPreferences. Never leaves the phone. */
object TapLog {
    private const val PREFS = "cairn_test_log"
    private const val KEY = "log"

    fun add(ctx: Context, event: String, detail: String) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val line = TapLogFormat.encode(System.currentTimeMillis(), event, detail)
        sp.edit().putString(KEY, TapLogFormat.append(sp.getString(KEY, "") ?: "", line)).apply()
    }

    fun render(ctx: Context): String {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
        val fmt = SimpleDateFormat("MMM d HH:mm:ss", Locale.US)
        val rows = raw.lines().mapNotNull { TapLogFormat.decode(it) }.reversed()
        if (rows.isEmpty()) return "(no taps yet)"
        return rows.joinToString("\n") { (t, e, d) -> "${fmt.format(Date(t))}  $e: $d" }
    }

    fun clear(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
}
