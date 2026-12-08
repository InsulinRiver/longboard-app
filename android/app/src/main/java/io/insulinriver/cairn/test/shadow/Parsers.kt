package io.insulinriver.cairn.test.shadow

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Port of cairn/parsers.py. A chain we cannot parse is an error, never a guess.
 * Prices are kept so the receipt can be checked to the cent. A missing price stays missing.
 */
/** Example zone for receipts that do not name one. Not a claim about where anyone lives. */
/** The phone's zone. Read at use, not a fixed zone. */
val RECEIPT_ZONE: ZoneId
    get() = ZoneId.systemDefault()

private val PRICE = Regex("""^\+?\s*-?\$\d+(\.\d+)?$""")
private val CENTS = Regex("""^\$\s*(\d+)\.(\d{2})$""")

data class Modifier(val text: String, val action: String, val count: Int = 1)

data class Item(
    val name: String,
    val qty: Int,
    val qtySource: String = "printed",
    val modifiers: List<Modifier> = emptyList(),
    val parent: String? = null,
    val priceCents: Int? = null,
)

data class Order(
    val messageId: String,
    val chain: String,
    val store: String,
    val localTime: ZonedDateTime,
    val tz: String = ZoneId.systemDefault().id,
    val timeSource: String,
    val orderNumber: String?,
    val items: List<Item>,
    val subtotalCents: Int? = null,
    val taxCents: Int? = null,
    val totalCents: Int? = null,
    val discountCents: Int = 0,
    val discountKnown: Boolean = true,
    val discountAfterSubtotalCents: Int = 0,
    val tipCents: Int = 0,
    val tipKnown: Boolean = true,
)

class ParseException(message: String) : Exception(message)

data class Receipt(
    val messageId: String,
    val from: String,
    val dateUtc: String,
    val body: String,
    val html: String? = null,
)

fun chainOf(sender: String): String? {
    val s = sender.lowercase(Locale.US)
    val keys = listOf(
        "mcdonalds" to "mcdonalds",
        "wendys" to "wendys",
        "chick-fil-a" to "chick_fil_a",
        "chickfila" to "chick_fil_a",
        "burgerking" to "burger_king",
        "bk.com" to "burger_king",
        "sonic" to "sonic",
        "starbucks" to "starbucks",
        "taco-bell" to "taco_bell",
        "tacobell" to "taco_bell",
    )
    return keys.firstOrNull { s.contains(it.first) }?.second
}

fun merchantQuery(): String {
    val known = listOf("mcdonalds", "wendys", "chick-fil-a", "chickfila", "burgerking", "bk.com", "sonic", "starbucks", "tacobell", "taco-bell")
        .joinToString(" OR ") { "from:$it" }
    val delivery = listOf("doordash", "ubereats", "grubhub", "postmates", "seamless", "chownow", "toasttab", "instacart")
        .joinToString(" OR ") { "from:$it" }
    val generic = listOf(
        "subject:receipt",
        "subject:\"order confirmation\"",
        "subject:\"your order\"",
        "subject:\"thanks for your order\"",
        "\"order number\"",
        "\"order#\"",
        "\"order #\"",
    ).joinToString(" OR ")
    val deny = listOf("amazon", "apple.com", "itunes.com", "paypal", "venmo")
        .joinToString(" ") { "-from:$it" }
    return "newer_than:21d -in:sent -in:chat $deny ($generic OR $known OR $delivery)"
}

private val CHAIN_LABELS = mapOf(
    "mcdonalds" to "McDonald's",
    "wendys" to "Wendy's",
    "chick_fil_a" to "Chick-fil-A",
    "burger_king" to "Burger King",
    "sonic" to "Sonic",
    "starbucks" to "Starbucks",
    "taco_bell" to "Taco Bell",
)

/** Visible merchant name from a From header. Does not require a known restaurant. */
fun senderDisplay(from: String): String {
    val trimmed = from.trim()
    if (trimmed.isEmpty()) return ""
    val name = trimmed.substringBefore('<').trim().trim('"', '\'')
    if (name.isNotBlank() && '@' !in name) return name
    chainOf(trimmed)?.let { CHAIN_LABELS[it] }?.let { return it }
    val email = Regex("<([^>]+)>").find(trimmed)?.groupValues?.get(1) ?: trimmed
    return email.substringBefore('@').replace('.', ' ').trim()
}

fun parseCents(text: String): Int? {
    val m = CENTS.matchEntire(text.trim()) ?: return null
    val dollars = m.groupValues[1].toIntOrNull() ?: return null
    val cents = m.groupValues[2].toIntOrNull() ?: return null
    if (dollars > 100_000) return null
    return dollars * 100 + cents
}

