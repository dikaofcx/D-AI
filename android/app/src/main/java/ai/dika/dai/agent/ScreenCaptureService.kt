package ai.dika.dai.agent

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.IBinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Foreground service that owns the MediaProjection grant.
 *
 * Android only allows one virtual display per projection, so the display is
 * created once and reused for every frame the agent needs.
 */
class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val captureLock = Mutex()

    private var width = 0
    private var height = 0
    private var density = 0

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseProjection()
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        AgentNotifications.ensureChannels(this)
        instance = this
        val metrics = resources.displayMetrics
        width = metrics.widthPixels
        height = metrics.heightPixels
        density = metrics.densityDpi
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForeground(AgentNotifications.ID_CAPTURE, AgentNotifications.captureNotification(this))
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
                if (resultCode == Activity.RESULT_OK && data != null) {
                    startProjection(resultCode, data)
                } else {
                    stopSelf()
                }
            }

            ACTION_STOP -> {
                releaseProjection()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        if (projection != null) return
        val manager = getSystemService(MediaProjectionManager::class.java)
        val mp = manager.getMediaProjection(resultCode, data) ?: return stopSelf()
        mp.registerCallback(projectionCallback, null)
        projection = mp
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        virtualDisplay = mp.createVirtualDisplay(
            "dai-capture",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null,
        )
        isActive = true
    }

    suspend fun grab(): Bitmap? = withContext(Dispatchers.Default) {
        if (projection == null) return@withContext null
        captureLock.withLock {
            val reader = imageReader ?: return@withContext null
            var image = reader.acquireLatestImage()
            var attempts = 0
            while (image == null && attempts < 12) {
                delay(80)
                image = reader.acquireLatestImage()
                attempts++
            }
            if (image == null) return@withContext null
            image.use { frame ->
                val plane = frame.planes.firstOrNull() ?: return@withContext null
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val paddedWidth = rowStride / pixelStride
                if (paddedWidth <= 0) return@withContext null
                val padded = Bitmap.createBitmap(paddedWidth, frame.height, Bitmap.Config.ARGB_8888)
                padded.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(padded, 0, 0, minOf(width, paddedWidth), frame.height)
                if (cropped !== padded) padded.recycle()
                cropped
            }
        }
    }

    private fun releaseProjection() {
        isActive = false
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { projection?.stop() }
        virtualDisplay = null
        imageReader = null
        projection = null
    }

    override fun onDestroy() {
        releaseProjection()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "ai.dika.dai.capture.START"
        const val ACTION_STOP = "ai.dika.dai.capture.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        @Volatile
        private var instance: ScreenCaptureService? = null

        @Volatile
        var isActive: Boolean = false
            private set

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, ScreenCaptureService::class.java).setAction(ACTION_STOP)
                )
            }
        }

        suspend fun grabFrame(): Bitmap? = instance?.grab()
    }
}
