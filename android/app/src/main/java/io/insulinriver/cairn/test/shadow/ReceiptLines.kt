package io.insulinriver.cairn.test.shadow

import java.util.Locale

/**
 * One rule for a line that belongs to the item above it.
 * No restaurant names. Callers attach a child to the nearest parent and never count it as an item.
 *
 * [indent] is how many columns deeper this line sits than the previous item. Zero means it is not deeper.
 * [htmlDepth] is the 1-based row inside one table or list group. Row 1 is the priced item. Row 2 and later are children.
 * A price of 0 is the printed $0.00 rule. The caller passes that price only for a line that follows a priced item.
 */
enum class ChildVerb { REMOVE, ADD, OTHER }

private val CHILD_PREFIX = Regex(
    """(?i)^(?:(?:no|without|hold|remove|add|extra|sub|substitute|light|lite|plain|only|side\s+of|on\s+the\s+side)\b|w/)""",
)

fun childText(text: String): String =
    text.trim().trimStart('•', '-', '*', '–').trim()

fun childVerb(text: String): ChildVerb? {
    val clean = childText(text)
    val match = CHILD_PREFIX.find(clean) ?: return null
    val word = match.value.lowercase(Locale.US)
    return when {
        word.startsWith("no") || word.startsWith("without") || word.startsWith("hold") || word.startsWith("remove") ->
            ChildVerb.REMOVE
        word.startsWith("add") || word.startsWith("extra") || word.startsWith("sub") ||
            word.startsWith("light") || word.startsWith("lite") -> ChildVerb.ADD
        else -> ChildVerb.OTHER
    }
}

fun isChildLine(text: String, priceCents: Int?, indent: Int, htmlDepth: Int): Boolean {
    if (childVerb(text) != null) return true
    if (priceCents == 0) return true
    if (indent > 0) return true
    if (htmlDepth >= 2) return true
    return false
}

data class HtmlItemRow(
    val text: String,
    val priceCents: Int?,
    val rowInGroup: Int,
    val fontPx: Int?,
)

private val HTML_TABLE = Regex("(?is)<table\\b[^>]*>(.*?)</table>")
private val HTML_LIST = Regex("(?is)<ul\\b[^>]*>(.*?)</ul>")
private val HTML_ROW = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>")
private val HTML_LI = Regex("(?is)<li\\b[^>]*>(.*?)</li>")
private val HTML_CELL = Regex("(?is)<t[dh]\\b([^>]*)>(.*?)</t[dh]>")
private val HTML_TAGS = Regex("(?is)<[^>]+>")
private val HTML_FONT = Regex("(?i)font-size\\s*:\\s*(\\d+)\\s*px")
private val HTML_MONEY = Regex("""\$\s*(\d+)\.(\d{2})""")

/** Rows of each table or list, in order. Row 1 is the group item. Later rows are nested under it. */
fun htmlItemRows(html: String?): List<HtmlItemRow> {
    if (html.isNullOrBlank()) return emptyList()
    val out = ArrayList<HtmlItemRow>()
    fun addGroup(chunks: List<String>) {
        chunks.forEachIndexed { index, chunk ->
            val cells = HTML_CELL.findAll(chunk).toList()
            val raw = if (cells.isEmpty()) chunk else cells.joinToString(" ") { it.groupValues[2] }
            val style = cells.joinToString(" ") { it.groupValues[1] } + " " + chunk
            val font = HTML_FONT.find(style)?.groupValues?.get(1)?.toIntOrNull()
            val text = HTML_TAGS.replace(raw, " ").replace(Regex("\\s+"), " ").trim()
            if (text.isEmpty()) return@forEachIndexed
            out += HtmlItemRow(text, htmlCents(text), index + 1, font)
        }
    }
    for (table in HTML_TABLE.findAll(html)) {
        val rows = HTML_ROW.findAll(table.groupValues[1]).map { it.groupValues[1] }.toList()
        if (rows.isNotEmpty()) addGroup(rows)
    }
    for (list in HTML_LIST.findAll(html)) {
        val items = HTML_LI.findAll(list.groupValues[1]).map { it.groupValues[1] }.toList()
        if (items.isNotEmpty()) addGroup(items)
    }
    return out
}

private fun htmlCents(text: String): Int? {
    val match = HTML_MONEY.find(text) ?: return null
    val dollars = match.groupValues[1].toIntOrNull() ?: return null
    if (dollars > 100_000) return null
    return dollars * 100 + match.groupValues[2].toInt()
}