fun addsUp(order: Order): Boolean {
    if (order.items.isEmpty()) return false
    if (order.items.any { it.priceCents == null && it.parent == null }) return false
    val sub = order.subtotalCents ?: return false
    val tax = order.taxCents ?: return false
    val total = order.totalCents ?: return false
    if (!order.discountKnown || !order.tipKnown) return false
    val sum = order.items.sumOf { it.priceCents ?: 0 }
    val afterDiscount = sum - order.discountCents
    return afterDiscount == sub &&
        sub.toLong() - order.discountAfterSubtotalCents + tax.toLong() + order.tipCents.toLong() == total.toLong()
}

fun parse(rec: Receipt): Order {
    val withTotals = { order: Order ->
        val totals = attachTotals(order, rec.body)
        if (totals.items.isEmpty()) throw ParseException("receipt has no items we could read")
        totals
    }
    val generic = try {
        withTotals(parseGeneric(rec))
    } catch (_: Exception) {
        null
    }
    val chain = chainOf(rec.from)
    val specific = if (chain == null) null else try {
        withTotals(parseKnownChain(rec, chain))
    } catch (_: Exception) {
        null
    }
    return pickOrder(generic, specific) ?: throw ParseException("receipt did not match a known layout")
}

/** Generic reader first. A chain-specific parse is used only when it adds up and the generic one does not, or when generic found no items. */
fun pickOrder(generic: Order?, specific: Order?): Order? {
    val gOk = generic != null && generic.items.isNotEmpty()
    val sOk = specific != null && specific.items.isNotEmpty()
    val gAdd = gOk && addsUp(generic!!)
    val sAdd = sOk && addsUp(specific!!)
    return when {
        gAdd -> generic
        sAdd -> specific
        gOk -> generic
        sOk -> specific
        else -> null
    }
}

private fun parseKnownChain(rec: Receipt, chain: String): Order = try {
    when (chain) {
        "mcdonalds" -> parseMcdonalds(rec)
        "wendys" -> parseWendys(rec)
        "chick_fil_a" -> parseChickFilA(rec)
        "burger_king" -> parseBurgerKing(rec)
        "sonic" -> parseSonic(rec)
        "starbucks" -> parseStarbucks(rec)
        else -> throw ParseException("no parser for sender")
    }
} catch (e: ParseException) {
    throw e
} catch (_: Exception) {
    throw ParseException("$chain receipt did not match the known layout")
}

private fun attachTotals(order: Order, body: String): Order {
    val totals = labeledTotals(linesOf(body))
    var tax = totals.tax
    if (tax == null && totals.sub != null && totals.total != null && totals.sub == totals.total) {
        tax = 0
    }
    return order.copy(
        subtotalCents = totals.sub,
        taxCents = tax,
        totalCents = totals.total,
        discountCents = totals.discount,
        discountKnown = totals.discountKnown,
        discountAfterSubtotalCents = totals.discountAfterSub,
        tipCents = totals.tip,
        tipKnown = totals.tipKnown,
    )
}

private val QTY_PRICE = Regex("""^(.+?)\s+Qty\s+(\d+)\s+(\$\d+\.\d{2})$""", RegexOption.IGNORE_CASE)
private val LEADING_QTY_PRICE = Regex("""^(\d{1,3})\s*[xX×]?\s+(.+?)\s+(\$\s*\d+\.\d{2})$""")
private val LEADING_QTY_NAME = Regex("""^(\d{1,3})\s*[xX×]?\s+(.+)$""")
private val BARE_QTY = Regex("""^(\d{1,3})[xX×]?$""")
private val MOD_LINE = Regex("""^(?:[•\-]\s*)?(NO|ADD|EXTRA|LIGHT|REMOVE)\b(.*)$""", RegexOption.IGNORE_CASE)
private val TRAILING_PRICE = Regex("""^(.*?)\s+\+?(\$\s*\d+\.\d{2})$""")
private val STANDALONE_PRICE = Regex("""^\+?\s*(\$\s*\d+\.\d{2})$""")
private val GENERIC_NON_ITEM_NAME = Regex(
    """(?i)^(?:subtotal|tax|sales\s*tax|tax\s*amount|tip|gratuity|total|order\s*total|grand\s*total|""" +
        """payment|discount|discounts|savings|delivery\s*fee|service\s*fee|fees?|visa|mastercard|amex|""" +
        """debit|credit|cash|change|balance|amount|check\s*#|table\s+\d+|order\s*(?:#|number)|""" +
        """ordered|time|date|transaction|authorization|approval)""",
)

