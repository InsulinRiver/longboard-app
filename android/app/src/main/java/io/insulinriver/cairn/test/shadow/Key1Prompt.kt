package io.insulinriver.cairn.test.shadow

import java.security.MessageDigest

/**
 * Generic line prompt. It names no chain and no menu item.
 * The only permitted model answer is one id from the list, or the word none.
 */
const val KEY1_PROMPT_VERSION = "key1.1"

val KEY1_PROMPT_TEXT = """
Match one receipt line to one listed menu item.
The receipt text may be abbreviated or truncated.
Reply with exactly one id from the list, or the word none.
Prefer none when you are not sure.
Do not add any other word or any number.
""".trimIndent()

/** Opaque ids shown to the model. They are not catalog ids and they carry no chain. */
fun promptIds(candidates: List<MatchCandidate>): List<Pair<String, MatchCandidate>> =
    candidates.mapIndexed { index, candidate -> "c${index + 1}" to candidate }

fun key1Prompt(line: NormalizedLine, candidates: List<MatchCandidate>): String {
    val rows = promptIds(candidates).joinToString("\n") { (id, candidate) ->
        val size = candidate.size?.takeIf { it.isNotBlank() } ?: "-"
        "$id | ${candidate.name} | $size"
    }
    return """
        $KEY1_PROMPT_TEXT
        Line: ${line.words}
        Size: ${line.size ?: "-"}
        Quantity: ${line.qty?.toString() ?: "-"}
        PriceCents: ${line.priceCents?.toString() ?: "-"}
        Items:
        $rows
    """.trimIndent()
}

/**
 * Accepts only `none` or one id that was shown. Anything else, including a number, is invalid.
 * Digits in the answer are never read as data.
 */
/** Hash of prompt version, normalized line words, and sorted candidate ids. A missing key is not a guess. */
fun key1CassetteKey(words: String, candidateIds: List<String>, version: String = KEY1_PROMPT_VERSION): String {
    val raw = "$version|${words.trim()}|${candidateIds.sorted().joinToString(",")}"
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

fun parseKey1Output(raw: String?, shownPromptIds: Set<String>): Pair<Key1Status, String?> {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return Key1Status.INVALID to null
    if (text == "none") return Key1Status.NONE to null
    if (text in shownPromptIds) return Key1Status.CANDIDATE to text
    return Key1Status.INVALID to null
}
