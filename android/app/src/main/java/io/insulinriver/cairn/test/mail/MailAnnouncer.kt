package io.insulinriver.cairn.test.mail

import android.content.Context
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.notify.MealNotifier
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.shadow.gmailReconnectNotice
import io.insulinriver.cairn.test.store.ShadowBook

fun announcePull(context: Context, report: PullReport) {
    if (report.added.isEmpty()) return
    val book = ShadowBook(context)
    for (row in report.added) {
        if (row.shownAs == "ASK") {
            val receipt = ShadowBook.receiptOf(row)
            val looked = receipt?.let { book.look(it) }
            val usual = ShadowBook.usualOf(row)
            if (io.insulinriver.cairn.test.shadow.isUnreadableAsk(cardTitle(row)) || io.insulinriver.cairn.test.shadow.isUnreadableAsk(looked?.question)) {
                MealNotifier.showFound(context, row.id, "Longboard", cardTitle(row))
            } else {
                val notice = io.insulinriver.cairn.test.shadow.cardNotice(cardTitle(row), usual, looked)
                val choices = looked?.choices?.map { it.id to it.label }.orEmpty()
                MealNotifier.show(context, row.id, notice, choices, book.installId())
            }
        } else {
            MealNotifier.showFound(context, row.id, "Longboard", cardTitle(row))
        }
    }
}

/** One quiet notification. Does not open Google's screen and does not clear the Gmail connection. */
fun announceReconnect(context: Context) {
    val book = ShadowBook(context)
    val notice = gmailReconnectNotice()
    MealNotifier.show(context, "gmail-reconnect", notice, notice.actions, book.installId())
}