private fun isGenericSkipLine(low: String): Boolean =
    low == "subtotal" || low.startsWith("subtotal ") || low == "tax" || low.startsWith("tax ") ||
        low.startsWith("sales tax") || low == "tip" || low.startsWith("tip ") ||
        low == "gratuity" || low.startsWith("gratuity ") ||
        low == "total" || (low.startsWith("total ") && "saving" !in low) ||
        low.startsWith("order total") || low.startsWith("payment") ||
        low == "discount" || low.startsWith("discount ") || low.startsWith("discounts") ||
        low.startsWith("check #") || low.startsWith("check#") ||
        low.startsWith("transaction ") || low.startsWith("authorization") || low.startsWith("approval")

private fun looksLikeGenericItemName(name: String): Boolean {
    val clean = name.trim()
    if (clean.isEmpty() || !clean.any { it.isLetter() }) return false
    if ('$' in clean) return false
    if (GENERIC_NON_ITEM_NAME.containsMatchIn(clean)) return false
    if (isChildLine(clean, null, 0, 0)) return false
    if (Regex("""\b\d{1,2}/\d{1,2}/\d{2,4}\b""").containsMatchIn(clean)) return false
    return true
}

private data class BodyLine(val text: String, val indent: Int)

private val UNIT_PAREN = Regex("""^\(\$[\d.]+\)$""")

private fun bodyLines(body: String): List<BodyLine> =
    body.split('\n').map { raw ->
        val indent = raw.indexOfFirst { it != ' ' && it != '\t' }.let { if (it < 0) raw.length else it }
        BodyLine(raw.trim(), indent)
    }.filter { it.text.isNotEmpty() }

