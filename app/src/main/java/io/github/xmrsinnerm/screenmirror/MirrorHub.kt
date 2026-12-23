package io.github.xmrsinnerm.screenmirror

import android.media.Image
import android.os.Handler
import android.os.Looper
import io.github.xmrsinnerm.screenmirror.render.SurfaceFrameDrawer
import java.util.concurrent.CopyOnWriteArraySet

/**
 * In-process meeting point between the phone side (screen capture service) and the car side
 * (Car App session that owns the Android Auto drawing surface). Both live in the same process,
 * so a simple singleton is enough.
 */
object MirrorHub {

    /** Phone capture state. Width/height are the phone's real screen size in pixels. */
    data class CaptureState(
        val active: Boolean = false,
        val phoneWidth: Int = 0,
        val phoneHeight: Int = 0,
    )

    @Volatile
    var state: CaptureState = CaptureState()
        private set

    /** Where frames go: the car surface currently on screen, if any. */
    @Volatile
    var renderer: SurfaceFrameDrawer? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    fun updateState(newState: CaptureState) {
        state = newState
        mainHandler.post { listeners.forEach { it() } }
    }

    /** Listeners are always invoked on the main thread. */
    fun addListener(listener: () -> Unit) = listeners.add(listener)

    fun removeListener(listener: () -> Unit) = listeners.remove(listener)

    /** Called on the capture thread for every new frame. Takes ownership of [image]. */
    fun onFrame(image: Image) {
        val r = renderer
        if (r == null) image.close() else r.drawFrame(image)
    }

    /** Ask the renderer to release any frame it still holds (before an ImageReader is closed). */
    fun dropFrames() {
        renderer?.releaseFrame()
    }
}
