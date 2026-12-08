package io.insulinriver.cairn.test.read

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** On-device text. The bitmap is not uploaded and is not written to the gallery. */
fun readBitmap(bitmap: Bitmap): String {
    val image = InputImage.fromBitmap(bitmap, 0)
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val result = Tasks.await(recognizer.process(image))
        return redact(result.text)
    } catch (_: Exception) {
        return ""
    } finally {
        recognizer.close()
    }
}