private fun parseGeneric(rec: Receipt): Order {
    val l = bodyLines(rec.body)
    if (l.isEmpty()) throw ParseException("empty receipt")
    val chain = chainOf(rec.from)
    val htmlRows = htmlItemRows(rec.html)
    var htmlCursor = 0
    fun htmlDepth(name: String, take: Boolean): Int {
        if (htmlRows.isEmpty()) return 0
        val limit = minOf(htmlRows.size, htmlCursor + 6)
        for (index in htmlCursor until limit) {
            if (htmlRows[index].text.equals(name, ignoreCase = true)) {
                if (take) htmlCursor = index + 1
                return htmlRows[index].rowInGroup
            }
        }
        return 0
    }
    val items = mutableListOf<Item>()
    var itemIndent = 0
    var i = 0
    while (i < l.size) {
        val line = l[i].text
        val low = line.lowercase(Locale.US)
        if (isGenericSkipLine(low)) {
            val totals = low == "discount" || low.startsWith("discount") ||
                low == "subtotal" || low.startsWith("subtotal") ||
                low == "total" || (low.startsWith("total ") && "saving" !in low)
            if (totals) break
            i += 1
            continue
        }
        val qty = QTY_PRICE.matchEntire(line)
        if (qty != null) {
            var name = qty.groupValues[1].trim()
            if (chain == "mcdonalds") name = name.replace(Regex("""(?i)\s+1P$"""), "").trim()
            items += Item(name = name, qty = qty.groupValues[2].toInt(), priceCents = parseCents(qty.groupValues[3]))
            itemIndent = l[i].indent
            i += 1
            continue
        }
        val pricedHead = TRAILING_PRICE.matchEntire(line)
        val head = pricedHead?.groupValues?.get(1)?.trim()?.ifEmpty { line } ?: line
        val inlineCents = pricedHead?.let { parseCents(it.groupValues[2]) }
        val deeper = if (items.isNotEmpty() && l[i].indent > itemIndent) l[i].indent - itemIndent else 0
        val depth = htmlDepth(head, take = false)
        // Indent alone is not enough: a Toast component line is indented and still not a modifier.
        // A deeper line is a child when it is also a $0.00 line, a child verb, or a later HTML row.
        val nested = childVerb(head) != null || depth >= 2 || (deeper > 0 && inlineCents == 0)
        if (items.isNotEmpty() && nested && isChildLine(head, inlineCents, deeper, depth)) {
            htmlDepth(head, take = true)
            val text: String
            val extra: Int?
            var step = 1
            if (pricedHead != null) {
                text = head
                extra = inlineCents
            } else {
                val nextPrice = l.getOrNull(i + 1)?.text?.let { STANDALONE_PRICE.matchEntire(it)?.groupValues?.get(1) }
                if (nextPrice != null) {
                    text = line
                    extra = parseCents(nextPrice)
                    step = 2
                } else {
                    text = line
                    extra = null
                }
            }
            val last = items.removeAt(items.lastIndex)
            val base = last.priceCents
            val nextPrice = if (base != null && extra != null) base + extra else base
            items += last.copy(modifiers = last.modifiers + mod(text), priceCents = nextPrice)
            i += step
            continue
        }
        val leading = LEADING_QTY_PRICE.matchEntire(line)
        if (leading != null) {
            val count = leading.groupValues[1].toIntOrNull()
            val name = leading.groupValues[2].trim()
            val price = parseCents(leading.groupValues[3])
            if (count != null && count in 1..99 && price != null && looksLikeGenericItemName(name)) {
                items += Item(name = name, qty = count, priceCents = price)
                itemIndent = l[i].indent
                i += 1
                continue
            }
        }
        val split = LEADING_QTY_NAME.matchEntire(line)
        val nextStandalone = l.getOrNull(i + 1)?.text?.let { CENTS.matchEntire(it.trim()) }
        if (split != null && nextStandalone != null) {
            val count = split.groupValues[1].toIntOrNull()
            val name = split.groupValues[2].trim()
            val price = parseCents(l[i + 1].text)
            if (count != null && count in 1..99 && price != null && looksLikeGenericItemName(name)) {
                items += Item(name = name, qty = count, priceCents = price)
                itemIndent = l[i].indent
                i += 2
                continue
            }
        }
        if (i + 2 < l.size) {
            val bareQty = BARE_QTY.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull()
            if (bareQty != null && bareQty in 1..99) {
                val nameLine = l[i + 1]
                val name = nameLine.text
                var priceAt = i + 2
                val between = mutableListOf<String>()
                if (priceAt < l.size && UNIT_PAREN.matches(l[priceAt].text) && priceAt + 1 < l.size) priceAt += 1
                while (priceAt < l.size && parseCents(l[priceAt].text) == null && childVerb(l[priceAt].text) != null) {
                    between += l[priceAt].text
                    priceAt += 1
                }
                val price = l.getOrNull(priceAt)?.text?.let { parseCents(it) }
                val depth = htmlDepth(name, take = false)
                val nameDeeper = if (items.isNotEmpty() && nameLine.indent > itemIndent) nameLine.indent - itemIndent else 0
                val child = items.isNotEmpty() && price != null && isChildLine(name, price, nameDeeper, depth)
                if (price != null && child) {
                    htmlDepth(name, take = true)
                    val last = items.removeAt(items.lastIndex)
                    val base = last.priceCents
                    items += last.copy(modifiers = last.modifiers + mod(name), priceCents = if (base != null) base + price else base)
                    i = priceAt + 1
                    continue
                }
                if (price != null && looksLikeGenericItemName(name) && !isChildLine(name, null, nameDeeper, depth)) {
                    htmlDepth(name, take = true)
                    items += Item(
                        name = name.trim(),
                        qty = bareQty,
                        modifiers = between.map { mod(it) },
                        priceCents = price,
                    )
                    itemIndent = nameLine.indent
                    i = priceAt + 1
                    continue
                }
            }
        }
        i += 1
    }
    if (items.isEmpty()) throw ParseException("no item lines")
    val outChain = chain ?: "other"
    val store = senderDisplay(rec.from).ifBlank { "Unknown merchant" }
    val whenAt = emailLocal(rec)
    val texts = l.map { it.text }
    val orderNo = texts.firstOrNull { it.startsWith("Order#") || it.startsWith("Order #") || it.lowercase(Locale.US).startsWith("order number") }
        ?.substringAfter("#")?.substringAfter(":")?.trim()
        ?: texts.firstOrNull { it.startsWith("Check #", ignoreCase = true) || it.startsWith("Check#", ignoreCase = true) }
            ?.substringAfter("#")?.trim()?.substringBefore(" ")
    return Order(rec.messageId, outChain, store, whenAt, timeSource = "email_sent_time", orderNumber = orderNo, items = items)
}

private fun linesOf(body: String): List<String> =
    body.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

private fun emailLocal(rec: Receipt): ZonedDateTime =
    Instant.parse(rec.dateUtc).atZone(RECEIPT_ZONE)

private fun mod(text: String): Modifier {
    val t = text.trimStart('•').trim()
    val low = t.lowercase(Locale.US)
    val action = when {
        low.startsWith("no ") || low.startsWith("remove ") -> "remove"
        low.startsWith("add ") || low.startsWith("extra ") || low.startsWith("regular ") ||
            "sauce" in low || "dip" in low || "syrup" in low -> "add"
        else -> "choice"
    }
    return Modifier(t, action)
}

private fun mergeCounts(mods: List<Modifier>): List<Modifier> {
    val counts = mods.groupingBy { it.text }.eachCount()
    val seen = linkedSetOf<String>()
    val out = mutableListOf<Modifier>()
    for (m in mods) {
        if (seen.add(m.text)) out += m.copy(count = counts[m.text] ?: 1)
    }
    return out
}

private fun local(text: String, pattern: DateTimeFormatter): ZonedDateTime =
    LocalDateTime.parse(text, pattern).atZone(RECEIPT_ZONE)

