package com.qvault.scanner

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * 100% offline bundled ML Kit Text Recognition processor.
 * Extracts searchable text directly from in-memory [Bitmap]s with zero network access.
 */
class OfflineOcrProcessor {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractText(bitmap: Bitmap): String {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val result = recognizer.process(image).await()
            result.text.trim()
        } catch (_: Exception) {
            ""
        }
    }

    fun close() {
        try {
            recognizer.close()
        } catch (_: Exception) {
            // ignore
        }
    }
}
