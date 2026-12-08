package io.insulinriver.cairn.test

/** FAKE test meals only. No real nutrition data; nothing here is real. */
data class Sample(
    val id: String,
    val notifId: Int,
    val title: String,
    val text: String,
    val actions: List<String>,
)

object Samples {
    val count = Sample(
        "count", 101,
        "TEST: Two Spicy Chicken sandwiches",
        "Fake example order. How many were yours?",
        listOf("1", "2"),
    )
    val owner = Sample(
        "owner", 102,
        "TEST: Burrito bowl + chips",
        "Fake example order. Whose was it?",
        listOf("Mine", "Hers", "Split"),
    )
    val info = Sample(
        "info", 103,
        "TEST: Logged as yours",
        "Fake example: turkey sandwich logged as yours. Tap only if wrong.",
        listOf("Not mine"),
    )
    val all = listOf(count, owner, info)
    fun byId(id: String?): Sample? = all.firstOrNull { it.id == id }
}
