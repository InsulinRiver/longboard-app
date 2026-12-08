package io.insulinriver.cairn.test.ui.theme

import android.app.Notification
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.shadow.AAPS_FAILED_ACTIONS
import io.insulinriver.cairn.test.shadow.Notice
import io.insulinriver.cairn.test.shadow.OPEN_AAPS_ACTIONS

/** Presentation for a posted notice. Display only. */
object LongboardNotificationLook {
    fun isCarbCard(notice: Notice): Boolean =
        notice.actions == OPEN_AAPS_ACTIONS || notice.actions == AAPS_FAILED_ACTIONS

    fun smallIcon(): Int = R.drawable.lb_notify

    fun title(value: String): String = value.replace(Regex("""\bCairn\b"""), "Longboard")

    fun text(value: String): String = value.replace(Regex("""\bCairn\b"""), "Longboard")

    fun style(value: String): Notification.Style = Notification.BigTextStyle().bigText(text(value))
}