private val MD_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yyyy h:mm:ss a", Locale.US)
private val WENDYS_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yy h:mm a", Locale.US)
private val SONIC_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d/yyyy 'at' h:mm a", Locale.US)
private val STARBUCKS_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a", Locale.US)

private val MD_QTY_ONLY = Regex("""Qty\s+(\d+)""", RegexOption.IGNORE_CASE)
private val MD_ONE_LINE = Regex("""^(.+?)\s+Qty\s+(\d+)\s+(\$\s*\d+\.\d{2})$""", RegexOption.IGNORE_CASE)
private val MD_POINTS = Regex("""(?i)\s+1P$""")
private val MD_KEYWORD = Regex("""(?i)^(NO|ADD|EXTRA|LIGHT|REMOVE)\b(.*)$""")
private val MD_PRICED = Regex("""^(.*?)\s+(\$\s*\d+\.\d{2})$""")

private fun parseMcdonalds(rec: Receipt): Order {
    val l = linesOf(rec.body)
    val i = l.indexOfFirst { it.startsWith("Order#") }.takeIf { it >= 0 } ?: throw ParseException("mcdonalds layout")
    val orderNo = l[i].substringAfter("#").trim()
    val whenAt = local("${l[i + 1]} ${l[i + 2]}", MD_TIME)
    val store = l[i + 3] + ", " + l[i + 4]
    val end = l.indexOf("Subtotal").takeIf { it >= 0 } ?: throw ParseException("mcdonalds layout")
    val items = readMcdonaldsItems(l, i, end)
    if (items.isEmpty()) throw ParseException("mcdonalds layout")
    return Order(rec.messageId, "mcdonalds", store, whenAt, timeSource = "receipt", orderNumber = orderNo, items = items)
}

/** Stacked Qty lines and one-line `Name Qty N $price` rows. A category header with neither is not an item. */
private fun readMcdonaldsItems(lines: List<String>, from: Int, end: Int): List<Item> {
    val marks = (from until end).filter { MD_ONE_LINE.matches(lines[it]) || MD_QTY_ONLY.matches(lines[it]) }
    val items = mutableListOf<Item>()
    for ((n, q) in marks.withIndex()) {
        val next = if (n + 1 < marks.size) marks[n + 1] else end
        val modEnd = mcdonaldsModEnd(lines, next)
        val one = MD_ONE_LINE.matchEntire(lines[q])
        if (one != null) {
            val name = mcdonaldsName(one.groupValues[1])
            val qty = one.groupValues[2].toInt()
            val price = parseCents(one.groupValues[3])
            val (mods, extra) = collectMcdonaldsMods(lines.subList((q + 1).coerceAtMost(modEnd), modEnd))
            if (name.isNotBlank()) {
                items += Item(name = name, qty = qty, modifiers = mergeCounts(mods), priceCents = price?.plus(extra))
            }
            continue
        }
        val qty = MD_QTY_ONLY.matchEntire(lines[q])?.groupValues?.get(1)?.toIntOrNull() ?: continue
        var nameAt = q - 1
        if (nameAt >= from && lines[nameAt].equals("1P", ignoreCase = true)) nameAt -= 1
        if (nameAt < from) continue
        val name = mcdonaldsName(lines[nameAt])
        val price = lines.getOrNull(q + 1)?.let { parseCents(it) }
        val modFrom = if (price != null) q + 2 else q + 1
        val sliceEnd = modEnd.coerceAtLeast(modFrom)
        val (mods, extra) = collectMcdonaldsMods(lines.subList(modFrom.coerceAtMost(sliceEnd), sliceEnd))
        if (name.isNotBlank()) {
            items += Item(name = name, qty = qty, modifiers = mergeCounts(mods), priceCents = price?.plus(extra))
        }
    }
    return items
}

private fun mcdonaldsModEnd(lines: List<String>, next: Int): Int {
    if (next >= lines.size) return lines.size
    val line = lines[next]
    if (MD_ONE_LINE.matches(line)) return next
    if (!MD_QTY_ONLY.matches(line)) return next
    var stop = next
    if (stop - 1 >= 0 && lines[stop - 1].equals("1P", ignoreCase = true)) stop -= 1
    if (stop - 1 >= 0) stop -= 1
    return stop
}

private fun mcdonaldsName(raw: String): String =
    Regex("""^\d{3}-\d{3}-\d{4}\s*""").replace(raw.trim(), "").replace(MD_POINTS, "").trim()

/**
 * A priced ADD/EXTRA block, stacked or on one line, is folded into the parent price.
 * `ADD` / `(2)` / `Espresso Shot` / `$1.18` becomes the modifier `ADD (2) Espresso Shot`.
 */
