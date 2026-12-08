package io.insulinriver.cairn.test.ui.m4

import android.app.Activity
import android.app.Application
import io.insulinriver.cairn.test.shadow.AppForeground
import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.CatalogKey1
import io.insulinriver.cairn.test.shadow.EngineDecision
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.Item
import io.insulinriver.cairn.test.shadow.Key1Answer
import io.insulinriver.cairn.test.shadow.Key1Signals
import io.insulinriver.cairn.test.shadow.Key1Status
import io.insulinriver.cairn.test.shadow.MealChoice
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.READ_BUSY_BACKOFF_MS
import io.insulinriver.cairn.test.shadow.READ_QUEUE_CAP
import io.insulinriver.cairn.test.shadow.READ_QUEUE_MAX_AGE_MS
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.enqueueRead
import io.insulinriver.cairn.test.shadow.withResolved
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.store.eraseCairn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class M4QueueTest {
    @Test fun backgroundIngestNeverCallsTheModelAndQueuesTheReceipt() {
        val book = book()
        val fake = CountingModel()
        val row = book.ingest(wendys("queued-1"), Instant.parse("2026-12-02T18:00:00Z"), key1 = fake)!!
        assertEquals(0, fake.calls)
        assertTrue(book.queuedReads().any { it.messageId == "queued-1" })
        assertNull(row.grams)
        val again = book.ingest(wendys("queued-1"), Instant.parse("2026-12-02T18:05:00Z"), key1 = fake)
        assertNull(again)
        assertEquals(1, book.queuedReads().count { it.messageId == "queued-1" })
    }

    @Test fun foregroundDrainReadsOnceAndRemovesOnlyADefinitiveResult() {
        val book = book()
        val now = Instant.parse("2026-12-02T18:00:00Z")
        book.ingest(wendys("drain-1"), now)
        book.ingest(wendys("drain-2"), now)
        assertEquals(2, book.queuedReads().size)
        val waiting = CountingModel(Key1Status.UNAVAILABLE)
        assertEquals(0, book.drainQueuedReads(foreground = { true }, key1ForReceipt = { waiting }))
        assertEquals(2, book.queuedReads().size)
        assertTrue(waiting.calls > 0)
        val callsAfterWait = waiting.calls
        val none = CountingModel(Key1Status.NONE)
        val finished = book.drainQueuedReads(foreground = { true }, key1ForReceipt = { none })
        assertEquals(2, finished)
        assertTrue(none.calls > 0)
        assertEquals(callsAfterWait, waiting.calls)
        assertTrue(book.queuedReads().isEmpty())
        assertEquals(2, book.decisions().size)
    }

    @Test fun busyAndBackgroundStopLeaveTheRestQueued() {
        val book = book()
        val now = Instant.parse("2026-12-02T18:00:00Z")
        book.ingest(wendys("busy-1"), now)
        book.ingest(wendys("busy-2"), now)
        val busy = CountingModel(Key1Status.UNAVAILABLE, busy = true)
        assertEquals(0, book.drainQueuedReads(nowMs = now.toEpochMilli(), foreground = { true }, key1ForReceipt = { busy }))
        assertEquals(2, book.queuedReads().size)
        assertEquals(0, book.drainQueuedReads(nowMs = now.toEpochMilli() + 1_000, foreground = { true }, key1ForReceipt = { CountingModel(Key1Status.NONE) }))
        assertEquals(2, book.queuedReads().size)
        val later = now.toEpochMilli() + READ_BUSY_BACKOFF_MS + 1
        var open = true
        val stopping = CountingModel(Key1Status.NONE) { open = false }
        val finished = book.drainQueuedReads(nowMs = later, foreground = { open }, key1ForReceipt = { stopping })
        assertEquals(1, finished)
        assertEquals(1, book.queuedReads().size)
    }

    @Test fun capAndAgeStayBounded() {
        var rows = emptyList<io.insulinriver.cairn.test.shadow.QueuedRead>()
        val now = 1_700_000_000_000L
        for (index in 0 until READ_QUEUE_CAP + 5) {
            rows = enqueueRead(rows, "id-$index", now + index)
        }
        assertEquals(READ_QUEUE_CAP, rows.size)
        assertEquals("id-5", rows.first().messageId)
        rows = enqueueRead(rows, "id-5", now + 100)
        assertEquals(1, rows.count { it.messageId == "id-5" })
        val aged = enqueueRead(emptyList(), "old", now - READ_QUEUE_MAX_AGE_MS - 1)
        assertTrue(io.insulinriver.cairn.test.shadow.pruneReadQueue(aged, now).isEmpty())
    }

    @Test fun wipeClearsTheQueue() {
        val context = RuntimeEnvironment.getApplication()
        val book = ShadowBook(context)
        book.enqueueRead("wipe-1", System.currentTimeMillis())
        assertEquals(1, book.queuedReads().size)
        eraseCairn(context)
        val after = ShadowBook(context)
        assertTrue(after.queuedReads().isEmpty())
        assertTrue(after.decisions().isEmpty())
    }

    @Test fun answerReusesStoredLinesAndFailsClosedWhenTheyAreMissing() {
        val book = book()
        val now = Instant.parse("2026-12-02T18:10:00Z")
        val line = FoodLine("Crisp Noodle Bowl", 1, "main", 22.0, "Example · https://example.official · retrieved 2026-12-02", null)
        val assessed = stored(line, now)
        val receipt = wendys("answer-1")
        val detail = withResolved(ShadowBook.detailJson(receipt, now, null), assessed)
        io.insulinriver.cairn.test.store.DecisionDatabase(RuntimeEnvironment.getApplication()).upsert(
            io.insulinriver.cairn.test.shadow.DecisionRow(
                id = "answer-1",
                recordedAt = now.toString(),
                messageId = "answer-1",
                outcome = "ASK",
                shownAs = "ASK",
                rule = "all_official",
                reason = assessed.reason,
                question = "Was this yours?",
                answer = null,
                grams = null,
                sources = line.source ?: "",
                handoff = "open",
                detail = detail,
            ),
        )
        val outcome = book.answer("answer-1", "yes", book.installId(), now, "tap-answer-1")
        assertEquals(22, outcome?.grams)
        assertTrue(outcome?.allowed == true)
        val missing = io.insulinriver.cairn.test.shadow.DecisionRow(
            id = "answer-2",
            recordedAt = now.toString(),
            messageId = "answer-2",
            outcome = "ASK",
            shownAs = "ASK",
            rule = "all_official",
            reason = "example",
            question = "Was this yours?",
            answer = null,
            grams = null,
            sources = "",
            handoff = "open",
            detail = ShadowBook.detailJson(wendys("answer-2"), now, null),
        )
        io.insulinriver.cairn.test.store.DecisionDatabase(RuntimeEnvironment.getApplication()).upsert(missing)
        val closed = book.answer("answer-2", "yes", book.installId(), now, "tap-answer-2")
        assertNull(closed?.grams)
        assertFalse(closed?.allowed == true)
        val source = functionBody(repoFile("android/app/src/main/java/io/insulinriver/cairn/test/store/ShadowBook.kt").readText(), "fun answer(")
        assertFalse(source.contains("interpretReceipt"))
        assertFalse(source.contains("OnDevice"))
        assertFalse(source.contains("assess("))
    }

    @Test fun foregroundCallbacksTrackStartedActivities() {
        val app = RuntimeEnvironment.getApplication()
        AppForeground.resetForTest()
        AppForeground.install(app)
        assertFalse(AppForeground.isOpen())
        val controller = Robolectric.buildActivity(Activity::class.java).create().start()
        assertTrue(AppForeground.isOpen())
        controller.stop()
        assertFalse(AppForeground.isOpen())
        val watch = Application::class.java.declaredMethods.map { it.name }
        assertTrue(watch.contains("registerActivityLifecycleCallbacks"))
        val install = repoFile("android/app/src/main/java/io/insulinriver/cairn/test/shadow/AppForeground.kt").readText()
        assertTrue(install.contains("registerActivityLifecycleCallbacks"))
        val worker = repoFile("android/app/src/main/java/io/insulinriver/cairn/test/mail/MailCheckWorker.kt").readText()
        assertFalse(worker.contains("OnDeviceCatalogKey1"))
        assertFalse(worker.contains("productionCatalogKey1"))
    }

    private fun stored(line: FoodLine, now: Instant): Assessed {
        val order = Order(
            messageId = "answer-1",
            chain = "wendys",
            store = "Example",
            localTime = now.atZone(ZoneOffset.UTC),
            timeSource = "example",
            orderNumber = "1",
            items = listOf(Item(line.name, line.qty)),
        )
        val engine = EngineDecision(
            messageId = "answer-1",
            decision = "ASK",
            estCarbsG = 22.0,
            knownCarbsG = 22.0,
            questions = listOf("Was this yours?"),
            text = "example",
            notes = emptyList(),
            rule = "all_official",
            reason = "Longboard shows a total only when every item is answered and has an official number.",
            uncounted = emptyList(),
            lines = listOf(line),
            mains = listOf(line.name to line.qty),
        )
        return Assessed(
            outcome = "ASK",
            shownAs = "ASK",
            rule = "all_official",
            reason = engine.reason,
            question = "Was this yours?",
            engine = engine,
            order = order,
            lines = listOf(line),
            choices = listOf(MealChoice("yes", "Yes"), MealChoice("no", "No")),
        )
    }

    private fun wendys(id: String) = Receipt(
        id,
        "Example <orders@chick-fil-a.example>",
        "2026-12-02T18:00:00Z",
        "Zqxwv bowl Qty 1 \$4.00\nSubtotal \$4.00\nTax \$0.00\nTotal \$4.00\n",
    )

    private fun book() = ShadowBook(RuntimeEnvironment.getApplication())

    private fun functionBody(text: String, header: String): String {
        val start = text.indexOf(header)
        val next = text.indexOf("\n    fun ", start + header.length)
        return if (next < 0) text.substring(start) else text.substring(start, next)
    }

    private fun repoFile(rel: String): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile
        val root = dir ?: error("repo root not found")
        val candidates = listOf(File(rel), root.resolve(rel))
        return candidates.firstOrNull { it.isFile } ?: error("missing $rel")
    }

    private class CountingModel(
        private val status: Key1Status = Key1Status.NONE,
        override var busy: Boolean = false,
        private val after: () -> Unit = {},
    ) : CatalogKey1, Key1Signals {
        override var calls: Int = 0
        override fun choose(line: io.insulinriver.cairn.test.shadow.NormalizedLine, candidates: List<io.insulinriver.cairn.test.shadow.MatchCandidate>): Key1Answer {
            calls += 1
            after()
            val id = if (status == Key1Status.CANDIDATE) candidates.firstOrNull()?.id else null
            return Key1Answer(status, id)
        }
    }
}
