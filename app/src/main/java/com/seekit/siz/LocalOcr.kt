package com.seekit.siz

import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

internal object LocalOcr {
    /** Called on the service worker, never the main thread. The recognizer is bundled in the APK. */
    fun read(bytes: ByteArray): Result<String> = runCatching {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("Cannot decode the screen.")
        try {
            val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val task = reader.process(InputImage.fromBitmap(bitmap, 0))
                com.google.android.gms.tasks.Tasks.await(task).text.trim()
                    .ifEmpty { error("No readable text found.") }
            } finally {
                reader.close()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