private fun collectMcdonaldsMods(lines: List<String>): Pair<List<Modifier>, Int> {
    val mods = mutableListOf<Modifier>()
    var extra = 0
    var i = 0
    while (i < lines.size) {
        val line = lines[i].trim()
        if (line.isEmpty()) {
            i++
            continue
        }
        val priced = MD_PRICED.matchEntire(line)
        val head = priced?.groupValues?.get(1)?.trim()?.ifEmpty { line } ?: line
        val inline = priced?.let { parseCents(it.groupValues[2]) }
        val kw = MD_KEYWORD.matchEntire(head)
        val childLine = isChildLine(head, inline, 0, 0)
        if (kw != null && kw.groupValues[2].isBlank()) {
            val parts = mutableListOf(head)
            i++
            if (inline != null) {
                extra += inline
            } else {
                while (i < lines.size) {
                    val nxt = lines[i].trim()
                    val cents = if (nxt.startsWith("$")) parseCents(nxt) else null
                    if (cents != null) {
                        extra += cents
                        i++
                        break
                    }
                    if (MD_KEYWORD.matchEntire(nxt) != null || childVerb(nxt) != null) break
                    parts += nxt
                    i++
                }
            }
            mods += mod(parts.joinToString(" "))
            continue
        }
        if (kw != null || childLine) {
            if (inline != null) extra += inline
            mods += mod(head)
            i++
            if (inline == null && i < lines.size && lines[i].trim().startsWith("$")) {
                parseCents(lines[i])?.let { extra += it }
                i++
            }
            continue
        }
        if ("Sauce" in line) {
            if (inline != null) extra += inline
            mods += mod(head)
            i++
            continue
        }
        i++
    }
    return mods to extra
}

private fun parseWendys(rec: Receipt): Order {
    val l = linesOf(rec.body)
    val d = l.indexOf("Date:").takeIf { it >= 0 } ?: throw ParseException("wendys layout")
    val whenAt = local(l[d + 1], WENDYS_TIME)
    val orderNo = l[l.indexOf("Order Number:") + 1]
    val rest = l.indexOf("Wendy's Restaurant #:")
    val store = "Wendy's #" + l[rest + 1] + ", " + l[rest + 3]
    var k = l.indexOf("Order Summary") + 1
    val items = mutableListOf<Item>()
    while (k < l.size && l[k] != "Discount" && l[k] != "Subtotal") {
        if (Regex("""\d+""").matches(l[k])) {
            val qty = l[k].toInt()
            val name = l[k + 1]
            if (k + 2 < l.size && Regex("""\(\$[\d.]+\)""").matches(l[k + 2])) {
                val price = if (k + 3 < l.size) parseCents(l[k + 3]) else null
                items += Item(name = name, qty = qty, priceCents = price)
                k += 4
                continue
            }
            // "1 / Add bcn 3pc / $1.80" has a price and no "($x.xx)" unit line.
            // It stays a modifier of the item above, and its price counts in the item sum.
            val bare = if (k + 2 < l.size) parseCents(l[k + 2]) else null
            if (items.isNotEmpty() && bare != null) {
                val last = items.removeAt(items.lastIndex)
                val base = last.priceCents ?: 0
                items += last.copy(modifiers = last.modifiers + mod(name), priceCents = base + bare)
                k += 3
                continue
            }
            if (items.isNotEmpty()) {
                val last = items.removeAt(items.lastIndex)
                items += last.copy(modifiers = last.modifiers + mod(name))
            }
            k += 3
            continue
        }
        k += 1
    }
    return Order(rec.messageId, "wendys", store, whenAt, timeSource = "receipt", orderNumber = orderNo, items = items)
}

private fun parseChickFilA(rec: Receipt): Order {
    val l = linesOf(rec.body)
    val header = l.firstOrNull { "Order number:" in it } ?: throw ParseException("cfa layout")
    val m = Regex("""(\d{2}/\d{2}/\d{4}) Order number: (\d+)""").find(header) ?: throw ParseException("cfa layout")
    val r = l.indexOf("Restaurant")
    val store = l[r + 1]
    val start = l.indexOfFirst { it.startsWith("Item Name") } + 1
    val items = mutableListOf<Item>()
    var meal: String? = null
    var k = start
    while (k < l.size) {
        val line = l[k]
        if (line.startsWith("Subtotal") || line.startsWith("Discounts") || line.startsWith("Tax") || line.startsWith("Total")) break
        if (k + 1 < l.size && Regex("""\d+ \$[\d.]+""").matches(l[k + 1])) {
            val name = line.replace("Chick-fil-A® ", "")
            meal = if (name.endsWith("Meal")) name else null
            val parts = l[k + 1].split(" ")
            items += Item(name = name, qty = parts[0].toInt(), priceCents = parseCents(parts[1]))
            k += 1
            continue
        }
        if (Regex("""\d+ \$[\d.]+""").matches(line)) {
            k += 1
            continue
        }
        val sm = Regex("""(.+?) (\d+)( \$[\d.]+)?""").matchEntire(line)
        if (sm != null && items.isNotEmpty()) {
            val sub = sm.groupValues[1]
            val qty = sm.groupValues[2].toInt()
            val price = sm.groupValues[3].trim().takeIf { it.isNotEmpty() }?.let { parseCents(it) }
            if (meal != null && !sub.lowercase(Locale.US).startsWith("remove") && !sub.lowercase(Locale.US).startsWith("no ") && !sub.lowercase(Locale.US).startsWith("add")) {
                items += Item(name = sub, qty = qty, parent = meal, priceCents = price)
            } else {
                val last = items.removeAt(items.lastIndex)
                items += last.copy(modifiers = last.modifiers + mod(sub))
            }
        }
        k += 1
    }
    return Order(rec.messageId, "chick_fil_a", store, emailLocal(rec), timeSource = "email_sent_time", orderNumber = m.groupValues[2], items = items)
}

