package io.insulinriver.cairn.test.glasses

import android.content.Context
import android.speech.tts.TextToSpeech

class GlassesTts(context: Context) : SessionSpeaker {
    private val engine = TextToSpeech(context.applicationContext) { }

    override fun speak(text: String) {
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, GlassesStrings.UTTERANCE)
    }

    fun shutdown() {
        engine.shutdown()
    }
}

fun interface SessionSpeaker {
    fun speak(text: String)
}
