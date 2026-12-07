package com.example.capture

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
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

    private val isLowRamDevice: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        am?.isLowRamDevice == true
    }

    @SuppressLint("WrongConstant")
    suspend fun captureSingleFrame(): Bitmap? = withContext(Dispatchers.IO) {
        val projection = mediaProjection ?: return@withContext null
        val dm = context.resources.displayMetrics
        val rawW = dm.widthPixels.coerceAtLeast(720)
        val rawH = dm.heightPixels.coerceAtLeast(1280)
        // Downsample capture virtual display on low-RAM devices to stay fast & crash-free
        val scale = if (isLowRamDevice && rawW > 720) 720f / rawW.toFloat() else 1f
        val width = (rawW * scale).toInt().coerceAtLeast(480)
        val height = (rawH * scale).toInt().coerceAtLeast(800)
        val density = dm.densityDpi

        var imageReader: ImageReader? = null
        var virtualDisplay: VirtualDisplay? = null

        return@withContext withTimeoutOrNull(3000L) {
            suspendCancellableCoroutine<Bitmap?> { cont ->
                val handled = AtomicBoolean(false)
                try {
                    val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                    imageReader = reader
                    virtualDisplay = projection.createVirtualDisplay(
                        "DAI_Capture",
                        width,
                        height,
                        density,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        reader.surface,
                        null,
                        Handler(Looper.getMainLooper())
                    )

                    reader.setOnImageAvailableListener({ r ->
                        if (!handled.compareAndSet(false, true)) return@setOnImageAvailableListener
                        val image = runCatching { r.acquireLatestImage() }.getOrNull()
                        if (image != null) {
                            var rowBitmap: Bitmap? = null
                            val cropped = try {
                                val plane = image.planes[0]
                                val buffer = plane.buffer
                                val pixelStride = plane.pixelStride
                                val rowStride = plane.rowStride
                                val rowPadding = rowStride - pixelStride * width
                                rowBitmap = Bitmap.createBitmap(
                                    width + rowPadding / pixelStride,
                                    height,
                                    Bitmap.Config.ARGB_8888
                                )
                                rowBitmap.copyPixelsFromBuffer(buffer)
                                Bitmap.createBitmap(rowBitmap, 0, 0, width, height)
                            } finally {
                                image.close()
                                if (rowBitmap != null && !rowBitmap.isRecycled) {
                                    // Recycle intermediate padded bitmap only if distinct
                                }
                            }
                            if (rowBitmap != null && cropped !== rowBitmap && !rowBitmap.isRecycled) {
                                rowBitmap.recycle()
                            }

                            runCatching {
                                virtualDisplay?.release()
                                r.close()
                            }
                            if (cont.isActive) cont.resume(cropped)
                        } else {
                            handled.set(false)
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