private fun parseBurgerKing(rec: Receipt): Order {
    val l = linesOf(rec.body)
    val a = if ("located at" in l) l.indexOf("located at") else l.indexOfFirst { it.endsWith("located at") }
    if (a < 0) throw ParseException("bk layout")
    val store = l[a + 1].trimEnd('.')
    var k = (a until l.size).first { l[it].startsWith("five!") } + 1
    val items = mutableListOf<Item>()
    while (k < l.size && l[k] != "Subtotal") {
        if (Regex("""\d+""").matches(l[k])) {
            val qty = l[k].toInt()
            var j = k + 1
            val block = mutableListOf<String>()
            while (j < l.size && !PRICE.matches(l[j])) {
                block += l[j]
                j += 1
            }
            val price = if (j < l.size) parseCents(l[j]) else null
            val names = if ("Combo Item" in block) block.drop(block.indexOf("Combo Item") + 1) else block
            if (names.isEmpty()) throw ParseException("bk layout")
            items += Item(name = names[0], qty = qty, modifiers = mergeCounts(names.drop(1).map { mod(it) }), priceCents = price)
            k = j + 1
            continue
        }
        k += 1
    }
    return Order(rec.messageId, "burger_king", store, emailLocal(rec), timeSource = "email_sent_time", orderNumber = null, items = items)
}

private fun sonicExtra(line: String): Int? {
    val match = Regex("""^\+\s*\$(\d+)\.(\d{1,2})$""").matchEntire(line.trim()) ?: return null
    val dollars = match.groupValues[1].toIntOrNull() ?: return null
    val cents = match.groupValues[2].padEnd(2, '0').toIntOrNull() ?: return null
    if (dollars > 100_000) return null
    return dollars * 100 + cents
}

private fun parseSonic(rec: Receipt): Order {
    val l = linesOf(rec.body)
    val p = l.first { it.startsWith("Pickup Date & Time:") }
    val whenAt = local(p.substringAfter(":").trim(), SONIC_TIME)
    val orderNo = l.first { it.startsWith("Order Number:") }.substringAfter("#")
    val store = l[l.indexOf("Selected Location") + 1]
    var k = l.indexOf("Your Order") + 1
    val items = mutableListOf<Item>()
    while (k < l.size && l[k] != "Subtotal") {
        if (Regex("""\d+x""").matches(l[k])) {
            val price = if (k + 2 < l.size) parseCents(l[k + 2]) else null
            items += Item(name = l[k + 1], qty = l[k].dropLast(1).toInt(), priceCents = price)
            k += 3
            continue
        }
        if (l[k].startsWith("•") && items.isNotEmpty()) {
            val last = items.removeAt(items.lastIndex)
            items += last.copy(modifiers = last.modifiers + mod(l[k]))
        }
        if (l[k].startsWith("+") && items.isNotEmpty()) {
            val extra = sonicExtra(l[k])
            if (extra != null) {
                val last = items.removeAt(items.lastIndex)
                val price = last.priceCents
                if (price != null) items += last.copy(priceCents = price + extra) else items += last
            }
        }
        k += 1
    }
    return Order(rec.messageId, "sonic", store, whenAt, timeSource = "receipt", orderNumber = orderNo, items = items)
}

