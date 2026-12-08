package io.insulinriver.cairn.test.onboard

/**
 * First-launch steps. Skipping records a choice and does not connect anything.
 * Going back does not clear a connection that already succeeded.
 */
enum class OnboardingStep { Health, Aaps, Gmail, Glasses, Ready }

data class OnboardingBoard(
    val step: OnboardingStep = OnboardingStep.Health,
    val healthSkipped: Boolean = false,
    val aapsSkipped: Boolean = false,
    val gmailSkipped: Boolean = false,
    val glassesSkipped: Boolean = false,
    val aapsChoice: String? = null,
    val nightscoutOpen: Boolean = false,
    val error: String? = null,
    val completed: Boolean = false,
)

data class ConnectionLive(
    val healthOn: Boolean = false,
    val aapsDirect: Boolean = false,
    val nightscoutOn: Boolean = false,
    val gmailOn: Boolean = false,
    val glassesOn: Boolean = false,
) {
    val aapsOn: Boolean get() = aapsDirect || nightscoutOn

    fun isOn(step: OnboardingStep): Boolean = when (step) {
        OnboardingStep.Health -> healthOn
        OnboardingStep.Aaps -> aapsOn
        OnboardingStep.Gmail -> gmailOn
        OnboardingStep.Glasses -> glassesOn
        OnboardingStep.Ready -> false
    }
}

const val CONNECT_ERROR = "Couldn't connect. Try again."

fun OnboardingBoard.skip(): OnboardingBoard = when (step) {
    OnboardingStep.Health -> copy(step = OnboardingStep.Aaps, healthSkipped = true, error = null, nightscoutOpen = false)
    OnboardingStep.Aaps -> copy(step = OnboardingStep.Gmail, aapsSkipped = true, error = null, nightscoutOpen = false)
    OnboardingStep.Gmail -> copy(step = OnboardingStep.Glasses, gmailSkipped = true, error = null)
    OnboardingStep.Glasses -> copy(step = OnboardingStep.Ready, glassesSkipped = true, error = null)
    OnboardingStep.Ready -> this
}

fun OnboardingBoard.succeed(): OnboardingBoard = when (step) {
    OnboardingStep.Health -> copy(step = OnboardingStep.Aaps, error = null)
    OnboardingStep.Aaps -> copy(step = OnboardingStep.Gmail, error = null, nightscoutOpen = false)
    OnboardingStep.Gmail -> copy(step = OnboardingStep.Glasses, error = null)
    OnboardingStep.Glasses -> copy(step = OnboardingStep.Ready, error = null)
    OnboardingStep.Ready -> this
}

fun OnboardingBoard.fail(): OnboardingBoard = copy(error = CONNECT_ERROR)

fun OnboardingBoard.back(live: ConnectionLive = ConnectionLive()): OnboardingBoard {
    val previous = previousOpen(step, live) ?: return this
    return copy(step = previous, error = null, nightscoutOpen = false)
}

/**
 * One step back. An open Nightscout form closes first. The first step has no parent.
 */
fun OnboardingBoard.stepBack(live: ConnectionLive = ConnectionLive()): OnboardingBoard? {
    if (nightscoutOpen) return cancelNightscout()
    if (step == OnboardingStep.Ready) return copy(step = OnboardingStep.Glasses, error = null, nightscoutOpen = false)
    val previous = previousOpen(step, live) ?: return null
    return copy(step = previous, error = null, nightscoutOpen = false)
}

fun OnboardingBoard.chooseDirect(): OnboardingBoard =
    copy(step = OnboardingStep.Gmail, aapsChoice = "direct", aapsSkipped = false, error = null, nightscoutOpen = false)

fun OnboardingBoard.openNightscout(): OnboardingBoard = copy(nightscoutOpen = true, error = null)

fun OnboardingBoard.cancelNightscout(): OnboardingBoard = copy(nightscoutOpen = false, error = null)

fun OnboardingBoard.saveNightscout(ok: Boolean): OnboardingBoard = if (!ok) {
    copy(nightscoutOpen = true, error = CONNECT_ERROR)
} else {
    copy(step = OnboardingStep.Gmail, aapsChoice = "nightscout", aapsSkipped = false, nightscoutOpen = false, error = null)
}

fun OnboardingBoard.finish(): OnboardingBoard = copy(completed = true, error = null)

fun OnboardingBoard.at(step: OnboardingStep): OnboardingBoard = copy(step = step, error = null, nightscoutOpen = false)

fun previousOpen(step: OnboardingStep, live: ConnectionLive): OnboardingStep? {
    val order = listOf(OnboardingStep.Health, OnboardingStep.Aaps, OnboardingStep.Gmail, OnboardingStep.Glasses)
    val index = order.indexOf(step)
    if (index <= 0) return null
    for (i in index - 1 downTo 0) {
        if (!live.isOn(order[i])) return order[i]
    }
    return null
}

fun nextUnconnected(live: ConnectionLive): OnboardingStep? =
    listOf(OnboardingStep.Health, OnboardingStep.Aaps, OnboardingStep.Gmail, OnboardingStep.Glasses)
        .firstOrNull { !live.isOn(it) }

/** Gmail is a hero of its own while it is disconnected, so it is not in this count. */
fun optionalSetupCount(live: ConnectionLive): Int =
    listOf(live.healthOn, live.aapsOn, live.glassesOn).count { !it }

fun optionalSetupLabel(count: Int): String? = when {
    count <= 0 -> null
    count == 1 -> "1 optional item"
    else -> "$count optional items"
}

fun showGmailHero(gmailConnected: Boolean): Boolean = !gmailConnected

fun showCheckMail(gmailConnected: Boolean): Boolean = gmailConnected

fun summaryMark(on: Boolean): String = if (on) "✓ On" else "Later"

fun stepNumber(step: OnboardingStep): Int = when (step) {
    OnboardingStep.Health -> 1
    OnboardingStep.Aaps -> 2
    OnboardingStep.Gmail -> 3
    OnboardingStep.Glasses -> 4
    OnboardingStep.Ready -> 4
}

/**
 * People who already connected Gmail, Nightscout, or on-phone AAPS before this
 * wizard existed should land on Today.
 */
fun alreadyConnected(gmailOn: Boolean, nightscoutOn: Boolean, aapsDirect: Boolean): Boolean =
    gmailOn || nightscoutOn || aapsDirect

/** AAPS counts as connected when the user picked a way to reach it and did not skip. */
fun aapsTabVisible(
    aapsChoice: String?,
    aapsSkipped: Boolean,
    aapsDirectHasData: Boolean,
    nightscoutSaved: Boolean,
    localSendReady: Boolean = false,
): Boolean =
    (aapsChoice == "direct" && !aapsSkipped) ||
        (aapsChoice == "nightscout" && nightscoutSaved) ||
        aapsDirectHasData ||
        localSendReady

fun OnboardingBoard.disconnectAaps(): OnboardingBoard =
    copy(aapsChoice = null, aapsSkipped = true, error = null, nightscoutOpen = false)
