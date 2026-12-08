package io.insulinriver.cairn.test.ui.v2

import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.shadow.ExampleData
import io.insulinriver.cairn.test.store.DecisionDatabase
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.ui.WhyScreen
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class UiV2DecisionRowUncountedTest {
    @get:Rule
    val rule = idleComposeRule()

    @Test fun rememberPersistsUncountedNames() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("cairn.db")
        val db = DecisionDatabase(context)
        val cols = columns(db)
        assertTrue("uncounted column missing: $cols", cols.contains("uncounted"))
        val book = ShadowBook(context)
        val row = book.remember(ExampleData.receipt(), ExampleData.assessed(), ExampleData.proposedAt, null)
        var saved: String? = null
        db.readableDatabase.rawQuery("SELECT uncounted FROM decision WHERE id = ?", arrayOf(row.id)).use { cursor ->
            assertTrue(cursor.moveToFirst())
            saved = cursor.getString(0)
        }
        assertNotNull(saved)
        assertTrue(saved, saved!!.contains("Example Side"))
        val loaded = db.decisions().first { it.id == row.id }
        rule.setContent { WhyScreen(listOf(loaded)) }
        rule.onNodeWithText("Couldn't count", substring = true).assertExists()
        rule.onNodeWithText("Example Side", substring = true).assertExists()
        rule.onNodeWithText("Invented Dish").assertDoesNotExist()
    }

    @Test fun aMissingListIsAnOlderReceiptAndABlankListIsNotNothingLeftOut() {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("cairn.db")
        val db = DecisionDatabase(context)
        val cols = columns(db)
        assertTrue("uncounted column missing: $cols", cols.contains("uncounted"))
        db.writableDatabase.execSQL(
            """
            INSERT INTO decision
            (id, recorded_at, message_id, outcome, shown_as, rule, reason, question, answer, grams, sources, handoff, detail, dismissed_at, uncounted)
            VALUES
            ('old','2026-11-01T00:00:00Z','old','INFORM','INFORM','inform_with_unknown','Example only.','',NULL,NULL,'','inform','{}',NULL,NULL),
            ('none','2026-11-01T00:00:00Z','none','INFORM','INFORM','all_official','Example only.','',NULL,NULL,'','inform','{}',NULL,''),
            ('blank','2026-11-01T00:00:00Z','blank','INFORM','INFORM','error_fixed_ask','Example only.','',NULL,NULL,'','inform','{}',NULL,'*')
            """.trimIndent(),
        )
        val rows = db.decisions()
        rule.setContent { WhyScreen(rows) }
        rule.onNodeWithText("Longboard did not save this list for this older receipt.").assertExists()
        rule.onNodeWithText("Nothing left out.").assertExists()
        rule.onNodeWithText("No items Longboard could name from this receipt.").assertExists()
        rule.onNodeWithText("Invented Dish").assertDoesNotExist()
    }

    private fun columns(db: DecisionDatabase): List<String> {
        val names = mutableListOf<String>()
        db.readableDatabase.rawQuery("PRAGMA table_info(decision)", null).use { cursor ->
            while (cursor.moveToNext()) names += cursor.getString(1)
        }
        return names
    }
}
