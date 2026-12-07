package com.example.capture

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.example.accessibility.DaiAccessibilityService
import com.example.bridge.ScreenObservation
import com.example.bridge.VisibleTextItem
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Silent screen observation & OCR manager.
 * Intentionally avoids MediaProjection / system Share-Screen dialogs and VirtualDisplays,
 * relying instead on Android 11+ Accessibility stealth screenshots, live UI node inspection,
 * and zero-permission Android Photo Picker OCR.
 */
class ScreenCaptureManager(private val context: Context) {

    val isStealthVisionConnected: StateFlow<Boolean> = DaiAccessibilityService.isConnected

    private val _lastOcrObservation = MutableStateFlow<ScreenObservation?>(null)
    val lastOcrObservation: StateFlow<ScreenObservation?> = _lastOcrObservation.asStateFlow()

    private val isLowRamDevice: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.isLowRamDevice == true
    }

    fun isStealthVisionAvailable(): Boolean {
        return DaiAccessibilityService.currentInstance() != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    }

    suspend fun captureStealthFrame(): Bitmap? {
        val svc = DaiAccessibilityService.currentInstance() ?: return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val maxW = if (isLowRamDevice) 640 else 960
        return svc.takeStealthScreenshotBitmap(maxWidthPx = maxW)
    }

    suspend fun runOcrOnUri(uri: Uri, includeBase64: Boolean): ScreenObservation = withContext(Dispatchers.IO) {
        val image = InputImage.fromFilePath(context, uri)
        val result = recognizeInputImage(image)
        val encoded = if (includeBase64) decodeAndEncodeUriJpeg(uri) else null
        val obs = ScreenObservation(
            observationId = "ocr_${UUID.randomUUID().toString().take(8)}",
            timestamp = System.currentTimeMillis(),
            widthPx = image.width,
            heightPx = image.height,
            sourceTypes = listOf("PHOTO_PICKER_OCR"),
            visibleItems = result.first,
            ocrFullText = result.second,
            captureLimitations = if (result.second.isBlank()) listOf("No readable text detected in selected image.") else emptyList(),
            screenshotBase64 = encoded
        )
        _lastOcrObservation.value = obs
        obs
    }

    private fun decodeAndEncodeUriJpeg(uri: Uri): String? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val maxDim = if (isLowRamDevice) 960 else 1440
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bmp = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null
            try {
                encodeBitmapJpeg(bmp)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }.getOrNull()
    }

    suspend fun runOcrOnBitmap(
        bitmap: Bitmap,
        includeBase64: Boolean,
        sourceTag: String = "STEALTH_A11Y_OCR"
    ): ScreenObservation = withContext(Dispatchers.IO) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = recognizeInputImage(image)
        val encoded = if (includeBase64) encodeBitmapJpeg(bitmap) else null
        val obs = ScreenObservation(
            observationId = "ocr_${UUID.randomUUID().toString().take(8)}",
            timestamp = System.currentTimeMillis(),
            widthPx = bitmap.width,
            heightPx = bitmap.height,
            sourceTypes = listOf(sourceTag),
            visibleItems = result.first,
            ocrFullText = result.second,
            captureLimitations = if (result.second.isBlank()) listOf("No readable text detected on captured screen.") else emptyList(),
            screenshotBase64 = encoded
        )
        _lastOcrObservation.value = obs
        obs
    }

    private suspend fun recognizeInputImage(inputImage: InputImage): Pair<List<VisibleTextItem>, String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return suspendCancellableCoroutine { cont ->
            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    val items = visionText.textBlocks.map { block ->
                        val box = block.boundingBox
                        VisibleTextItem(
                            text = block.text.trim(),
                            left = box?.left ?: 0,
                            top = box?.top ?: 0,
                            right = box?.right ?: 0,
                            bottom = box?.bottom ?: 0,
                            source = "OCR"
                        )
                    }
                    if (cont.isActive) cont.resume(items to visionText.text.trim())
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(emptyList<VisibleTextItem>() to "")
                }
        }
    }

    private fun encodeBitmapJpeg(bitmap: Bitmap): String {
        val targetMaxW = if (isLowRamDevice) 720 else 1080
        val quality = if (isLowRamDevice) 64 else 72
        val scaled = if (bitmap.width > targetMaxW) {
            val ratio = targetMaxW.toFloat() / bitmap.width
            Bitmap.createScaledBitmap(bitmap, targetMaxW, (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
        } else {
            bitmap
        }
        return try {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        }
    }
}
