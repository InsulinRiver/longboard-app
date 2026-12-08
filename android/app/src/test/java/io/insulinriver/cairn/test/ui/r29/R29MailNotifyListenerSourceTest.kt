package io.insulinriver.cairn.test.ui.r29

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The listener source may name a package. It must not read notification text. */
class R29MailNotifyListenerSourceTest {
    @Test fun listenerReadsPackageNameOnly() {
        val file = File(
            repoRoot(),
            "android/app/src/main/java/io/insulinriver/cairn/test/mail/MailNotifyListener.kt",
        )
        assertTrue(file.path, file.isFile)
        val text = file.readText()
        assertTrue(text.contains("packageName"))
        listOf(
            "extras",
            "tickerText",
            "android.title",
            "getNotification",
            "firebase",
            "users/me/watch",
            "requestMethod = \"POST\"",
            "setDoOutput = true",
        ).forEach { banned ->
            assertFalse(banned, text.contains(banned))
        }
    }
}
