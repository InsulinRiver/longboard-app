package io.insulinriver.cairn.test.accept13

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Synthetic design cases. Flagged inputs fail the checker. The three clean inputs do not. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DesignSelfTest {
    @Test fun cairnIsFlagged() {
        assertTrue(nameFailures(listOf("Cairn")).any { it.startsWith("D1") })
    }

    @Test fun riverAloneIsFlagged() {
        assertTrue(nameFailures(listOf("River")).any { it.contains("River") })
    }

    @Test fun insulinRiverIsNotFlagged() {
        assertTrue(nameFailures(listOf("Longboard by Insulin River")).isEmpty())
    }

    @Test fun notificationWithOneActionIsFlagged() {
        val notice = android.app.Notification()
        notice.actions = arrayOf(android.app.Notification.Action(0, "Open", null))
        notice.color = 0xFF1C1951.toInt()
        assertTrue(notificationFailures(notice, "sample").any { it.contains("1 actions") })
    }

    @Test fun threeClickablesIncludingCopyAreFlagged() {
        val hits = carbSheetFailures(true, listOf("Open AAPS", "Close", "Copy 45 g"), listOf("Copy 45 g", "Carbs from your receipt"), "Opens AAPS. The carbs field is empty.")
        assertTrue(hits.toString(), hits.any { it.startsWith("D4") && (it.contains("clickables") || it.contains("banned")) })
    }

    @Test fun intentWithCarbsExtraIsFlagged() {
        val hits = intentShapeFailures(IntentShape(Intent.ACTION_MAIN, setOf(Intent.CATEGORY_LAUNCHER), extraCount = 1, data = null, componentPackage = "info.nightscout.androidaps"))
        assertTrue(hits.toString(), hits.any { it.contains("extras") })
    }

    @Test fun intentWithDataUriIsFlagged() {
        val hits = intentShapeFailures(IntentShape(Intent.ACTION_MAIN, setOf(Intent.CATEGORY_LAUNCHER), extraCount = 0, data = "cairn://carbs", componentPackage = "info.nightscout.androidaps"))
        assertTrue(hits.toString(), hits.any { it.contains("data") })
    }

    @Test fun foreignIntentIsFlagged() {
        val hits = intentSnippetFailures("Intent(ctx, info.nightscout.androidaps.MainActivity::class.java)")
        assertTrue(hits.toString(), hits.any { it.contains("Intent") })
    }

    @Test fun implicitIntentIsFlagged() {
        val hits = intentSnippetFailures("Intent(Intent.ACTION_VIEW)")
        assertTrue(hits.toString(), hits.any { it.contains("Intent") })
    }

    @Test fun ownIntentWithExtraIsFlagged() {
        val hits = intentSnippetFailures("val i = Intent(ctx, MainActivity::class.java)\ni.putExtra(\"carbs\", 45)")
        assertTrue(hits.toString(), hits.any { it.contains("putExtra") })
    }

    @Test fun ownIntentWithDataIsFlagged() {
        val hits = intentSnippetFailures("Intent(ctx, MainActivity::class.java).setData(uri)")
        assertTrue(hits.toString(), hits.any { it.contains("setData") })
    }

    @Test fun sendBroadcastIsFlagged() {
        val hits = intentSnippetFailures("sendBroadcast(Intent(ctx, MainActivity::class.java))")
        assertTrue(hits.toString(), hits.any { it.contains("sendBroadcast") })
    }

    @Test fun putExtrasIsFlagged() {
        val hits = intentSnippetFailures("Intent(ctx, MainActivity::class.java).putExtras(bundle)")
        assertTrue(hits.toString(), hits.any { it.contains("putExtras") })
    }

    @Test fun setDataAndTypeIsFlagged() {
        val hits = intentSnippetFailures("Intent(ctx, MainActivity::class.java).setDataAndType(uri, type)")
        assertTrue(hits.toString(), hits.any { it.contains("setDataAndType") })
    }

    @Test fun setTypeIsFlagged() {
        val hits = intentSnippetFailures("Intent(ctx, MainActivity::class.java).setType(\"text/plain\")")
        assertTrue(hits.toString(), hits.any { it.contains("setType") })
    }

    @Test fun setActionIsFlagged() {
        val hits = intentSnippetFailures("Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW)")
        assertTrue(hits.toString(), hits.any { it.contains("setAction") })
    }

    @Test fun actionAssignmentIsFlagged() {
        val hits = intentSnippetFailures("intent.action = Intent.ACTION_VIEW")
        assertTrue(hits.toString(), hits.any { it.contains("action assignment") })
    }

    @Test fun setPackageIsFlagged() {
        val hits = intentSnippetFailures("Intent(ctx, MainActivity::class.java).setPackage(\"info.nightscout.androidaps\")")
        assertTrue(hits.toString(), hits.any { it.contains("setPackage") })
    }

    @Test fun setClassNameIsFlagged() {
        val hits = intentSnippetFailures("intent.setClassName(\"info.nightscout.androidaps\", \"Main\")")
        assertTrue(hits.toString(), hits.any { it.contains("setClassName") })
    }

    @Test fun setComponentIsFlagged() {
        val hits = intentSnippetFailures("intent.setComponent(component)")
        assertTrue(hits.toString(), hits.any { it.contains("setComponent") })
    }

    @Test fun aapsStarImportIsFlagged() {
        val hits = intentSnippetFailures("import info.nightscout.androidaps.*")
        assertTrue(hits.toString(), hits.any { it.contains("AAPS import") })
    }

    @Test fun aapsNamedImportIsFlagged() {
        val hits = intentSnippetFailures("import info.nightscout.androidaps.MainActivity")
        assertTrue(hits.toString(), hits.any { it.contains("AAPS import") })
    }

    @Test fun sendOrderedBroadcastIsFlagged() {
        val hits = intentSnippetFailures("sendOrderedBroadcast(intent, null)")
        assertTrue(hits.toString(), hits.any { it.contains("Broadcast") })
    }

    @Test fun parseUriIsFlagged() {
        val hits = intentSnippetFailures("Intent.parseUri(text, 0)")
        assertTrue(hits.toString(), hits.any { it.contains("parseUri") })
    }

    @Test fun launchIntentForPackageIsFlagged() {
        val hits = intentSnippetFailures("packageManager.getLaunchIntentForPackage(\"info.nightscout.androidaps\")")
        assertTrue(hits.toString(), hits.any { it.contains("getLaunchIntentForPackage") })
    }

    @Test fun startActivityOfAnotherIntentIsFlagged() {
        val hits = intentSnippetFailures("startActivity(getLaunchIntentForPackage(\"info.nightscout.androidaps\"))")
        assertTrue(hits.toString(), hits.any { it.contains("startActivity") })
    }

    @Test fun startActivityOfOwnIntentIsNotFlagged() {
        val hits = intentSnippetFailures("startActivity(Intent(ctx, MainActivity::class.java))")
        assertTrue(hits.toString(), hits.isEmpty())
    }

    @Test fun receiptPanelFilePasses() {
        val file = File("src/main/java/io/insulinriver/cairn/test/ui/ReceiptPanel.kt")
        assertTrue(intentSnippetFailures(file.readText()).toString(), intentSnippetFailures(file.readText()).isEmpty())
    }

    @Test fun realUiTreeHasNoIntentFailures() {
        val hits = uiIntentSourceFailures(File("src/main/java/io/insulinriver/cairn/test/ui"))
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    @Test fun componentAssignmentIsFlagged() {
        val hits = intentSnippetFailures("i.component = name")
        assertTrue(hits.toString(), hits.any { it.contains("component assignment") })
    }

    @Test fun dataAssignmentIsFlagged() {
        val hits = intentSnippetFailures("i.data = uri")
        assertTrue(hits.toString(), hits.any { it.contains("data assignment") })
    }

    @Test fun typeAssignmentIsFlagged() {
        val hits = intentSnippetFailures("i.type = \"text/plain\"")
        assertTrue(hits.toString(), hits.any { it.contains("type assignment") })
    }

    @Test fun packageAssignmentIsFlagged() {
        val hits = intentSnippetFailures("i.`package` = \"info.nightscout.androidaps\"")
        assertTrue(hits.toString(), hits.any { it.contains("package assignment") })
    }

    @Test fun componentNameConstructorIsFlagged() {
        val hits = intentSnippetFailures("ComponentName(\"info.nightscout.androidaps\", \"Main\")")
        assertTrue(hits.toString(), hits.any { it.contains("ComponentName") })
    }

    @Test fun stringArrayListExtraIsFlagged() {
        val hits = intentSnippetFailures("i.putStringArrayListExtra(\"carbs\", values)")
        assertTrue(hits.toString(), hits.any { it.contains("putStringArrayListExtra") })
    }

    @Test fun propertyLaunchBypassIsFlagged() {
        val source = """
            val i = Intent(ctx, X::class.java)
            i.component = ComponentName("info.night" + "scout.androidaps", "MainActivity")
            i.putStringArrayListExtra("carbs", arrayListOf("45"))
            launch(i)
        """.trimIndent()
        val hits = intentSnippetFailures(source)
        assertTrue(hits.toString(), hits.any { it.contains("component assignment") })
        assertTrue(hits.toString(), hits.any { it.contains("ComponentName") })
        assertTrue(hits.toString(), hits.any { it.contains("putStringArrayListExtra") })
    }

    @Test fun intentImportAliasIsFlagged() {
        val hits = intentSnippetFailures("import android.content.Intent as Launch")
        assertTrue(hits.toString(), hits.any { it.contains("import alias") })
    }

    @Test fun componentNameImportAliasIsFlagged() {
        val hits = intentSnippetFailures("import android.content.ComponentName as Name")
        assertTrue(hits.toString(), hits.any { it.contains("import alias") })
    }

    @Test fun pendingIntentImportAliasIsFlagged() {
        val hits = intentSnippetFailures("import android.app.PendingIntent as Pending")
        assertTrue(hits.toString(), hits.any { it.contains("import alias") })
    }

    @Test fun uriImportAliasIsFlagged() {
        val hits = intentSnippetFailures("import android.net.Uri as Link")
        assertTrue(hits.toString(), hits.any { it.contains("import alias") })
    }

    @Test fun startActivityForResultIsFlagged() {
        val hits = intentSnippetFailures("startActivityForResult(intent, 1)")
        assertTrue(hits.toString(), hits.any { it.contains("startActivityForResult") })
    }

    @Test fun pendingIntentIsFlagged() {
        val hits = intentSnippetFailures("PendingIntent.getActivity(ctx, 0, intent, 0)")
        assertTrue(hits.toString(), hits.any { it.contains("PendingIntent") })
    }

    @Test fun openUriIsFlagged() {
        val hits = intentSnippetFailures("handler.openUri(uri)")
        assertTrue(hits.toString(), hits.any { it.contains("openUri") })
    }

    @Test fun localUriHandlerIsFlagged() {
        val hits = intentSnippetFailures("val handler = LocalUriHandler.current")
        assertTrue(hits.toString(), hits.any { it.contains("LocalUriHandler") })
    }

    @Test fun actionViewIsFlagged() {
        val hits = intentSnippetFailures("val action = Intent.ACTION_VIEW")
        assertTrue(hits.toString(), hits.any { it.contains("ACTION_VIEW") })
    }

    @Test fun javaNetIsFlagged() {
        val hits = networkSnippetFailures("import java.net.URL")
        assertTrue(hits.toString(), hits.any { it.contains("java.net") })
    }

    @Test fun urlConstructorIsFlagged() {
        val hits = networkSnippetFailures("val page = URL(\"https://example\")")
        assertTrue(hits.toString(), hits.any { it.contains("URL") })
    }

    @Test fun openStreamIsFlagged() {
        val hits = networkSnippetFailures("url.openStream()")
        assertTrue(hits.toString(), hits.any { it.contains("openStream") })
    }

    @Test fun openConnectionIsFlagged() {
        val hits = networkSnippetFailures("url.openConnection()")
        assertTrue(hits.toString(), hits.any { it.contains("openConnection") })
    }

    @Test fun urlReadTextIsFlagged() {
        val hits = networkSnippetFailures("URL(\"https://example\").readText()")
        assertTrue(hits.toString(), hits.any { it.contains("URL.readText") })
    }

    @Test fun httpUrlConnectionIsFlagged() {
        val hits = networkSnippetFailures("val conn = HttpURLConnection()")
        assertTrue(hits.toString(), hits.any { it.contains("HttpURLConnection") })
    }

    @Test fun socketIsFlagged() {
        val hits = networkSnippetFailures("Socket(\"example\", 443)")
        assertTrue(hits.toString(), hits.any { it.contains("Socket") })
    }

    @Test fun okhttpImportIsFlagged() {
        val hits = networkSnippetFailures("import okhttp3.OkHttpClient")
        assertTrue(hits.toString(), hits.any { it.contains("http client import") })
    }

    @Test fun ktorImportIsFlagged() {
        val hits = networkSnippetFailures("import io.ktor.client.HttpClient")
        assertTrue(hits.toString(), hits.any { it.contains("http client import") })
    }

    @Test fun retrofitImportIsFlagged() {
        val hits = networkSnippetFailures("import retrofit2.Retrofit")
        assertTrue(hits.toString(), hits.any { it.contains("http client import") })
    }

    @Test fun httpUriParseIsFlagged() {
        val hits = networkSnippetFailures("Uri.parse(\"https://example\")")
        assertTrue(hits.toString(), hits.any { it.contains("Uri.parse http") })
    }

    @Test fun realUiTreeHasNoNetworkIo() {
        val hits = uiNetworkFailures(File("src/main/java/io/insulinriver/cairn/test/ui"))
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    @Test fun ownCameraIntentIsNotFlagged() {
        val source = """
            import io.insulinriver.cairn.test.read.ReceiptCaptureActivity
            camera.launch(Intent(context, ReceiptCaptureActivity::class.java))
        """.trimIndent()
        assertTrue(intentSnippetFailures(source).toString(), intentSnippetFailures(source).isEmpty())
    }

    @Test fun cleanLauncherIntentIsNotFlagged() {
        val hits = intentShapeFailures(IntentShape(Intent.ACTION_MAIN, setOf(Intent.CATEGORY_LAUNCHER), extraCount = 0, data = null, componentPackage = "info.nightscout.androidaps"))
        assertTrue(hits.toString(), hits.isEmpty())
    }

    @Test fun offPaletteColourIsFlagged() {
        val allowed = paletteRgbs(File("src/test/resources/round13/palette.json"))
        val hits = paletteSourceFailures(listOf(writeTemp("Color(0xFF12113A)\n")), allowed)
        assertTrue(hits.toString(), hits.any { it.contains("12113A") })
    }

    @Test fun bareNumberIsFlaggedAndUnitIsNot() {
        assertTrue(bareNumberFailures("1.2").isNotEmpty())
        assertTrue(bareNumberFailures("1.2 U").isEmpty())
    }

    @Test fun exampleCardWithoutBadgeIsFlagged() {
        assertTrue(exampleBadgeFailures(listOf("Lunch, 45 g carbs"), exampleMode = true, where = "card").isNotEmpty())
    }

    @Test fun taglineIsFlagged() {
        assertTrue(taglineFailures(listOf("Longboard rides the wave.")).isNotEmpty())
    }

    @Test fun filledOpenAapsIsFlagged() {
        assertTrue(openAapsNeutralFailures(fillDeltaE = 40.0, borderInked = true).any { it.contains("fill") })
    }

    @Test fun oversizedIconIsFlagged() {
        assertTrue(iconDiameterFailures(80.0 / 108.0).isNotEmpty())
    }

    @Test fun recolouredForegroundIsFlagged() {
        val actual = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val expected = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        actual.eraseColor(AndroidColor.RED)
        expected.eraseColor(AndroidColor.BLUE)
        val error = meanChannelError(actual, expected)
        assertTrue(error >= 4.0)
        assertFalse(error < 4.0)
    }

    @Test fun accept13DoesNotImportRound12() {
        val dir = File("src/test/java/io/insulinriver/cairn/test/accept13")
        val bad = dir.walkTopDown().filter { it.extension == "kt" }.filter { file ->
            file.readLines().any { it.startsWith("import io.insulinriver.cairn.test.accept.") }
        }.toList()
        assertTrue(bad.joinToString(), bad.isEmpty())
    }

    private fun writeTemp(text: String): File {
        val file = File.createTempFile("palette", ".kt")
        file.writeText(text)
        file.deleteOnExit()
        return file
    }

    @Suppress("unused")
    private val keepColor = Color.Black
}
