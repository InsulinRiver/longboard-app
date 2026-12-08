package io.insulinriver.cairn.test.ui.r49

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.shadow.schemaHasNoSecretColumn
import io.insulinriver.cairn.test.store.DecisionDatabase
import io.insulinriver.cairn.test.store.SAVED_MEAL_HINT
import io.insulinriver.cairn.test.store.SavedMealPhotos
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.store.eraseCairn
import io.insulinriver.cairn.test.store.formatSavedWhen
import io.insulinriver.cairn.test.store.parseCarbCount
import io.insulinriver.cairn.test.store.typedCarbCount
import io.insulinriver.cairn.test.ui.SaveMealScreen
import io.insulinriver.cairn.test.ui.SavedMealDetail
import io.insulinriver.cairn.test.ui.UsualScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp")
class R49SavedMealTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun saveStoresTheUsersGramsAndPhotoPath() {
        val context = fresh()
        val photo = File(SavedMealPhotos.folder(context), "example.jpg")
        photo.writeBytes(byteArrayOf(1, 2, 3))
        val whenIso = "2026-06-01T18:10:00Z"
        val saved = ShadowBook(context).saveMeal("Example bowl", whenIso, 45, "saved-meals/example.jpg", "example")
        val again = ShadowBook(context).usuals().single()
        assertEquals("Example bowl", saved?.name)
        assertEquals(whenIso, again.mealTime)
        assertEquals(45, again.carbGrams)
        assertEquals("saved-meals/example.jpg", again.photoPath)
        assertTrue(schemaHasNoSecretColumn())
    }

    @Test fun badCarbCountsWriteNothing() {
        val context = fresh()
        val book = ShadowBook(context)
        val whenIso = "2026-06-01T18:10:00Z"
        assertNull(parseCarbCount(""))
        assertNull(parseCarbCount("0"))
        assertNull(parseCarbCount("12a"))
        assertNull(parseCarbCount("501"))
        assertNull(parseCarbCount("-3"))
        assertNull(book.saveMeal("Example bowl", whenIso, 0, null))
        assertNull(book.saveMeal("", whenIso, 45, null))
        assertNull(book.saveMeal("Example bowl", "", 45, null))
        assertNull(book.saveMeal("Example bowl", whenIso, 501, "saved-meals/nope.jpg"))
        assertTrue(book.usuals().isEmpty())
    }

    @Test fun aPhotoDoesNotInventGrams() {
        val context = fresh()
        assertNull(typedCarbCount("", 49))
        assertNull(ShadowBook(context).saveMeal("Example bowl", "2026-06-01T18:10:00Z", 0, "saved-meals/example.jpg"))
        assertTrue(ShadowBook(context).usuals().isEmpty())
        rule.setContent {
            SaveMealScreen(
                initialName = "Example bowl",
                initialCarbs = "",
                initialTimeIso = "2026-06-01T18:10:00Z",
                onBack = {},
                onSave = { _, _, _, _, _ -> true },
                onSaved = {},
            )
        }
        rule.onNodeWithTag("saved-meal-carbs").assertTextEquals("")
        rule.onNodeWithTag("save-meal").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithText(SAVED_MEAL_HINT).assertIsDisplayed()
    }

    @Test fun anEditedPrefillIsWhatGetsSaved() {
        assertEquals(40, typedCarbCount("40", 49))
        assertNull(typedCarbCount("", 49))
        var stored: Int? = null
        rule.setContent {
            SaveMealScreen(
                initialName = "Example bowl",
                initialCarbs = "49",
                initialTimeIso = "2026-06-01T18:10:00Z",
                onBack = {},
                onSave = { _, _, carbs, _, _ ->
                    stored = carbs
                    true
                },
                onSaved = {},
            )
        }
        rule.onNodeWithTag("saved-meal-carbs").assertTextEquals("49")
        rule.onNodeWithTag("saved-meal-carbs").performTextReplacement("40")
        rule.onNodeWithTag("save-meal").performScrollTo().performClick()
        rule.waitUntil(5_000) { stored == 40 }
        assertEquals(40, stored)
    }

    @Test fun theListOpensTheSameSavedGrams() {
        val context = fresh()
        val whenIso = "2026-06-01T18:10:00Z"
        val saved = ShadowBook(context).saveMeal("Example bowl", whenIso, 45, null)!!
        val clock = formatSavedWhen(whenIso)
        rule.setContent {
            var opened by remember { mutableStateOf<UsualRow?>(null) }
            val row = opened
            if (row == null) {
                UsualScreen(ShadowBook(context).usuals(), onOpen = { opened = it }) {}
            } else {
                SavedMealDetail(row, onBack = {}, onReuse = {}, onRemove = {})
            }
        }
        rule.onNodeWithText("Example bowl").assertIsDisplayed()
        rule.onNodeWithText(clock).assertIsDisplayed()
        rule.onNodeWithText("45 g").assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("45 g").assertIsDisplayed()
        rule.onNodeWithText(saved.name).assertIsDisplayed()
        assertEquals(45, saved.carbGrams)
    }

    @Test fun reusePrefillsTheSavedCountAndStaysEditable() {
        val row = UsualRow(
            id = "example-1",
            name = "Example bowl",
            chain = "example",
            signature = "",
            savedAt = "2026-06-01T18:10:00Z",
            mealTime = "2026-06-01T18:10:00Z",
            carbGrams = 45,
        )
        rule.setContent {
            var editing by remember { mutableStateOf(false) }
            if (!editing) {
                SavedMealDetail(row, onBack = {}, onReuse = { editing = true }, onRemove = {})
            } else {
                SaveMealScreen(
                    initialName = row.name,
                    initialCarbs = row.carbGrams.toString(),
                    initialTimeIso = java.time.Instant.now().toString(),
                    onBack = {},
                    onSave = { _, _, _, _, _ -> true },
                    onSaved = {},
                )
            }
        }
        rule.onNodeWithText("Use this count").performClick()
        rule.onNodeWithTag("saved-meal-name").assertTextEquals("Example bowl")
        rule.onNodeWithTag("saved-meal-carbs").assertTextEquals("45")
        rule.onNodeWithText("Today", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("saved-meal-name").performTextReplacement("Example soup")
        rule.onNodeWithTag("saved-meal-carbs").performTextReplacement("30")
        rule.onNodeWithTag("saved-meal-name").assertTextEquals("Example soup")
        rule.onNodeWithTag("saved-meal-carbs").assertTextEquals("30")
    }

    @Test fun removeAndEraseDeleteThePhotoAndTheRow() {
        val context = fresh()
        val photo = File(SavedMealPhotos.folder(context), "example.jpg")
        photo.writeBytes(byteArrayOf(9, 9, 9))
        val saved = ShadowBook(context).saveMeal("Example bowl", "2026-06-01T18:10:00Z", 45, "saved-meals/example.jpg")!!
        DecisionDatabase(context).deleteUsual(saved.id)
        assertFalse(photo.exists())
        assertTrue(ShadowBook(context).usuals().isEmpty())
        val again = File(SavedMealPhotos.folder(context), "example-wipe.jpg")
        again.writeBytes(byteArrayOf(4, 5, 6))
        ShadowBook(context).saveMeal("Example bowl", "2026-06-01T18:10:00Z", 22, "saved-meals/example-wipe.jpg")
        eraseCairn(context)
        assertFalse(again.exists())
        assertTrue(DecisionDatabase(context).usuals().isEmpty())
    }

    @Test fun anOldRowStillListsWithoutInventedCarbs() {
        val context = fresh()
        val file = context.getDatabasePath("cairn.db")
        file.parentFile?.mkdirs()
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { raw ->
            raw.execSQL(
                """
                CREATE TABLE usual (
                    id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    chain TEXT NOT NULL,
                    signature TEXT NOT NULL,
                    saved_at TEXT NOT NULL
                )
                """.trimIndent(),
            )
            raw.execSQL("INSERT INTO usual (id, name, chain, signature, saved_at) VALUES ('old-1','Example lunch','example','sig','2026-06-01T16:00:00Z')")
            raw.version = 3
        }
        val rows = DecisionDatabase(context).usuals()
        assertEquals("Example lunch", rows.single().name)
        assertNull(rows.single().carbGrams)
        assertNull(rows.single().mealTime)
        DecisionDatabase(context).deleteUsual("old-1")
        assertTrue(DecisionDatabase(context).usuals().isEmpty())
    }

    @Test fun afterMealAndRepeatCopyStayOut() {
        val root = File(".").canonicalFile
        val files = listOf(
            File(root, "src/main/java/io/insulinriver/cairn/test/store/SavedMeal.kt"),
            File(root, "src/main/java/io/insulinriver/cairn/test/ui/SavedMealScreen.kt"),
            File(root, "src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt"),
            File(root, "src/main/java/io/insulinriver/cairn/test/ui/ReceiptMeal.kt"),
        )
        val banned = listOf(
            "After this meal",
            "Ran high",
            "Went low",
            "Loop added",
            "Check back after 4 hours",
            "Not enough glucose readings yet",
            "This shows what happened. It isn't a verdict on your carbs or your dose.",
            "Ran high 4 of the last 5 times",
            "Your saved 45 g may be low",
            "Change saved carbs",
            "Keep 45 g",
            "Wording waits on legal review",
            "Longboard shows you what happened last time.",
        )
        files.forEach { file ->
            val text = file.readText()
            banned.forEach { phrase -> assertFalse(file.name + " " + phrase, text.contains(phrase)) }
        }
        val fresh = files.take(2).joinToString("\n") { it.readText() }
        assertFalse(fresh.contains("not counted"))
        assertFalse(fresh.contains("judgeCurve"))
        assertFalse(fresh.contains("HttpURLConnection"))
    }

    private fun fresh() = RuntimeEnvironment.getApplication().also { it.deleteDatabase("cairn.db") }
}
