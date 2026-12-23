package io.github.xmrsinnerm.screenmirror.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.HardwareBuffer
import android.media.Image
import android.util.Log
import android.view.Surface
import io.github.xmrsinnerm.screenmirror.MirrorHub

/**
 * Draws mirrored phone frames onto any [Surface] (the Car App surface, or a SurfaceView in an
 * activity shown on the car display), letterboxed into the visible area, and maps surface
 * coordinates back to phone coordinates.
 *
 * Frames arrive on the capture thread; surface changes arrive on the main thread. All surface
 * access is guarded by [lock].
 */
class SurfaceFrameDrawer(private val idleText: String) {

    private companion object {
        const val TAG = "SurfaceFrameDrawer"
    }

    private val lock = Any()
    private var surface: Surface? = null
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var visibleArea: Rect? = null

    // The frame currently on screen. Kept open until the next one is posted so the GPU never
    // samples a buffer that ImageReader has already recycled.
    private var shownImage: Image? = null
    private var shownBuffer: HardwareBuffer? = null
    private var shownBitmap: Bitmap? = null

    /** Where the last frame was drawn, in surface pixels. */
    @Volatile
    private var frameRect = RectF()

    private val framePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    fun setSurface(s: Surface?, width: Int, height: Int, dpi: Int) {
        synchronized(lock) {
            if (s == null) releaseFrameLocked()
            surface = s
            surfaceWidth = width
            surfaceHeight = height
            textPaint.textSize = dpi / 160f * 24f
        }
        if (s != null && !MirrorHub.state.active) drawIdle()
    }

    fun setVisibleArea(area: Rect?) {
        synchronized(lock) { visibleArea = area?.let { Rect(it) } }
        if (!MirrorHub.state.active) drawIdle()
    }

    /** Capture thread. Takes ownership of [image]. */
    fun drawFrame(image: Image) {
        synchronized(lock) {
            val s = surface
            if (s == null || !s.isValid) {
                image.close()
                return
            }
            val buffer = image.hardwareBuffer
            val bitmap = buffer?.let { Bitmap.wrapHardwareBuffer(it, null) }
            if (buffer == null || bitmap == null) {
                buffer?.close()
                image.close()
                return
            }
            val dst = fitRect(image.width, image.height)
            val posted = withCanvas(s) { canvas ->
                canvas.drawColor(Color.BLACK)
                canvas.drawBitmap(bitmap, null, dst, framePaint)
            }
            releaseFrameLocked()
            if (posted) {
                shownImage = image
                shownBuffer = buffer
                shownBitmap = bitmap
                frameRect = dst
            } else {
                bitmap.recycle()
                buffer.close()
                image.close()
            }
        }
    }

    fun releaseFrame() = synchronized(lock) { releaseFrameLocked() }

    private fun releaseFrameLocked() {
        shownBitmap?.recycle()
        shownBuffer?.close()
        shownImage?.close()
        shownBitmap = null
        shownBuffer = null
        shownImage = null
    }

    fun drawIdle() {
        synchronized(lock) {
            releaseFrameLocked()
            val s = surface ?: return
            if (!s.isValid) return
            frameRect = RectF()
            val area = drawArea()
            withCanvas(s) { canvas ->
                canvas.drawColor(Color.BLACK)
                val y = area.exactCenterY() - (textPaint.descent() + textPaint.ascent()) / 2
                canvas.drawText(idleText, area.exactCenterX(), y, textPaint)
            }
        }
    }

    private inline fun withCanvas(s: Surface, block: (Canvas) -> Unit): Boolean {
        val canvas = try {
            s.lockHardwareCanvas()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not lock surface", e)
            return false
        }
        try {
            block(canvas)
        } finally {
            try {
                s.unlockCanvasAndPost(canvas)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not post to surface", e)
                return false
            }
        }
        return true
    }

    /** The part of the surface not covered by the host's own UI. */
    private fun drawArea(): Rect {
        val v = visibleArea
        return if (v != null && !v.isEmpty) v else Rect(0, 0, surfaceWidth, surfaceHeight)
    }

    /** Largest rect with the frame's aspect ratio that fits, centred, in the visible area. */
    private fun fitRect(frameW: Int, frameH: Int): RectF {
        val area = drawArea()
        val scale = minOf(area.width().toFloat() / frameW, area.height().toFloat() / frameH)
        val w = frameW * scale
        val h = frameH * scale
        val left = area.left + (area.width() - w) / 2
        val top = area.top + (area.height() - h) / 2
        return RectF(left, top, left + w, top + h)
    }

    /** Surface pixels -> phone screen pixels, or null if outside the mirrored image. */
    fun toPhone(x: Float, y: Float, clamp: Boolean): PointF? {
        val r = frameRect
        val st = MirrorHub.state
        if (r.isEmpty || !st.active) return null
        if (!clamp && !r.contains(x, y)) return null
        val px = ((x - r.left) / r.width()).coerceIn(0f, 1f) * st.phoneWidth
        val py = ((y - r.top) / r.height()).coerceIn(0f, 1f) * st.phoneHeight
        return PointF(px, py)
    }
}
