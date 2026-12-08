package io.insulinriver.cairn.test.shadow

import java.time.Instant

/** Synthetic meal used by tests and the example screen. Not an official chain number. */
object ExampleData {
    const val BADGE = "EXAMPLE DATA"
    const val SOURCE = "EXAMPLE fixture, not an official chain value"

    val nutritionJson = """[{"key":"example.sandwich","carbs_g":10,"source":"$SOURCE"}]"""
    val itemCsv = "chain,receipt_name,nutrition_key,role\nwendys,Example Sandwich,example.sandwich,main\n"
    val modCsv = "chain,modifier,class,nutrition_key\n"

    val body = """
        Date:
        10/24/26 6:23 PM
        Order Number:
        100
        Wendy's Restaurant #:
        123
        Store
        Example
        Order Summary
        2
        Example Sandwich
        (${'$'}2.00)
        ${'$'}4.00
        1
        Example Side
        (${'$'}1.00)
        ${'$'}1.00
        Subtotal
        ${'$'}5.00
        Tax
        ${'$'}0.40
        Total
        ${'$'}5.40
    """.trimIndent()

    fun receipt() = Receipt(
        messageId = "example-1",
        from = "receipts@wendys.example",
        dateUtc = "2026-10-24T18:23:00Z",
        body = body,
    )

    fun nutrition() = loadNutrition(nutritionJson)
    fun items() = loadItemMap(itemCsv)
    fun mods() = loadModifierMap(modCsv)

    fun assessed(): Assessed = assess(receipt(), nutrition(), items(), mods())

    val proposedAt: Instant = Instant.parse("2026-10-24T18:24:00Z")
    const val DEVICE = "example-phone"

    fun confirmTwo(): TapOutcome = onTap(
        assessed(),
        "2",
        "example-1",
        proposedAt,
        proposedAt,
        "tap-example-1",
        DEVICE,
        DEVICE,
        emptySet(),
        emptySet(),
    )
}