private fun parseStarbucks(rec: Receipt): Order {
    val l = linesOf(rec.body)
    val r = l.indexOfFirst { it.startsWith("Receipt #") }.takeIf { it >= 0 } ?: throw ParseException("starbucks layout")
    val whenAt = local(l[r - 1], STARBUCKS_TIME)
    val items = mutableListOf<Item>()
    var k = r + 1
    while (l[k] != "Discounts" && l[k] != "Subtotal") {
        if (!PRICE.matches(l[k])) {
            val price = if (k + 1 < l.size && PRICE.matches(l[k + 1])) parseCents(l[k + 1]) else null
            items += Item(name = l[k], qty = 1, qtySource = "implicit", priceCents = price)
        }
        k += 1
    }
    val store = (k until l.size - 1).first { j ->
        l[j + 1].firstOrNull()?.isDigit() == true && !PRICE.matches(l[j]) && !l[j].startsWith("[")
    }.let { l[it] }
    return Order(rec.messageId, "starbucks", store, whenAt, timeSource = "receipt", orderNumber = l[r].substringAfter("#"), items = items)
}

private data class MoneyTotals(
    val sub: Int?,
    val tax: Int?,
    val total: Int?,
    val discount: Int,
    val discountKnown: Boolean,
    val discountAfterSub: Int = 0,
    val tip: Int = 0,
    val tipKnown: Boolean = true,
)

private val MONEY_TOKEN = Regex("""^\s*(?:[-+]\s*)?\(?\s*(?:[-+]\s*)?\$\s*(\d+)\.(\d{2})\)?(?:\s+[^\d$][^$]*)?\s*$""")

/** Leading amount on a line, in cents. The sign is ignored. Trailing words are allowed; a second amount is not. */
fun moneyToken(text: String): Int? {
    val match = MONEY_TOKEN.matchEntire(text) ?: return null
    val dollars = match.groupValues[1].toIntOrNull() ?: return null
    if (dollars > 100_000) return null
    return dollars * 100 + match.groupValues[2].toInt()
}

private val TAX_VALUE = Regex("""^\$?\s*\d+(\.\d+)?%?$""")
private val TAX_BLOCK = listOf("tax rate", "base for tax", "tax amount")

private fun labelOf(line: String): String = line.lowercase(Locale.US).trim()

private fun labeledTotals(lines: List<String>): MoneyTotals {
    var sub: Int? = null
    var tax: Int? = null
    var total: Int? = null
    var discount = 0
    var discountAfter = 0
    var discountKnown = true
    var tip = 0
    var tipKnown = true
    var subN = 0
    var taxN = 0
    var totalN = 0
    var subAt = -1
    fun moneyOn(index: Int): Int? {
        val line = lines[index]
        val dollar = line.indexOf('$')
        if (dollar >= 0) {
            var from = dollar
            if (from > 0 && line[from - 1] in "-+(") from -= 1
            moneyToken(line.substring(from))?.let { return it }
        }
        return lines.getOrNull(index + 1)?.let { moneyToken(it) }
    }
    var i = 0
    while (i < lines.size) {
        val low = labelOf(lines[i])
        when {
            low == "subtotal" || low.startsWith("subtotal ") -> {
                sub = moneyOn(i)
                subN += 1
                subAt = i
            }
            low == "discount" || low.startsWith("discount ") || low == "discounts" || low.startsWith("discounts ") -> {
                val amount = moneyOn(i)
                if (amount == null) {
                    if (low != "discounts") discountKnown = false
                } else if (subAt >= 0) {
                    discountAfter += amount
                } else {
                    discount += amount
                }
            }
            low == "tip" || low.startsWith("tip ") || low.startsWith("tip:") ||
                low == "gratuity" || low.startsWith("gratuity ") || low.startsWith("gratuity:") -> {
                val amount = moneyOn(i)
                if (amount != null) {
                    tip += amount
                } else if ('$' in lines[i]) {
                    tipKnown = false
                }
            }
            low == "tax rate" || low == "base for tax" -> {
                var n = 0
                while (i + n < lines.size && labelOf(lines[i + n]) in TAX_BLOCK) n += 1
                val labels = (0 until n).map { labelOf(lines[i + it]) }
                val at = labels.indexOf("tax amount")
                val shaped = i + 2 * n <= lines.size && (0 until n).all { TAX_VALUE.matches(lines[i + n + it]) }
                if (at >= 0 && shaped) {
                    tax = moneyToken(lines[i + n + at])
                    taxN += 1
                    i += 2 * n
                    continue
                }
                taxN += 1
                tax = null
                i += n
                continue
            }
            low == "tax" || low.startsWith("tax ") || low.startsWith("sales tax") || low == "tax amount" -> {
                tax = moneyOn(i)
                taxN += 1
            }
            (low == "total" || ((low.startsWith("total ") || low.startsWith("order total")) && "saving" !in low && "discount" !in low && "payment" !in low)) && !low.startsWith("subtotal") -> {
                total = moneyOn(i)
                totalN += 1
            }
        }
        i += 1
    }
    if (subN != 1) sub = null
    if (taxN != 1) tax = null
    if (totalN != 1) total = null
    return MoneyTotals(sub, tax, total, discount, discountKnown, discountAfter, tip, tipKnown)
}
