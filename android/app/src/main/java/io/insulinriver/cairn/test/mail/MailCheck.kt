package io.insulinriver.cairn.test.mail

import io.insulinriver.cairn.test.gmail.Gmail403Session
import io.insulinriver.cairn.test.gmail.GmailSession
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.UseResult
import io.insulinriver.cairn.test.gmail.classify403

data class MailCheckPlan(
    val report: PullReport?,
    val postReconnectNotice: Boolean,
    val needsReconnect: Boolean,
)

/**
 * One mail check for the screen or the worker.
 * The session never launches Google's consent screen. The worker posts a notice instead.
 */
fun performMailCheck(
    mailOff: Boolean,
    session: GmailSession,
    pull: (String) -> PullReport,
): MailCheckPlan {
    if (mailOff) return MailCheckPlan(null, postReconnectNotice = false, needsReconnect = false)
    val result = session.use(pull) { it.expired }
    return toMailCheckPlan(result)
}

fun performMailCheck(
    mailOff: Boolean,
    session: Gmail403Session,
    pull: (String) -> PullReport,
): MailCheckPlan {
    if (mailOff) return MailCheckPlan(null, postReconnectNotice = false, needsReconnect = false)
    val result = session.use(
        call = pull,
        unauthorized = { it.expired },
        forbidden = { r ->
            classify403(
                http = r.http,
                status = r.remoteStatus.ifBlank { null },
                reason = r.remoteReason.ifBlank { null },
                legacy = r.remoteLegacyReason.ifBlank { null },
            )
        },
    )
    return toMailCheckPlan(result)
}

private fun toMailCheckPlan(result: UseResult<PullReport>): MailCheckPlan = when (result) {
    is UseResult.Ready -> MailCheckPlan(result.value, postReconnectNotice = false, needsReconnect = false)
    is UseResult.NeedsReconnect -> MailCheckPlan(
        report = null,
        postReconnectNotice = result.postNotice,
        needsReconnect = true,
    )
    is UseResult.NotConnected -> MailCheckPlan(null, postReconnectNotice = false, needsReconnect = false)
    is UseResult.Failed -> MailCheckPlan(null, postReconnectNotice = false, needsReconnect = false)
}
