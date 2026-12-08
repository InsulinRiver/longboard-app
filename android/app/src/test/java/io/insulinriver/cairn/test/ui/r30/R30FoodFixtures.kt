package io.insulinriver.cairn.test.ui.r30

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

/**
 * Synthetic EXAMPLE mail. Not a real store, order, address, or person.
 * The strings below are the r30 fixtures, pasted verbatim.
 */
val AMAZON_ORDER = """
From: Amazon <orders@amazon.example>
Subject: Your order
EXAMPLE order number 000-1234567-1234567. Total $41.99. This is not a restaurant receipt.
""".trimIndent()

val APPLE_RECEIPT = """
From: Apple <receipt@apple.example>
Subject: Your receipt from Apple
EXAMPLE receipt for an app. Total $0.99. This is not a restaurant receipt.
""".trimIndent()

val BANK_RECEIPT = """
From: Example Bank <alerts@bank.example>
Subject: Receipt for your payment
EXAMPLE payment receipt. Confirmation 999999. Amount $120.00. This is not a restaurant receipt.
""".trimIndent()

val UNKNOWN_PIZZA = """
From: Joe's Pizza <receipts@joespizza.example>
Subject: Thanks for your order
Cheese Pizza Qty 1 $12.00
Garlic Knots Qty 1 $5.00
Subtotal $17.00
Tax $1.36
Total $18.36
""".trimIndent()

data class ExampleMail(val from: String, val subject: String, val body: String)

fun exampleMail(raw: String): ExampleMail {
    val lines = raw.trim().lines()
    val from = lines.first { it.startsWith("From:") }.removePrefix("From:").trim()
    val subject = lines.first { it.startsWith("Subject:") }.removePrefix("Subject:").trim()
    val body = lines.dropWhile { line ->
        line.startsWith("From:") || line.startsWith("Subject:") || line.isBlank()
    }.joinToString("\n")
    return ExampleMail(from, subject, body)
}

/** A read-only Gmail message GET body. Ids are synthetic. */
fun gmailJson(id: String, mail: ExampleMail, internalDateMs: Long): String {
    val data = Base64.getUrlEncoder().withoutPadding().encodeToString(mail.body.toByteArray(Charsets.UTF_8))
    val headers = JSONArray()
        .put(JSONObject().put("name", "From").put("value", mail.from))
        .put(JSONObject().put("name", "Subject").put("value", mail.subject))
    val payload = JSONObject()
        .put("mimeType", "text/plain")
        .put("headers", headers)
        .put("body", JSONObject().put("data", data))
    return JSONObject()
        .put("id", id)
        .put("internalDate", internalDateMs.toString())
        .put("payload", payload)
        .toString()
}
