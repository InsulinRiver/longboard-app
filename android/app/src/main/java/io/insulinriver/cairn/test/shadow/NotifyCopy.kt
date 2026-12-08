package io.insulinriver.cairn.test.shadow

data class Notice(
    val title: String,
    val text: String,
    val quiet: Boolean,
    val usual: Boolean,
    val actions: List<Pair<String, String>>,
)

val YES_NO_ACTIONS = listOf("yes" to "Yes", "no" to "No")
val WEEKLY_ACTIONS = listOf("review" to "Review", "later" to "Later")
val OPEN_AAPS_ACTIONS = listOf("open_aaps" to "Open AAPS", "later" to "Later")
val AAPS_FAILED_ACTIONS = listOf("open_aaps" to "Try again", "later" to "Later")
val GMAIL_LOST_ACTIONS = listOf("reconnect" to "Reconnect", "later" to "Later")

/** Buttons a decision notice must show. Empty caller lists fall back to Yes / No. */
fun requiredActions(choices: List<Pair<String, String>>): List<Pair<String, String>> =
    choices.ifEmpty { YES_NO_ACTIONS }

/**
 * One quiet notice per question. The words match the in-app question.
 * A usual meal with no receipt still shows the question, then the quieter line.
 * Android shows at most three actions. A longer list opens the app so no choice is hidden.
 */
fun mealNotice(
    title: String,
    question: String,
    usualName: String?,
    order: Order? = null,
    source: String = "email",
    countItem: String? = null,
    mixed: Boolean = false,
): Notice {
    val block = if (order != null && order.items.isNotEmpty()) {
        questionBlock(order, source, countItem, mixed)
    } else {
        question.trim()
    }
    val text = if (usualName != null) {
        if (block.isBlank()) quietUsualText(usualName) else block + "\n" + quietUsualText(usualName)
    } else {
        block + "\n" + ANSWER_ON_PHONE
    }
    val actions = if (usualName != null && (order == null || order.items.isEmpty())) {
        listOf("open" to "Open")
    } else {
        YES_NO_ACTIONS
    }
    return Notice(title, text, quiet = true, usual = usualName != null, actions = actions)
}

fun cardNotice(question: String, usualName: String?, looked: Assessed?): Notice {
    val countItem = if (looked?.rule == "multiple_of_one_main") looked.engine?.mainName else null
    val mixed = looked?.rule == "mixed_mains"
    return mealNotice("Longboard", question, usualName, looked?.order, "email", countItem, mixed)
}

fun isUnreadableAsk(question: String?): Boolean = question == UNREADABLE

/** Null means the notification opens the app and shows no action buttons. */
fun noticeButtons(choices: List<Pair<String, String>>): List<Pair<String, String>>? {
    if (choices.size > 3) return null
    return requiredActions(choices)
}

fun weeklyNotice(): Notice = Notice(
    title = "Weekly settings",
    text = "The weekly settings card is ready.",
    quiet = true,
    usual = false,
    actions = WEEKLY_ACTIONS,
)

fun openAapsNotice(grams: Int, source: String?, showTotal: Boolean = true, breakdown: String = ""): Notice {
    val cited = if (!showTotal || source.isNullOrBlank()) "" else " · $source"
    val lines = if (breakdown.isBlank()) "" else breakdown.replace("\n", ", ")
    val lead = if (showTotal && lines.isNotBlank()) "$lines. $grams g$cited. " else if (showTotal) "$grams g$cited. " else if (lines.isNotBlank()) "$lines. " else ""
    return Notice(
        title = "Longboard",
        text = "${lead}Open AAPS to log them.",
        quiet = true,
        usual = false,
        actions = OPEN_AAPS_ACTIONS,
    )
}

fun aapsFailedNotice(): Notice = Notice(
    title = "Longboard",
    text = "Couldn't open AAPS. Pick the app in Settings.",
    quiet = true,
    usual = false,
    actions = AAPS_FAILED_ACTIONS,
)

/** One quiet notice when a mail check needs the user to connect Gmail again. The worker does not open a screen. */
fun gmailReconnectNotice(): Notice = Notice(
    title = "Longboard",
    text = "Tap to reconnect Gmail.",
    quiet = true,
    usual = false,
    actions = GMAIL_LOST_ACTIONS,
)

fun gmailLostNotice(): Notice = gmailReconnectNotice()

sealed class AfterTap {
    /** Status or a finished answer. Drop the notice; the Why / Today row already has the text. */
    object Dismiss : AfterTap()

    /** Still needs a decision. Update the same notification card, with buttons. */
    data class Ask(val notice: Notice, val choices: List<Pair<String, String>>) : AfterTap()
}

/**
 * What to do with the notification after a meal-question tap.
 * A confirmed meal still needs "Open AAPS"; everything else is status and is dismissed.
 */
fun afterNotificationTap(outcome: TapOutcome, aapsAvailable: Boolean): AfterTap {
    if (outcome.reason == "count_yourself") {
        return AfterTap.Ask(Notice("Longboard", outcome.text, true, false, OPEN_AAPS_ACTIONS), OPEN_AAPS_ACTIONS)
    }
    if (outcome.reason == "ask_count") {
        val count = Regex("""How many of the (\d+) """).find(outcome.text)?.groupValues?.get(1)?.toIntOrNull()
        val choices = if (count == null) YES_NO_ACTIONS else (1..count).map { it.toString() to it.toString() } + ("none" to "None")
        return AfterTap.Ask(Notice("Longboard", outcome.text, true, false, choices), choices)
    }
    if (outcome.reason == "ask_side") {
        val count = outcome.followUpCount.takeIf { it > 0 }
            ?: Regex("""×(\d+)""").find(outcome.text)?.groupValues?.get(1)?.toIntOrNull()
        val choices = if (count == null) YES_NO_ACTIONS else (0..count).map { it.toString() to it.toString() }
        val shown = noticeButtons(choices) ?: emptyList()
        return AfterTap.Ask(Notice("Longboard", outcome.text, true, false, shown), choices)
    }
    if (outcome.reason == "no_total" || !outcome.allOfficial && outcome.reason != "ask_count" && outcome.reason != "ask_side" && outcome.grams != null) {
        val text = if (outcome.text.contains("No total yet")) outcome.text else "No total yet. Open AAPS to log them."
        return AfterTap.Ask(Notice("Longboard", text, true, false, OPEN_AAPS_ACTIONS), OPEN_AAPS_ACTIONS)
    }
    if (!outcome.openAaps || outcome.grams == null || !outcome.allOfficial) return AfterTap.Dismiss
    return if (aapsAvailable) {
        AfterTap.Ask(openAapsNotice(outcome.grams, outcome.source, true, outcome.breakdown), OPEN_AAPS_ACTIONS)
    } else {
        AfterTap.Ask(aapsFailedNotice(), AAPS_FAILED_ACTIONS)
    }
}
