package io.github.xmrsinnerm.screenmirror.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import android.util.Size
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import io.github.xmrsinnerm.screenmirror.MainActivity
import io.github.xmrsinnerm.screenmirror.MirrorHub
import io.github.xmrsinnerm.screenmirror.R
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Foreground service that owns the MediaProjection. The phone screen is mirrored into a
 * VirtualDisplay backed by an ImageReader; each frame is handed to [MirrorHub], which draws it
 * onto the Android Auto surface.
 */
class ScreenCaptureService : Service() {

    companion object {
        private const val TAG = "ScreenCapture"
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_DATA = "data"
        private const val CHANNEL_ID = "mirror"
        private const val NOTIFICATION_ID = 1

        /** Longest side of the captured frame. Car displays rarely exceed 1920 px wide. */
        private const val MAX_CAPTURE_EDGE = 1280

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ScreenCaptureService::class.java).setAction(ACTION_STOP)
            )
        }
    }

    private lateinit var captureThread: HandlerThread
    private lateinit var captureHandler: Handler

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureSize = Size(0, 0)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.i(TAG, "Projection stopped by the system or user")
            stopSelf()
        }

        // Android 14+: called when the captured content changes size (e.g. single-app capture).
        override fun onCapturedContentResize(width: Int, height: Int) {
            captureHandler.post { applySize(Size(width, height)) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        captureThread = HandlerThread("mirror-capture").apply { start() }
        captureHandler = Handler(captureThread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
                if (data == null) {
                    stopSelf()
                } else {
                    // Must be in the foreground with the mediaProjection type *before*
                    // getMediaProjection() on Android 10+ (enforced on 14+).
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        buildNotification(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
                    )
                    startProjection(resultCode, data)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        if (projection != null) return // Android 14+ consent tokens are single use.
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = mpm.getMediaProjection(resultCode, data) ?: run { stopSelf(); return }
        projection = mp
        mp.registerCallback(projectionCallback, captureHandler)

        val screen = phoneScreenSize()
        val size = scaledCaptureSize(screen)
        val reader = newReader(size)
        imageReader = reader
        captureSize = size
        virtualDisplay = mp.createVirtualDisplay(
            "ScreenMirror",
            size.width,
            size.height,
            resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            captureHandler,
        )
        MirrorHub.updateState(MirrorHub.CaptureState(true, screen.width, screen.height))
        Log.i(TAG, "Capturing ${size.width}x${size.height} from ${screen.width}x${screen.height}")
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Rotation: re-size the virtual display so the mirrored image keeps the right aspect.
        if (projection != null) {
            captureHandler.post {
                val screen = phoneScreenSize()
                applySize(screen)
                MirrorHub.updateState(MirrorHub.CaptureState(true, screen.width, screen.height))
            }
        }
    }

    /** Runs on the capture thread. */
    private fun applySize(contentSize: Size) {
        val vd = virtualDisplay ?: return
        val size = scaledCaptureSize(contentSize)
        if (size == captureSize) return
        val old = imageReader
        val reader = newReader(size)
        vd.resize(size.width, size.height, resources.displayMetrics.densityDpi)
        vd.surface = reader.surface
        imageReader = reader
        captureSize = size
        MirrorHub.dropFrames()
        old?.close()
    }

    private fun newReader(size: Size): ImageReader {
        val reader = ImageReader.newInstance(
            size.width,
            size.height,
            PixelFormat.RGBA_8888,
            3,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
        )
        reader.setOnImageAvailableListener({ r ->
            val image = try {
                r.acquireLatestImage()
            } catch (e: IllegalStateException) {
                null // The renderer is still holding the max number of images; skip this frame.
            }
            if (image != null) MirrorHub.onFrame(image)
        }, captureHandler)
        return reader
    }

    private fun phoneScreenSize(): Size {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.maximumWindowMetrics.bounds
            Size(b.width(), b.height())
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            Size(dm.widthPixels, dm.heightPixels)
        }
    }

    private fun scaledCaptureSize(src: Size): Size {
        val longest = max(src.width, src.height)
        if (longest <= MAX_CAPTURE_EDGE) return Size(src.width.even(), src.height.even())
        val scale = MAX_CAPTURE_EDGE.toFloat() / longest
        return Size((src.width * scale).roundToInt().even(), (src.height * scale).roundToInt().even())
    }

    private fun Int.even() = max(2, this and 1.inv())

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mirror)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.safety_title))
            .setContentIntent(openApp)
            .addAction(0, getString(R.string.stop_mirroring), stop)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        val vd = virtualDisplay
        val reader = imageReader
        val mp = projection
        virtualDisplay = null
        imageReader = null
        projection = null
        captureHandler.post {
            MirrorHub.dropFrames()
            vd?.release()
            reader?.close()
            mp?.unregisterCallback(projectionCallback)
            mp?.stop()
            captureThread.quitSafely()
        }
        MirrorHub.updateState(MirrorHub.CaptureState())
        super.onDestroy()
    }
}
