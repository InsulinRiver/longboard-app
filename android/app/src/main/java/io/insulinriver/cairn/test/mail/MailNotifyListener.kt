package io.insulinriver.cairn.test.mail

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.insulinriver.cairn.test.shadow.setupFrom
import io.insulinriver.cairn.test.store.CredentialStore
import io.insulinriver.cairn.test.store.ShadowBook
import java.time.Instant

/**
 * A Gmail notification is only a wake-up. The package name decides.
 * Mail is still read with the existing read-only sign-in.
 */
class MailNotifyListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val packageName = sbn?.packageName ?: return
        if (!isGmailPackage(packageName)) return
        val setup = setupFrom(ShadowBook(this).setupJson())
        val mailCheckOn = setup.mailCheck != "off"
        val gmailGranted = CredentialStore(this).gmailGranted()
        wakeForPackage(this, packageName, mailCheckOn, gmailGranted, Instant.now(), MailWake.process)
    }
}
