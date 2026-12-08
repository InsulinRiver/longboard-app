package io.insulinriver.cairn.test.ordertime

/** Approved screen copy. System screens use these strings; nothing here is a dose. */
object OrderTimeCopy {
    const val DISCLOSURE_TITLE = "Read food orders"
    const val PURPOSE = "Reads what you order to estimate carbs."
    const val ONLY_APPS = "Only the food apps you pick."
    const val ON_PHONE = "Stays on this phone."
    const val NO_PAYMENT = "No payment info."
    const val NEVER_TAPS = "Never taps or types for you."
    const val NOT_IN_AAPS = "In AAPS or anywhere else."
    const val NEVER_DOSES = "Longboard never doses."
    const val TURN_ON = "Turn on"
    const val NOT_NOW = "Not now"
    const val DONE = "Done"

    const val SKETCH_LABEL = "Sketch of Android settings. Not the real screen."
    const val ACCESSIBILITY = "Accessibility"
    const val SEARCH_CUE = "Longboard"
    const val FIND_LONGBOARD = "Find Longboard. Turn it on."

    const val ITS_ON = "It's on."
    const val CAN_READ = "Longboard can read the order when you buy food."
    const val TURN_OFF_LATER = "To turn it off later"
    const val SETTINGS = "Settings"

    const val ITS_OFF = "It's off."
    const val CANNOT_READ = "Longboard cannot read food orders."

    const val FOOD_APPS = "Food apps"
    const val ONLY_ON = "Only the apps you turn on are read."

    const val ASK_LATER = "We'll ask the grams when you eat."
    const val EATING_NOW = "Eating now"
    const val HOW_MANY = "How many were yours?"
    const val NONE = "None"
    const val ABOUT = "About"
    const val CARBS = "carbs"
    const val WILL_NOT_SEND = "Longboard will not send this for you."
    const val LOOKS_RIGHT = "Looks right"
    const val FIX_IT = "Fix it"
    const val NO_OFFICIAL = "No official number"
    const val NO_OFFICIAL_DETAIL = "No number from the official catalog."
    const val NOT_MINE = "Not mine"
    const val SWAP = "Swap"

    const val QUIET_TITLE = "Couldn't read this order"
    const val QUIET_TEXT = "I'll catch the receipt."

    const val CANCEL_ALERT =
        "Carbs may have been logged, and this order was cancelled or changed. Check your own plan and your care team."
    const val STALE_CGM = "The glucose reading looks stale or faulted. Nothing was entered."
    const val CLOCK_FUTURE = "This order time is ahead of the phone clock. Nothing was entered."
    const val CLOCK_PAST = "This order time is far behind the phone clock. Nothing was entered."
    const val CLOCK_ZONE = "The order time zone does not match this phone. Nothing was entered."
    const val SAVED_HERE = "Saved on this phone."

    fun headsUpTitle(displayName: String): String = "$displayName order"

    fun headsUpText(items: List<OrderItem>): String =
        items.joinToString(", ") { item ->
            if (item.qty > 1) "${item.name} × ${item.qty}" else item.name
        }

    fun wereYours(count: Int): String = "$count were yours."

    fun provenance(displayName: String): String = "From $displayName nutrition info"

    fun menuLine(displayName: String): String = "From $displayName menu"

    fun disclosureLines(): List<String> = listOf(
        DISCLOSURE_TITLE,
        PURPOSE,
        ONLY_APPS,
        ON_PHONE,
        NO_PAYMENT,
        NEVER_TAPS,
        NOT_IN_AAPS,
        NEVER_DOSES,
        TURN_ON,
        NOT_NOW,
    )
}
