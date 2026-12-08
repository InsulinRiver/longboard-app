package io.insulinriver.cairn.test.glasses

interface SessionPorts {
    fun nowMillis(): Long
    fun speak(text: String)
    fun sendCard(png: ByteArray)
    fun clear()
    fun removeDisplay()
    fun stopSession()
    fun sendSuccess()
    fun sendFailure()
    fun schedule(delayMs: Long, task: Runnable)
    fun origin(): String
    fun token(): String
    fun unitIsMgdl(): Boolean
    fun rangeLow(): Double
    fun rangeHigh(): Double
    fun tieDyeEnabled(): Boolean
    fun readUnits(): Boolean
}
