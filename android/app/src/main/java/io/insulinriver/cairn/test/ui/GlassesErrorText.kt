package io.insulinriver.cairn.test.ui

fun redactGlassesError(error: Throwable): String {
    val name = error.javaClass.simpleName.ifBlank { "Error" }
    val message = (error.message ?: "")
        .replace(Regex("https?://\\S+"), "")
        .replace(Regex("\\blocalhost(?:[:/]\\S*)?"), "")
        .replace(Regex("\\b(?:[A-Za-z0-9-]+\\.)+[A-Za-z]{2,}(?:[:/]\\S*)?"), "")
        .replace(Regex("[?]\\S+"), "")
        .replace(Regex("\\b[A-Za-z0-9_]+=\\S+"), "")
        .replace(Regex("\\b[0-9a-fA-F]{16,}\\b"), "")
        .replace(Regex("[A-Za-z0-9_]{1,32}-[0-9a-fA-F]{8,}"), "")
        .replace(Regex("[0-9]+(?:[.][0-9]+)?"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(80)
    return if (message.isEmpty()) name else "$name $message"
}
