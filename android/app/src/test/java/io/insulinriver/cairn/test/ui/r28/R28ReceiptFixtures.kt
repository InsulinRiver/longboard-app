package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.shadow.Receipt

/** Synthetic EXAMPLE receipts. Not a real store, order, or address. */
const val R28_DATE_UTC = "2026-10-24T18:23:00Z"

const val FROM_MCDONALDS = "orders@mcdonalds.example"
const val FROM_SONIC = "orders@sonicdrivein.example"
const val FROM_CHICK_FIL_A = "orders@chick-fil-a.example"
const val FROM_BURGER_KING = "orders@burgerking.example"
const val FROM_STARBUCKS = "orders@starbucks.example"
const val FROM_OTHER = "orders@other.example"

val MCD_TAXBLOCK = """
    EXAMPLE Burger Co.
    Thank you for your order
    Hi EXAMPLE,
    Dine-In# EX41-AAAA
    Order# EX41
    04/27/2026
    12:33:25 PM
    Example-Store
    100 EXAMPLE RD
    Exampleville, ID 83700
    US
    555-555-0100 Example Burger
    Qty 1
    ${'$'}2.50
    NO Onion
    10 pc. Example Nuggets
    Qty 1
    ${'$'}4.89
    Example Dipping Sauce
    Subtotal
    ${'$'}7.39
    Tax Rate
    Base for Tax
    Tax Amount
    6.0
    7.39
    ${'$'}0.44
    Total
    ${'$'}7.83
    04/27/2026 12:33:29 PM
""".trimIndent()

val SONIC_DISCOUNT = """
    Receipt For Order #EX000001
    Hi EXAMPLE,
    Thanks for placing an order at EXAMPLE DRIVE-IN.
    Pickup Date & Time: 06/11/2026 at 4:49 PM
    Order Number: #EX000001
    VIEW YOUR ORDER
    Selected Location
    EXAMPLETOWN, ID (EXAMPLE BLVD.)
    Exampletown, ID, 83700
    555-555-0100
    Your Order
    1x
    Example Cherry Limeade
    ${'$'}3.59
    1x
    Example Triple Smasher
    ${'$'}7.79
    • Remove Onions
    • Add Regular Bacon
    + ${'$'}1.0
    Subtotal
    ${'$'}12.38
    Discounts Applied
    -${'$'}1.80
    Tax
    ${'$'}0.63
    Total
    ${'$'}11.21
    Terms of Use | Privacy Statement
""".trimIndent()

val CFA_MEAL_DISCOUNT = """
    Example Chicken 96 Thanks for allowing us to serve you.
    Order Summary
    EXAMPLE
    08/31/2026 Order number: 330000001
    Restaurant
    Example Store #00001
    100 EXAMPLE RD
    Exampletown, ID 83700
    (555) 555-0100
    Item Name Quantity Qty Price
    Example Chicken Sandwich
    1 ${'$'}5.59
    Remove Pickles 1
    Example Waffle Sandwich
    1 ${'$'}8.59
    Example Syrup 1
    Small Mac & Cheese
    1 ${'$'}3.39
    Discounts (${'$'}5.59)
    Subtotal ${'$'}11.98
    Tax ${'$'}0.72
    Total ${'$'}12.70
""".trimIndent()

val CFA_MEAL_CHILDREN = """
    Example Chicken 96 Thanks for allowing us to serve you.
    Order Summary
    EXAMPLE
    08/14/2026 Order number: 330000002
    Restaurant
    Example Store #00002
    100 EXAMPLE RD
    Exampletown, ID 83700
    (555) 555-0100
    Item Name Quantity Qty Price
    Example Chicken Sandwich Meal
    1 ${'$'}9.69
    Example Chicken Sandwich 1
    Remove Pickles 1
    Medium Mac & Cheese 1 ${'$'}1.66
    Medium Diet Cola 1
    Subtotal ${'$'}11.35
    Tax ${'$'}0.68
    Total ${'$'}12.03
""".trimIndent()

val BK_TOTAL_TRAILING = """
    Thanks for ordering from EXAMPLE KING!
    Your order will be
    ready to be picked up at EXAMPLE KING located at
    100 EXAMPLE RD. EXAMPLETOWN , Idaho 83700 , 5555550100.
    You earned
    78 Crowns on this order. High
    five!
    1
    Example Double Cheeseburger
    No Pickle
    ${'$'}4.89
    1
    Small Example Fries
    ${'$'}2.99
    Subtotal
    ${'$'}7.88
    Tax
    ${'$'}0.47
    Total
    ${'$'}8.35 Card ending in 0000
""".trimIndent()

val STARBUCKS_EMPTY_DISCOUNTS = """
    EXAMPLE
    Total: ${'$'}5.60
    Jun 9, 2026, 10:15 AM
    Receipt #00000001
    Example Iced Latte
    ${'$'}5.25
    Discounts
    Subtotal
    ${'$'}5.25
    Tax
    ${'$'}0.35
    Total
    ${'$'}5.60
    Visa
    EXAMPLE COFFEE STORE
    100 EXAMPLE ST
""".trimIndent()

val GENERIC_INLINE = """
    Thank you for your order
    EXAMPLE merchant receipt. Not a real store.
    Example Sandwich   Qty 1   ${'$'}4.95
    Example Fries  Qty 2  ${'$'}4.70
    Subtotal ${'$'}9.65
    Discounts (${'$'}1.00)
    Tax Amount ${'$'}0.52
    Total ${'$'}9.17
""".trimIndent()

fun mcdWithSavings(): String = MCD_TAXBLOCK.replace(
    "\$7.83\n04/27/2026 12:33:29 PM",
    "\$7.83\nTotal Savings \$1.00\n04/27/2026 12:33:29 PM",
)

fun mcdTaxOffByOne(): String = MCD_TAXBLOCK.replace("\$0.44", "\$0.45")

fun mcdTaxMissingValue(): String = MCD_TAXBLOCK.replace("\$0.44\n", "")

fun mcdTwoTaxBlocks(): String = MCD_TAXBLOCK.replace(
    "\$0.44\nTotal",
    "\$0.44\nTax Rate\nBase for Tax\nTax Amount\n6.0\n7.39\n\$0.44\nTotal",
)

fun mcdDeliveryFee(): String = MCD_TAXBLOCK
    .replace("Tax Rate\n", "Delivery Fee\n\$3.00\nTax Rate\n")
    .replace("\$7.83", "\$10.83")

fun sonicDiscountTwoDigit(): String = SONIC_DISCOUNT.replace("+ \$1.0\n", "+ \$1.00\n")

fun sonicDiscountNoModPrice(): String = SONIC_DISCOUNT.replace("\n+ \$1.0\n", "\n")

fun bkTotalTwoAmounts(): String = BK_TOTAL_TRAILING.replace("Card ending in 0000", "and \$2.00 tip")

fun r28Receipt(id: String, from: String, body: String, dateUtc: String = R28_DATE_UTC): Receipt =
    Receipt(messageId = id, from = from, dateUtc = dateUtc, body = body)
