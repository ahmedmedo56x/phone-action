package me.phone.action.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

object ScreenCaptureState {
    data class Snapshot(
        val active: Boolean = false,
        val capturing: Boolean = false,
        val hasFrame: Boolean = false,
        val imageBase64: String? = null,
        val capturedAt: Long? = null,
        val error: String? = null
    )

    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state

    fun markCapturing() {
        _state.value = Snapshot(active = true, capturing = true)
    }

    fun onFrame(base64: String) {
        _state.value = Snapshot(
            active = true,
            capturing = false,
            hasFrame = true,
            imageBase64 = base64,
            capturedAt = System.currentTimeMillis()
        )
    }

    fun onError(message: String) {
        _state.value = Snapshot(active = false, capturing = false, hasFrame = false, error = message)
    }

    fun clearSession() {
        _state.value = Snapshot()
    }
}

/**
 * Short-lived foreground service that performs a single user-consented MediaProjection capture.
 * It never persists images to disk and stops projection immediately after capturing one frame.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            cleanup()
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent == null) {
            ScreenCaptureState.onError("Capture session missing data.")
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ScreenCaptureState.onError("Screen capture permission was not granted.")
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()

        try {
            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = projectionManager.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                throw IllegalStateException("MediaProjection could not be created.")
            }
            mediaProjection = projection

            // Android 14+ requires callback registration before creating virtual display
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    cleanup()
                }
            }, handler)

            captureSingleFrame()
        } catch (e: Exception) {
            ScreenCaptureState.onError("Could not start screen capture: ${e.message}")
            cleanup()
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val channelId = "screen_capture"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Screen capture", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Phone Action screen capture")
            .setContentText("Capturing one frame for screen assistance.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                1002,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(1002, notification)
        }
    }

    private fun captureSingleFrame() {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.coerceAtMost(1080)
        val height = (metrics.heightPixels.toFloat() * (width.toFloat() / metrics.widthPixels)).toInt().coerceAtLeast(1)
        val densityDpi = metrics.densityDpi

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        val projection = mediaProjection ?: throw IllegalStateException("No projection")

        virtualDisplay = projection.createVirtualDisplay(
            "PhoneActionCapture",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )

        reader.setOnImageAvailableListener({ r ->
            if (finished) return@setOnImageAvailableListener
            val image = try { r.acquireLatestImage() } catch (e: Exception) { null }
            if (image != null) {
                try {
                    val plane = image.planes[0]
                    val buffer: ByteBuffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val paddedWidth = width + rowPadding / pixelStride

                    val paddedBitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                    buffer.rewind()
                    paddedBitmap.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, width, height)
                    paddedBitmap.recycle()

                    val baos = ByteArrayOutputStream()
                    cropped.compress(Bitmap.CompressFormat.JPEG, 75, baos)
                    val byteArray = baos.toByteArray()
                    cropped.recycle()
                    val b64 = android.util.Base64.encodeToString(byteArray, android.util.Base64.NO_WRAP)

                    ScreenCaptureState.onFrame(b64)
                    cleanup()
                    stopSelf()
                } catch (e: Exception) {
                    ScreenCaptureState.onError("Failed to decode screen frame: ${e.message}")
                    cleanup()
                    stopSelf()
                } finally {
                    image.close()
                }
            }
        }, handler)

        // Timeout safety after 6 seconds
        handler.postDelayed({
            if (!finished && !ScreenCaptureState.state.value.hasFrame) {
                ScreenCaptureState.onError("Timed out waiting for screen frame. Screen may be protected (FLAG_SECURE) or blank.")
                cleanup()
                stopSelf()
            }
        }, 6000)
    }

    private fun cleanup() {
        if (finished) return
        finished = true
        try { virtualDisplay?.release() } catch (e: Exception) { }
        try { imageReader?.close() } catch (e: Exception) { }
        try { mediaProjection?.stop() } catch (e: Exception) { }
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "me.phone.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
    }
}
