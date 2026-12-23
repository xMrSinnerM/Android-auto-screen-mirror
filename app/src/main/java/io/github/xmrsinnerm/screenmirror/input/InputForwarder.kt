package io.github.xmrsinnerm.screenmirror.input

import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import io.github.xmrsinnerm.screenmirror.MirrorHub

/**
 * Turns Car App Library surface gestures into phone gestures.
 *
 * The car only reports taps with a position. Scrolls and flings come as deltas, so they are
 * replayed as swipes that start from the last tapped point (or the screen centre).
 * Scroll deltas are batched for a short time so we do not flood the gesture dispatcher.
 */
class InputForwarder(
    /** Maps car surface pixels to phone pixels; null when outside the mirrored image. */
    private val toPhone: (x: Float, y: Float, clamp: Boolean) -> PointF?,
) {
    private companion object {
        const val SCROLL_BATCH_MS = 60L
        const val SCROLL_SWIPE_MS = 180L
        const val FLING_SWIPE_MS = 80L
        const val FLING_DISTANCE_SECONDS = 0.08f
    }

    private val handler = Handler(Looper.getMainLooper())
    private var anchor: PointF? = null
    private var pendingDx = 0f
    private var pendingDy = 0f

    private val flushScroll = Runnable {
        val dx = pendingDx
        val dy = pendingDy
        pendingDx = 0f
        pendingDy = 0f
        swipeBy(-dx, -dy, SCROLL_SWIPE_MS)
    }

    fun onClick(x: Float, y: Float) {
        val p = toPhone(x, y, false) ?: return
        anchor = p
        TouchInjectionService.instance?.tap(p.x, p.y)
    }

    /** distanceX/Y: how far the content should move, in car pixels (old minus new position). */
    fun onScroll(distanceX: Float, distanceY: Float) {
        val scale = carToPhoneScale() ?: return
        pendingDx += distanceX * scale
        pendingDy += distanceY * scale
        handler.removeCallbacks(flushScroll)
        handler.postDelayed(flushScroll, SCROLL_BATCH_MS)
    }

    fun onFling(velocityX: Float, velocityY: Float) {
        val scale = carToPhoneScale() ?: return
        handler.removeCallbacks(flushScroll)
        flushScroll.run()
        swipeBy(
            velocityX * scale * FLING_DISTANCE_SECONDS,
            velocityY * scale * FLING_DISTANCE_SECONDS,
            FLING_SWIPE_MS,
        )
    }

    fun cancel() = handler.removeCallbacks(flushScroll)

    private fun swipeBy(dx: Float, dy: Float, durationMs: Long) {
        if (dx == 0f && dy == 0f) return
        val st = MirrorHub.state
        if (!st.active) return
        val start = anchor ?: PointF(st.phoneWidth / 2f, st.phoneHeight / 2f)
        val endX = (start.x + dx).coerceIn(1f, st.phoneWidth - 1f)
        val endY = (start.y + dy).coerceIn(1f, st.phoneHeight - 1f)
        TouchInjectionService.instance?.swipe(start.x, start.y, endX, endY, durationMs)
    }

    /** Phone pixels per car pixel, derived from where the frame is drawn. */
    private fun carToPhoneScale(): Float? {
        val a = toPhone(0f, 0f, true) ?: return null
        val b = toPhone(1000f, 0f, true) ?: return null
        // Both points are clamped to the frame; fall back to a vertical probe if needed.
        val dx = b.x - a.x
        return if (dx > 0f) dx / 1000f else {
            val c = toPhone(0f, 1000f, true) ?: return null
            (c.y - a.y).takeIf { it > 0f }?.div(1000f)
        }
    }
}
