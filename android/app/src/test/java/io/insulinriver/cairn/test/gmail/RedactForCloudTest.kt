package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.read.redactForCloud
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactForCloudTest {
    @Test fun redactsAllPiiClassesAndKeepsItemLines() {
        val raw = """
            Customer: Jamie Example
            Email: jamie@example.com
            Phone: (208) 555-1234
            123 Main St Boise ID
            Order #987654321
            Receipt: https://orders.wendys.com/view?token=secret123
            Visa 4111 1111 1111 1111
            2 Spicy Chicken Sandwich 11.98
        """.trimIndent()
        val redacted = redactForCloud(raw)
        assertFalse(redacted.contains("Jamie Example"))
        assertFalse(redacted.contains("jamie@example.com"))
        assertFalse(redacted.contains("555-1234"))
        assertFalse(redacted.contains("123 Main St"))
        assertFalse(redacted.contains("987654321"))
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("4111"))
        assertTrue(redacted.contains("2 Spicy Chicken Sandwich 11.98"))
    }

    @Test fun dearShipCityZipAndBarePhoneStayRedactedWithoutEatingMenuLines() {
        val raw = """
            Dear Jamie Example
            Delivered to Jamie Example
            Ship to 123 Main St
            Deliver to 9 Oak Ave
            Boise, ID 83702
            Call 2085551234
            Order Spicy Chicken Sandwich
            Order #987654321
        """.trimIndent()
        val redacted = redactForCloud(raw)
        assertFalse(redacted.contains("Jamie Example"))
        assertFalse(redacted.contains("123 Main"))
        assertFalse(redacted.contains("9 Oak"))
        assertFalse(redacted.contains("83702"))
        assertFalse(redacted.contains("2085551234"))
        assertFalse(redacted.contains("987654321"))
        assertTrue(redacted.contains("Spicy Chicken Sandwich"))
        assertTrue(redacted.contains("Dear [name]"))
        assertTrue(redacted.contains("Delivered to [name]"))
    }

    @Test fun thanksForYourOrderAndDeliveredToColonMaskTheName() {
        val raw = """
            Thanks for your order, Jamie Example!
            Delivered to: Jamie Example
            Order Spicy Chicken Sandwich
        """.trimIndent()
        val redacted = redactForCloud(raw)
        assertFalse(redacted.contains("Jamie Example"))
        assertTrue(redacted.contains("Thanks for your order, [name]"))
        assertTrue(redacted.contains("Delivered to: [name]"))
        assertTrue(redacted.contains("Spicy Chicken Sandwich"))
    }

    @Test fun geminiCloudBackendRedactsBeforeTransportAndSkipsWhenNoKey() {
        var sentBody: String? = null
        var calls = 0
        val backend = GeminiCloudBackend(
            apiKey = { "test-key" },
            transport = { _, _, body ->
                calls += 1
                sentBody = body
                """{"candidates":[{"content":{"parts":[{"text":"{\"merchant\":\"Wendy's\",\"items\":[],\"overallConfidence\":0.9}"}]}}]}"""
            },
        )
        backend.parse("Customer: Jamie Example\njamie@example.com\nVisa 4111 1111 1111 1111\n2 Spicy Chicken Sandwich 11.98")
        assertEquals(1, calls)
        assertFalse(sentBody.orEmpty().contains("@"))
        assertFalse(sentBody.orEmpty().contains("4111"))
        assertTrue(sentBody.orEmpty().contains("2 Spicy Chicken Sandwich 11.98"))

        var noKeyCalls = 0
        val noKey = GeminiCloudBackend(apiKey = { null }, transport = { _, _, _ -> noKeyCalls += 1; null })
        noKey.parse("2 Spicy Chicken Sandwich 11.98")
        assertEquals(0, noKeyCalls)
    }

    private fun assertEquals(expected: Int, actual: Int) {
        org.junit.Assert.assertEquals(expected, actual)
    }
}
