package io.insulinriver.cairn.test.ui.r69

import android.graphics.Bitmap
import io.insulinriver.cairn.test.gmail.GmailGetTransport
import io.insulinriver.cairn.test.gmail.GmailMessage
import io.insulinriver.cairn.test.gmail.InlineImage
import io.insulinriver.cairn.test.gmail.LOGO_CACHE_CAP
import io.insulinriver.cairn.test.gmail.LOGO_DOWNLOAD_CAP
import io.insulinriver.cairn.test.gmail.LogoCache
import io.insulinriver.cairn.test.gmail.LogoGetTransport
import io.insulinriver.cairn.test.gmail.fetchAndCacheLogo
import io.insulinriver.cairn.test.gmail.gmailGetForTest
import io.insulinriver.cairn.test.gmail.logoBytesForTest
import io.insulinriver.cairn.test.gmail.logoImageKind
import io.insulinriver.cairn.test.gmail.logoNowMillis
import io.insulinriver.cairn.test.gmail.logoTypeMatches
import io.insulinriver.cairn.test.gmail.pickReceiptLogo
import io.insulinriver.cairn.test.gmail.prepareLogoBytes
import io.insulinriver.cairn.test.gmail.rememberReceiptLogo
import io.insulinriver.cairn.test.gmail.runLogoBackfill
import io.insulinriver.cairn.test.net.GetResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

