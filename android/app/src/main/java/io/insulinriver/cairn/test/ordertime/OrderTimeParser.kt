package io.insulinriver.cairn.test.ordertime

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class OrderNode(
    val className: String = "",
    val viewId: String = "",
    val text: String = "",
    val contentDescription: String = "",
    val isPassword: Boolean = false,
    val inputType: Int = 0,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val children: List<OrderNode> = emptyList(),
)

data class ParseResult(
    val kind: ParseKind,
    val orderId: String? = null,
    val orderTime: Instant? = null,
    val items: List<OrderItem> = emptyList(),
    val keptTexts: List<String> = emptyList(),
    val label: String? = null,
)

/**
 * Synthetic confirmation trees carry lb_synthetic_confirmation and the word SYNTHETIC.
 * Any other shape fails closed. Password fields and payment screens are not stored.
 */
object OrderTimeParser {
    const val MARKER = "lb_synthetic_confirmation"
    const val ITEM = "lb_synthetic_item"
    const val MODIFIER = "lb_synthetic_modifier"
    const val ORDER_ID = "lb_synthetic_order"
    const val ORDER_TIME = "lb_synthetic_time"
    const val LABEL = "SYNTHETIC"

    private val paymentWords = Regex(
        """\b(cvv|cvc|card number|credit card|debit card|wallet|checkout|payment|pay)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val cardRun = Regex("""(?<!\d)(?:\d[ -]?){13,19}(?!\d)""")
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")

    fun parse(root: OrderNode): ParseResult {
        val flat = ArrayList<OrderNode>()
        walk(root, flat)
        if (flat.any { passwordNode(it) }) return ParseResult(ParseKind.PASSWORD)
        if (flat.any { paymentNode(it) }) return ParseResult(ParseKind.PAYMENT)
        val marker = flat.firstOrNull { it.viewId == MARKER && it.text.contains(LABEL) }
            ?: return ParseResult(ParseKind.UNREADABLE)
        val items = ArrayList<OrderItem>()
        for (node in flat) {
            if (node.viewId != ITEM) continue
            val name = node.text.trim()
            if (name.isEmpty()) continue
            val qty = node.contentDescription.trim().toIntOrNull()?.coerceAtLeast(1) ?: 1
            val mods = node.children.filter { it.viewId == MODIFIER }.map { it.text.trim() }.filter { it.isNotEmpty() }
            items += OrderItem(name, qty, mods)
        }
        if (items.isEmpty()) return ParseResult(ParseKind.UNREADABLE)
        val orderId = flat.firstOrNull { it.viewId == ORDER_ID }?.text?.trim()?.takeIf { it.isNotEmpty() }
        val whenText = flat.firstOrNull { it.viewId == ORDER_TIME }?.text?.trim()
        val whenAt = whenText?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val kept = items.map { it.name } + listOfNotNull(orderId)
        return ParseResult(ParseKind.CONFIRMATION, orderId, whenAt, items, kept, marker.text)
    }

    fun passwordNode(node: OrderNode): Boolean = node.isPassword || passwordVariation(node.inputType)

    fun passwordVariation(inputType: Int): Boolean {
        val variation = inputType and 0x00000FF0
        return variation == 0x00000080 || variation == 0x00000090 || variation == 0x000000E0 || variation == 0x00000010
    }

    fun paymentNode(node: OrderNode): Boolean {
        val text = "${node.text} ${node.contentDescription}"
        return paymentWords.containsMatchIn(text) || cardRun.containsMatchIn(text)
    }

    fun redact(node: OrderNode): OrderNode {
        val hidden = passwordNode(node) || paymentNode(node)
        val text = if (hidden) "[redacted]" else redactText(node.text)
        val description = if (hidden) "" else redactText(node.contentDescription)
        return node.copy(text = text, contentDescription = description, children = node.children.map { redact(it) })
    }

    fun redactText(raw: String): String {
        val cards = cardRun.replace(raw, "[redacted-number]")
        return email.replace(cards, "[redacted-email]")
    }

    private fun walk(node: OrderNode, into: MutableList<OrderNode>) {
        into += node
        node.children.forEach { walk(it, into) }
    }
}

object OrderTimeCapture {
    fun document(
        packageName: String,
        activity: String,
        eventType: String,
        at: Instant,
        tree: OrderNode,
    ): String {
        val root = JSONObject()
        root.put("label", "CAPTURED")
        root.put("package", packageName)
        root.put("activity", activity)
        root.put("eventType", eventType)
        root.put("timestamp", at.toString())
        root.put("tree", nodeJson(OrderTimeParser.redact(tree)))
        return root.toString()
    }

    /**
     * Writes only when capture is enabled. The directory is app-private storage
     * supplied by the caller. This function has no upload path.
     */
    fun write(dir: java.io.File, enabled: Boolean, body: String, at: Instant): java.io.File? {
        if (!enabled) return null
        dir.mkdirs()
        val file = java.io.File(dir, "CAPTURED-${at.toEpochMilli()}.json")
        file.writeText(body)
        return file
    }

    private fun nodeJson(node: OrderNode): JSONObject {
        val obj = JSONObject()
        obj.put("className", node.className)
        obj.put("viewId", node.viewId)
        obj.put("text", node.text)
        obj.put("contentDescription", node.contentDescription)
        obj.put("isPassword", node.isPassword)
        obj.put("clickable", node.clickable)
        obj.put("editable", node.editable)
        val children = JSONArray()
        node.children.forEach { children.put(nodeJson(it)) }
        obj.put("children", children)
        return obj
    }
}
