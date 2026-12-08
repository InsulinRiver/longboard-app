package io.insulinriver.cairn.test.gmail

/**
 * Turns an HTML email into plain text for the receipt reader.
 * Scripts and styles are dropped. Tags are not interpreted beyond line breaks.
 */
fun htmlToText(html: String): String {
    var s = html
    s = SCRIPT_OR_STYLE.replace(s, " ")
    s = BREAK.replace(s, "\n")
    s = BLOCK_END.replace(s, "\n")
    s = CELL_END.replace(s, " ")
    s = TAG.replace(s, " ")
    s = s.replace("&nbsp;", " ", ignoreCase = true)
    s = s.replace("&amp;", "&", ignoreCase = true)
    s = s.replace("&lt;", "<", ignoreCase = true)
    s = s.replace("&gt;", ">", ignoreCase = true)
    s = s.replace("&quot;", "\"", ignoreCase = true)
    s = s.replace("&apos;", "'", ignoreCase = true)
    s = s.replace("&#39;", "'")
    s = DEC_ENTITY.replace(s) { m ->
        m.groupValues[1].toIntOrNull()?.takeIf { it in 32..0x10FFFF }?.let { String(Character.toChars(it)) } ?: " "
    }
    s = HEX_ENTITY.replace(s) { m ->
        m.groupValues[1].toIntOrNull(16)?.takeIf { it in 32..0x10FFFF }?.let { String(Character.toChars(it)) } ?: " "
    }
    s = SPACES.replace(s, " ")
    s = BLANK_LINES.replace(s, "\n\n")
    return s.lines().joinToString("\n") { it.trim() }.trim()
}

private val SCRIPT_OR_STYLE = Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1>")
private val BREAK = Regex("(?i)<br\\s*/?>")
private val BLOCK_END = Regex("(?i)</(p|div|tr|li|h[1-6]|table|section)>")
private val CELL_END = Regex("(?i)</t[dh]>")
private val TAG = Regex("(?s)<[^>]+>")
private val DEC_ENTITY = Regex("&#(\\d+);")
private val HEX_ENTITY = Regex("&#x([0-9a-fA-F]+);")
private val SPACES = Regex("[\\t ]+")
private val BLANK_LINES = Regex("\\n{3,}")
