package com.example.capture

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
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

class ScreenCaptureManager(private val context: Context) {

    private val projectionManager: MediaProjectionManager? =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager

    private var mediaProjection: MediaProjection? = null

    private val _isProjectionActive = MutableStateFlow(false)
    val isProjectionActive: StateFlow<Boolean> = _isProjectionActive.asStateFlow()

    private val _lastOcrObservation = MutableStateFlow<ScreenObservation?>(null)
    val lastOcrObservation: StateFlow<ScreenObservation?> = _lastOcrObservation.asStateFlow()

    fun createCaptureConsentIntent(): Intent? {
        return projectionManager?.createScreenCaptureIntent()
    }

    fun onConsentResult(resultCode: Int, data: Intent?): Boolean {
        val mgr = projectionManager
        if (resultCode != Activity.RESULT_OK || data == null || mgr == null) {
            stopProjection()
            return false
        }
        stopProjection()
        val projection = runCatching {
            mgr.getMediaProjection(resultCode, data)
        }.getOrNull() ?: return false

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                _isProjectionActive.value = false
                mediaProjection = null
            }
        }, Handler(Looper.getMainLooper()))

        mediaProjection = projection
        _isProjectionActive.value = true
        return true
    }

    fun stopProjection() {
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        _isProjectionActive.value = false
    }

    @SuppressLint("WrongConstant")
    suspend fun captureSingleFrame(): Bitmap? = withContext(Dispatchers.IO) {
        val projection = mediaProjection ?: return@withContext null
        val dm = context.resources.displayMetrics
        val width = dm.widthPixels.coerceAtLeast(720)
        val height = dm.heightPixels.coerceAtLeast(1280)
        val density = dm.densityDpi

        var imageReader: ImageReader? = null
        var virtualDisplay: VirtualDisplay? = null

        return@withContext suspendCancellableCoroutine { cont ->
            try {
                imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                virtualDisplay = projection.createVirtualDisplay(
                    "DAI_Capture",
                    width,
                    height,
                    density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader?.surface,
                    null,
                    Handler(Looper.getMainLooper())
                )

                imageReader?.setOnImageAvailableListener({ reader ->
                    val image = runCatching { reader.acquireLatestImage() }.getOrNull()
                    if (image != null) {
                        val plane = image.planes[0]
                        val buffer = plane.buffer
                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride
                        val rowPadding = rowStride - pixelStride * width
                        val bitmap = Bitmap.createBitmap(
                            width + rowPadding / pixelStride,
                            height,
                            Bitmap.Config.ARGB_8888
                        )
                        bitmap.copyPixelsFromBuffer(buffer)
                        image.close()
                        val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
                        if (cropped !== bitmap) bitmap.recycle()

                        runCatching {
                            virtualDisplay?.release()
                            reader.close()
                        }
                        if (cont.isActive) cont.resume(cropped)
                    }
                }, Handler(Looper.getMainLooper()))

                cont.invokeOnCancellation {
                    runCatching {
                        virtualDisplay?.release()
                        imageReader?.close()
                    }
                }
            } catch (_: Throwable) {
                runCatching {
                    virtualDisplay?.release()
                    imageReader?.close()
                }
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    suspend fun runOcrOnUri(uri: Uri, includeBase64: Boolean): ScreenObservation = withContext(Dispatchers.IO) {
        val image = InputImage.fromFilePath(context, uri)
        val result = recognizeInputImage(image)
        val obs = ScreenObservation(
            observationId = "ocr_${UUID.randomUUID().toString().take(8)}",
            timestamp = System.currentTimeMillis(),
            widthPx = image.width,
            heightPx = image.height,
            sourceTypes = listOf("PHOTO_PICKER_OCR"),
            visibleItems = result.first,
            ocrFullText = result.second,
            captureLimitations = if (result.second.isBlank()) listOf("No readable text detected in selected image.") else emptyList(),
            screenshotBase64 = if (includeBase64) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        Base64.encodeToString(stream.readBytes(), Base64.NO_WRAP)
                    }
                }.getOrNull()
            } else null
        )
        _lastOcrObservation.value = obs
        obs
    }

    suspend fun runOcrOnBitmap(bitmap: Bitmap, includeBase64: Boolean, sourceTag: String = "MEDIA_PROJECTION_OCR"): ScreenObservation =
        withContext(Dispatchers.IO) {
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
        val scaled = if (bitmap.width > 1080) {
            val ratio = 1080f / bitmap.width
            Bitmap.createScaledBitmap(bitmap, 1080, (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
