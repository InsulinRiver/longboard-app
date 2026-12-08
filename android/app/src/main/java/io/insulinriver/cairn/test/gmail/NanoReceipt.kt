package io.insulinriver.cairn.test.gmail

import android.os.Looper
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import io.insulinriver.cairn.test.shadow.LlmReceipt
import io.insulinriver.cairn.test.shadow.ReceiptLlmBackend
import io.insulinriver.cairn.test.shadow.ReceiptLlmParser
import io.insulinriver.cairn.test.shadow.emptyReceipt
import io.insulinriver.cairn.test.shadow.parseModelJson
import io.insulinriver.cairn.test.shadow.receiptPrompt
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal interface NanoSession : AutoCloseable {
    suspend fun checkStatus(): Int
    suspend fun generateContent(prompt: String): String?

    /** One-id match. Temperature 0 and a short output cap. Defaults to [generateContent]. */
    suspend fun generateMatch(prompt: String): String? = generateContent(prompt)

    suspend fun countTokens(prompt: String): Int? = null

    suspend fun tokenLimit(): Int? = null

    suspend fun baseModelName(): String? = null

    suspend fun download(onStep: (DownloadStatus) -> Unit)
}

internal fun interface NanoSessions {
    fun open(): NanoSession
}

internal class MlKitNanoSessions : NanoSessions {
    override fun open(): NanoSession = MlKitNanoSession(Generation.getClient())
}

private class MlKitNanoSession(private val model: GenerativeModel) : NanoSession {
    override suspend fun checkStatus(): Int = model.checkStatus()

    override suspend fun generateContent(prompt: String): String? =
        model.generateContent(prompt).candidates.firstOrNull()?.text

    override suspend fun generateMatch(prompt: String): String? {
        val request = generateContentRequest(TextPart(prompt)) {
            temperature = 0f
            topK = 1
            candidateCount = 1
            maxOutputTokens = 16
            seed = 0
        }
        return model.generateContent(request).candidates.firstOrNull()?.text
    }

    override suspend fun countTokens(prompt: String): Int {
        val request = generateContentRequest(TextPart(prompt)) { temperature = 0f }
        return model.countTokens(request).totalTokens
    }

    override suspend fun tokenLimit(): Int = model.getTokenLimit()

    override suspend fun baseModelName(): String = model.getBaseModelName()

    override suspend fun download(onStep: (DownloadStatus) -> Unit) {
        model.download().collect { onStep(it) }
    }

    override fun close() {
        model.close()
    }
}

class NanoReceiptBackend internal constructor(
    private val sessions: NanoSessions = MlKitNanoSessions(),
) : ReceiptLlmBackend {
    override fun parse(rawText: String): LlmReceipt {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            DiagLog.record("nano skipped class=MainThread")
            return emptyReceipt("nano")
        }
        return try {
            runBlocking { generate(receiptPrompt(rawText)) }
        } catch (error: TimeoutCancellationException) {
            DiagLog.record("nano timeout")
            emptyReceipt("nano")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            DiagLog.record(diagLine("nano", error))
            emptyReceipt("nano")
        }
    }

    private suspend fun generate(prompt: String): LlmReceipt {
        val session = sessions.open()
        try {
            val status = withTimeout(15_000L) { session.checkStatus() }
            DiagLog.record("nano status=${statusName(status)}")
            if (status == FeatureStatus.DOWNLOADABLE || status == FeatureStatus.DOWNLOADING) {
                if (status == FeatureStatus.DOWNLOADABLE) launchNanoDownload(sessions)
                DiagLog.record("Gemini Nano downloading — try again shortly")
                return emptyReceipt("nano_downloading")
            }
            if (status != FeatureStatus.AVAILABLE) {
                DiagLog.record("nano status=${statusName(status)} unavailable")
                return emptyReceipt("nano")
            }
            val text = withTimeout(15_000L) { session.generateContent(prompt) }
            val parsed = text?.let { parseModelJson(it) }
            if (parsed == null) {
                DiagLog.record("nano parse empty")
                return emptyReceipt("nano")
            }
            return parsed.copy(path = "nano")
        } finally {
            closeQuietly(session)
        }
    }

    private fun closeQuietly(session: NanoSession) {
        try {
            session.close()
        } catch (error: Exception) {
            DiagLog.record(diagLine("nano close", error))
        }
    }

    internal companion object {
        val downloads = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val downloading = AtomicBoolean(false)

        fun statusName(status: Int): String = when (status) {
            FeatureStatus.AVAILABLE -> "AVAILABLE"
            FeatureStatus.DOWNLOADABLE -> "DOWNLOADABLE"
            FeatureStatus.DOWNLOADING -> "DOWNLOADING"
            FeatureStatus.UNAVAILABLE -> "UNAVAILABLE"
            else -> status.toString()
        }
    }
}

/** Starts the on-device model download. Receipt text is not sent. */
internal fun launchNanoDownload(sessions: NanoSessions) {
    if (!NanoReceiptBackend.downloading.compareAndSet(false, true)) return
    DiagLog.record("nano download started")
    NanoReceiptBackend.downloads.launch {
        val session = try {
            sessions.open()
        } catch (error: Exception) {
            DiagLog.record(diagLine("nano download failed", error))
            NanoReceiptBackend.downloading.set(false)
            return@launch
        }
        var failed = false
        var loggedProgress = false
        try {
            session.download { step ->
                when (step) {
                    is DownloadStatus.DownloadFailed -> {
                        failed = true
                        DiagLog.record(diagLine("nano download failed", step.e))
                    }
                    is DownloadStatus.DownloadProgress -> {
                        if (!loggedProgress) {
                            loggedProgress = true
                            DiagLog.record("nano download progress")
                        }
                    }
                    else -> Unit
                }
            }
            if (!failed) DiagLog.record("nano download finished")
        } catch (error: Exception) {
            DiagLog.record(diagLine("nano download failed", error))
        } finally {
            try {
                session.close()
            } catch (error: Exception) {
                DiagLog.record(diagLine("nano close", error))
            }
            NanoReceiptBackend.downloading.set(false)
        }
    }
}

internal fun nanoStatusName(status: Int): String = NanoReceiptBackend.statusName(status)

internal fun diagLine(stage: String, error: Throwable): String {
    val raw = error.message.orEmpty()
    val scrubbed = scrubDiag(raw)
    val safe = if (scrubbed.length > 80) "[redacted]" else scrubbed
    return "$stage class=${error.javaClass.name} message=$safe"
}

fun installReceiptParsers(context: android.content.Context) {
    DiagLog.attach(context)
    ReceiptLlmParser.primary = NanoReceiptBackend()
    val app = context.applicationContext
    ReceiptLlmParser.cloud = GeminiCloudBackend(apiKey = { GeminiKeyStore(app).read() })
}
