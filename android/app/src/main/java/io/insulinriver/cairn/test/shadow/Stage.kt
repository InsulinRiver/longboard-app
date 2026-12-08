package io.insulinriver.cairn.test.shadow

/**
 * Stage 2 would copy grams to the clipboard after a confirm.
 * This build keeps that control off. A later change turns the flag on.
 */
const val COPY_GRAMS_ENABLED = false

const val SHADOW_LABEL = "Log this in AAPS the way you normally do."

const val NO_OFFICIAL = "No official carb numbers for these items, so Longboard won't give one. If you're entering carbs for this, use your own count in AAPS."

const val ANSWER_ON_PHONE = "Answer on your phone"

const val ERROR_QUESTION = UNREADABLE

const val INCOMPLETE_QUESTION = UNREADABLE

const val CONFIRM_WINDOW_MS = 10L * 60L * 1000L

const val WEEK_MS = 7L * 24L * 60L * 60L * 1000L

const val AUTOTUNE_DOCS = "https://androidaps.readthedocs.io/en/latest/AdvancedOptions/Autotune.html"

/** The clipboard is not touched while the flag is off. */
fun copyGrams(grams: Int, clipboard: (String) -> Unit): Boolean {
    if (!COPY_GRAMS_ENABLED) return false
    if (grams <= 0) return false
    clipboard(grams.toString())
    return true
}

fun copyButtonLabel(grams: Int): String = "Copy $grams g"
