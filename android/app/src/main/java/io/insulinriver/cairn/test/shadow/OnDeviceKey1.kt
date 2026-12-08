package io.insulinriver.cairn.test.shadow

import android.os.Looper
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import io.insulinriver.cairn.test.gmail.DiagLog
import io.insulinriver.cairn.test.gmail.NanoSession
import io.insulinriver.cairn.test.gmail.NanoSessions
import io.insulinriver.cairn.test.gmail.MlKitNanoSessions
import io.insulinriver.cairn.test.gmail.diagLine
import io.insulinriver.cairn.test.gmail.launchNanoDownload
import io.insulinriver.cairn.test.gmail.nanoStatusName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Well under the roughly 4,000-token on-device limit. A longer prompt is not sent. */
const val KEY1_CHAR_CAP = 6_000

/** Input-token ceiling used when the session can count tokens. Output room is left over. */
const val KEY1_TOKEN_CAP = 3_500

const val KEY1_CALL_TIMEOUT_MS = 15_000L

const val KEY1_RECEIPT_BUDGET_MS = 45_000L

/** Signals the queue uses. A busy or blocked call stays queued. */
interface Key1Signals {
    val busy: Boolean
    val calls: Int
}

/**
 * On-device Key 1. It may return one id from the list it was shown, or none.
 * Every failure is unavailable. It does not call a cloud model and it does not open a socket.
 */
internal class OnDeviceCatalogKey1(
    private val sessions: NanoSessions = MlKitNanoSessions(),
    private val foreground: () -> Boolean = { AppForeground.isOpen() },
    private val callTimeoutMs: Long = KEY1_CALL_TIMEOUT_MS,
    private val receiptBudgetMs: Long = KEY1_RECEIPT_BUDGET_MS,
    private val startedNs: Long = System.nanoTime(),
) : CatalogKey1, Key1Signals {
    override var calls: Int = 0
        private set
    override var busy: Boolean = false
        private set
    var modelVersion: String? = null
        private set

    override fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer {
        if (onMainThread()) {
            DiagLog.record("key1 skipped class=MainThread")
            return unavailable(null)
        }
        if (!foreground()) {
            DiagLog.record("key1 status=BACKGROUND")
            return unavailable(null)
        }
        if (candidates.isEmpty()) return Key1Answer(Key1Status.NONE, null, modelVersion)
        if (budgetSpent()) {
            DiagLog.record("key1 status=BUDGET")
            return unavailable(modelVersion)
        }
        val prompt = key1Prompt(line, candidates)
        if (prompt.length > KEY1_CHAR_CAP) {
            DiagLog.record("key1 status=TOKEN_CAP chars=${prompt.length}")
            return unavailable(modelVersion)
        }
        return try {
            runBlocking { ask(prompt, candidates) }
        } catch (error: TimeoutCancellationException) {
            DiagLog.record("key1 timeout")
            unavailable(modelVersion)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            classify(error)
        }
    }

    private suspend fun ask(prompt: String, candidates: List<MatchCandidate>): Key1Answer {
        val session = sessions.open()
        val started = System.nanoTime()
        try {
            val status = withTimeout(callTimeoutMs) { session.checkStatus() }
            DiagLog.record("key1 status=${nanoStatusName(status)}")
            if (status == FeatureStatus.DOWNLOADABLE) launchNanoDownload(sessions)
            if (status != FeatureStatus.AVAILABLE) return unavailable(rememberModel(session))
            rememberModel(session)
            val tokens = try {
                withTimeout(callTimeoutMs) { session.countTokens(prompt) }
            } catch (error: TimeoutCancellationException) {
                throw error
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                null
            }
            val limit = try {
                session.tokenLimit()
            } catch (_: Exception) {
                null
            }
            val ceiling = if (limit != null && limit > 256) minOf(KEY1_TOKEN_CAP, limit - 256) else KEY1_TOKEN_CAP
            if (tokens != null && tokens > ceiling) {
                DiagLog.record("key1 status=TOKEN_CAP tokens=$tokens")
                return unavailable(modelVersion)
            }
            calls += 1
            val text = withTimeout(callTimeoutMs) { session.generateMatch(prompt) }
            val mapped = promptIds(candidates).associate { (promptId, candidate) -> promptId to candidate.id }
            val (parsed, promptId) = parseKey1Output(text, mapped.keys)
            val itemId = if (parsed == Key1Status.CANDIDATE) mapped[promptId] else null
            val answer = Key1Answer(parsed, itemId, modelVersion)
            DiagLog.record("key1 call n=$calls busy=0 latency=${latencyBucket(started)} result=${resultName(parsed)}")
            return answer
        } catch (error: TimeoutCancellationException) {
            throw error
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return classify(error)
        } finally {
            closeQuietly(session)
        }
    }

    private fun classify(error: Throwable): Key1Answer {
        val kind = failureKind(error)
        if (kind == "BUSY") {
            busy = true
            DiagLog.record("key1 status=BUSY class=${error.javaClass.name}")
        } else {
            DiagLog.record(diagLine("key1", error))
        }
        return unavailable(modelVersion)
    }

    private suspend fun rememberModel(session: NanoSession): String? {
        if (modelVersion != null) return modelVersion
        val name = try {
            session.baseModelName()?.take(80)
        } catch (_: Exception) {
            null
        }
        if (!name.isNullOrBlank()) {
            modelVersion = name
            DiagLog.record("key1 model=$name")
        }
        return modelVersion
    }

    private fun budgetSpent(): Boolean =
        (System.nanoTime() - startedNs) / 1_000_000L >= receiptBudgetMs

    private fun closeQuietly(session: NanoSession) {
        try {
            session.close()
        } catch (error: Exception) {
            DiagLog.record(diagLine("key1 close", error))
        }
    }

    private fun unavailable(version: String?) = Key1Answer(Key1Status.UNAVAILABLE, null, version)

    private fun onMainThread(): Boolean = try {
        val main = Looper.getMainLooper()
        main != null && Looper.myLooper() == main
    } catch (_: Throwable) {
        false
    }
}

internal fun failureKind(error: Throwable): String {
    if (error is Key1SessionException) return error.kind
    if (error is GenAiException) {
        return when (error.errorCode) {
            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> "BACKGROUND_USE_BLOCKED"
            GenAiException.ErrorCode.BUSY -> "BUSY"
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> "BUSY"
            else -> "ERROR"
        }
    }
    return "ERROR"
}

/** Test sessions throw this. The real session's [GenAiException] maps to the same kinds. */
class Key1SessionException(val kind: String) : Exception(kind)

private fun resultName(status: Key1Status): String = when (status) {
    Key1Status.CANDIDATE -> "candidate"
    Key1Status.NONE -> "none"
    Key1Status.INVALID -> "invalid"
    Key1Status.UNAVAILABLE -> "unavailable"
}

private fun latencyBucket(startedNs: Long): String {
    val ms = (System.nanoTime() - startedNs) / 1_000_000L
    return when {
        ms < 500 -> "lt500ms"
        ms < 2_000 -> "lt2s"
        ms < 8_000 -> "lt8s"
        else -> "ge8s"
    }
}

/** The binding app code uses. Unavailable, blocked, and busy never show a number. */
fun productionCatalogKey1(foreground: () -> Boolean = { AppForeground.isOpen() }): CatalogKey1 =
    OnDeviceCatalogKey1(foreground = foreground)