/** Synthetic HTML only. Logo bytes are a public brand asset or a drawn test mark. No network. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R69ReceiptLogoTest {
    private lateinit var png: ByteArray

    @Before fun mark() {
        val bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        png = stream.toByteArray()
        clearCaches()
    }

    @After fun hooks() {
        logoBytesForTest = null
        gmailGetForTest = null
        logoNowMillis = { System.currentTimeMillis() }
    }

    @Test fun curlyAndStraightApostrophesBothPickTheBrazeHeader() {
        val src = BRAZE
        val curly = "Wendy\u2019s"
        assertEquals(src, pickReceiptLogo(WENDYS, img(src, curly))?.src)
        assertEquals(src, pickReceiptLogo(WENDYS, img(src, "Wendy's"))?.src)
        assertFalse(pickReceiptLogo(WENDYS, img(src, curly))!!.lowConfidence)
    }

    @Test fun wendysFixturePicksOnlyTheHeader() {
        val html = fixture("synthetic-html.html")
        val picked = pickReceiptLogo(WENDYS, html)
        assertNotNull(picked)
        assertEquals("https://cdn.example.test/example-mark.png", picked!!.src)
    }

    @Test fun clicksPixelSocialIconsAndPromoAreSkipped() {
        val pixel = """<img src="https://clicks.wendys.com/open.gif" alt="Wendy's" width="80" height="80">"""
        assertNull(pickReceiptLogo(WENDYS, pixel))
        val tiny = """<img src="https://example.invalid/tracking" alt="" width="1" height="1">"""
        assertNull(pickReceiptLogo(WENDYS, tiny))
        val social = """<img src="https://example.invalid/facebook.png" alt="Facebook" width="24">"""
        assertNull(pickReceiptLogo(WENDYS, social))
        val promo = """<img src="https://example.invalid/promo.jpg" alt="Tell us what ya think for a chance to win $500" width="600">"""
        assertNull(pickReceiptLogo(WENDYS, promo))
    }

    @Test fun cidDataAndHttp() {
        val part = InlineImage("logo-1", "att-1", "image/png")
        val cid = """<img src="cid:logo-1" alt="logo" width="80">"""
        val picked = pickReceiptLogo(MCD, cid, listOf(part))
        assertEquals("cid:logo-1", picked?.src)
        assertEquals("att-1", picked?.attachmentId)
        assertNull(pickReceiptLogo(MCD, cid))
        val data = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)
        val dataHtml = """<img src="$data" alt="logo" width="80">"""
        assertTrue(pickReceiptLogo(MCD, dataHtml)!!.src.startsWith("data:image/png"))
        assertNull(pickReceiptLogo(MCD, """<img src="http://www.mcdonalds.example/logo.png" alt="logo" width="80">"""))
    }

    @Test fun unknownEspCdnWithLogoAltIsKept() {
        val html = """<img src="https://images.brand-cdn.example/a.png" alt="Brand logo" width="160">"""
        val picked = pickReceiptLogo("Cafe <orders@wendys.example>", html)
        assertEquals("https://images.brand-cdn.example/a.png", picked?.src)
    }

    @Test fun numericBusterIsStrippedBeforeTheOriginal() {
        val seen = mutableListOf<String>()
        logoBytesForTest = { url ->
            seen += url
            if ('?' in url) null else png
        }
        val got = LogoGetTransport().get(BRAZE)
        assertEquals(1, seen.size)
        assertFalse(seen.single().contains("?"))
        assertTrue(seen.single().startsWith("https://cdn.example.test/"))
        assertNotNull(got.bytes)
        assertTrue(got.bytes!!.size <= LOGO_CACHE_CAP)
    }

    @Test fun emailAndUidQueriesAreNeverSent() {
        var calls = 0
        logoBytesForTest = { calls += 1; png }
        assertEquals("refused", LogoGetTransport().get("https://cdn.example.test/logo.png?email=person@example.com").problem)
        assertEquals("refused", LogoGetTransport().get("https://cdn.example.test/logo.png?uid=abc").problem)
        assertEquals(0, calls)
    }

    @Test fun strippedUrlIsTriedBeforeAHarmlessQuery() {
        val seen = mutableListOf<String>()
        logoBytesForTest = { url ->
            seen += url
            if ('?' in url) png else null
        }
        val got = LogoGetTransport().get("https://cdn.example.test/logo.png?v=3")
        assertEquals(listOf("https://cdn.example.test/logo.png", "https://cdn.example.test/logo.png?v=3"), seen)
        assertNotNull(got.bytes)
    }

    @Test fun typeAndDimensionLimits() {
        assertEquals("image/png", logoImageKind(png))
        assertNull(logoImageKind("<html></html>".toByteArray()))
        assertTrue(logoTypeMatches("image/jpeg", "image/jpeg"))
        assertTrue(logoTypeMatches("image/jpg", "image/jpeg"))
        assertFalse(logoTypeMatches("image/png", "image/jpeg"))
        assertFalse(logoTypeMatches("text/html", "image/jpeg"))
        assertFalse(logoTypeMatches("image/svg+xml", "image/png"))
        logoBytesForTest = { "<html></html>".toByteArray() }
        assertEquals("not-image", LogoGetTransport().get("https://cdn.example.test/logo.png").problem)
        val huge = ByteArray(LOGO_DOWNLOAD_CAP + 1)
        huge[0] = 0xFF.toByte()
        huge[1] = 0xD8.toByte()
        huge[2] = 0xFF.toByte()
        logoBytesForTest = { huge }
        assertEquals("too-large", LogoGetTransport().get("https://cdn.example.test/logo.jpg").problem)
        val wide = Bitmap.createBitmap(4097, 8, Bitmap.Config.ARGB_8888)
        val stream = ByteArrayOutputStream()
        wide.compress(Bitmap.CompressFormat.PNG, 100, stream)
        assertNull(prepareLogoBytes(stream.toByteArray()))
        val header = tinyJpeg()
        val prepared = prepareLogoBytes(header)
        assertNotNull(prepared)
        assertTrue(prepared!!.size <= LOGO_CACHE_CAP)
        assertTrue(header.size <= 60 * 1024)
    }

    @Test fun chainLogoIsReusedWithNoSecondFetch() {
        val html = img("https://cdn.example.test/assets/logo.png", "Wendy's")
        var calls = 0
        logoBytesForTest = { calls += 1; png }
        val cache = LogoCache.open(RuntimeEnvironment.getApplication())
        fetchAndCacheLogo(cache, "msg-a", WENDYS, html)
        fetchAndCacheLogo(cache, "msg-b", WENDYS, html)
        assertEquals(1, calls)
        assertNotNull(cache.read("msg-b"))
        assertTrue(cache.read("msg-b")!!.isNotEmpty())
    }

    @Test fun rulesVersionClearsBackfillMisses() {
        val app = RuntimeEnvironment.getApplication()
        val cache = LogoCache.open(app)
        cache.rememberMiss("retry-id", LogoCache.BACKFILL_MISS, "backfill")
        assertTrue(cache.hasMiss("retry-id", LogoCache.BACKFILL_MISS))
        File(app.filesDir, "receipt-logos/rules-version").delete()
        val again = LogoCache.open(app)
        assertFalse(again.hasMiss("retry-id", LogoCache.BACKFILL_MISS))
        val gets = runLogoBackfill(again, listOf("retry-id")) { true }
        assertEquals(1, gets)
    }

    @Test fun transportMissExpiresAndRefusedMissStays() {
        val cache = LogoCache.open(RuntimeEnvironment.getApplication())
        var now = 1_700_000_000_000L
        logoNowMillis = { now }
        cache.rememberMiss("flaky", "https://cdn.example.test/a.png", "transport")
        assertTrue(cache.hasMiss("flaky", "https://cdn.example.test/a.png"))
        now += 25L * 60L * 60L * 1000L
        assertFalse(cache.hasMiss("flaky", "https://cdn.example.test/a.png"))
        cache.rememberMiss("nope", "https://cdn.example.test/b.png", "refused")
        now += 25L * 60L * 60L * 1000L
        assertTrue(cache.hasMiss("nope", "https://cdn.example.test/b.png"))
    }

    @Test fun cidUsesTheGmailAttachmentGet() {
        val app = RuntimeEnvironment.getApplication()
        val data = Base64.getUrlEncoder().withoutPadding().encodeToString(png)
        var seen = ""
        gmailGetForTest = { url, token ->
            seen = "$token $url"
            GetResult(200, """{"data":"$data"}""")
        }
        var https = 0
        logoBytesForTest = { https += 1; png }
        val html = """<img src="cid:logo-1" alt="Wendy's logo" width="80">"""
        val message = GmailMessage(
            id = "cid-msg-1",
            from = WENDYS,
            dateUtc = null,
            body = "",
            subject = "",
            html = html,
            inlineParts = listOf(InlineImage("logo-1", "att-1", "image/png")),
        )
        rememberReceiptLogo(app, message, "read-token", GmailGetTransport())
        assertEquals(0, https)
        assertTrue(seen.startsWith("read-token https://"))
        assertTrue(seen.contains("/messages/cid-msg-1/attachments/att-1"))
        val stored = LogoCache.open(app).read("cid-msg-1")
        assertNotNull(stored)
        assertTrue(stored!!.size <= LOGO_CACHE_CAP)
    }

    @Test fun debugPathCachesTheHttpsLogo() {
        val html = fixture("synthetic-html.html")
        var calls = 0
        logoBytesForTest = { url ->
            calls += 1
            if ('?' in url) null else png
        }
        val cache = LogoCache.open(RuntimeEnvironment.getApplication())
        val label = fetchAndCacheLogo(cache, "example-2099-04-01", WENDYS, html)
        assertEquals(1, calls)
        assertTrue(label!!.startsWith("cdn.example.test/"))
        assertFalse(label.contains("?"))
        val stored = cache.read("example-2099-04-01")
        assertNotNull(stored)
        assertTrue(stored!!.size <= LOGO_CACHE_CAP)
    }

    private fun clearCaches() {
        val app = RuntimeEnvironment.getApplication()
        File(app.filesDir, "receipt-logos").deleteRecursively()
        File(app.cacheDir, "receipt-logos").deleteRecursively()
    }

    private fun img(src: String, alt: String) =
        """<html><body><img src="$src" alt="$alt" title="$alt" width="600"></body></html>"""

    private fun fixture(name: String): String = fixtureFile(name).readText()

    private fun fixtureBytes(name: String): ByteArray = fixtureFile(name).readBytes()

    private fun fixtureFile(name: String): File {
        val rel = "src/test/resources/receipts/example-2099-04-01/$name"
        return listOf(File(rel), File("app/$rel"), File(repoRoot(), "android/app/$rel")).first { it.isFile }
    }

    private fun repoRoot(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) {
            dir = dir.parentFile ?: dir
        }
        return dir
    }

    private companion object {
        const val WENDYS = "\"Wendy's Order\" <mywendys@notifications.wendys.com>"
        const val MCD = "orders@mcdonalds.example"
        const val BRAZE = "https://cdn.example.test/example-mark.png?1718988848"

        fun tinyJpeg(): ByteArray {
            val bitmap = Bitmap.createBitmap(40, 16, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.rgb(20, 40, 60))
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, stream)
            return stream.toByteArray()
        }
    }
}
