package ai.dika.dai.agent

import android.graphics.Bitmap
import ai.dika.dai.core.Bounds
import ai.dika.dai.core.Observation
import ai.dika.dai.core.TextItem
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device OCR for screens the accessibility tree does not describe, such as
 * canvas-drawn apps or images. Recognised text keeps its screen bounds so the
 * planner can still target it.
 */
class OcrReader {

    private val recognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun read(bitmap: Bitmap): Observation {
        val image = InputImage.fromBitmap(bitmap, 0)
        val text = suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
                .addOnFailureListener { error -> if (cont.isActive) cont.resumeWithException(error) }
        }
        val items = text.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                TextItem(
                    text = line.text,
                    bounds = Bounds(box.left, box.top, box.right, box.bottom),
                    source = "ocr",
                    clickable = false,
                )
            }
        }.filter { it.text.isNotBlank() }

        return Observation(
            observationId = UUID.randomUUID().toString(),
            timestamp = System.currentTimeMillis(),
            displayWidth = bitmap.width,
            displayHeight = bitmap.height,
            sourceTypes = listOf("ocr"),
            texts = items.take(200),
            limitations = if (items.isEmpty()) listOf("no text was recognised in the screenshot") else emptyList(),
        )
    }

    fun close() = runCatching { recognizer.close() }.let { }
}
