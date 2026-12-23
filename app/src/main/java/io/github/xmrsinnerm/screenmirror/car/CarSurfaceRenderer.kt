package io.github.xmrsinnerm.screenmirror.car

import android.content.Context
import android.graphics.Rect
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import io.github.xmrsinnerm.screenmirror.MirrorHub
import io.github.xmrsinnerm.screenmirror.R
import io.github.xmrsinnerm.screenmirror.input.InputForwarder
import io.github.xmrsinnerm.screenmirror.render.SurfaceFrameDrawer

/**
 * Car App Library surface: draws mirrored frames via [SurfaceFrameDrawer] and forwards car
 * gestures to the phone.
 */
class CarSurfaceRenderer(context: Context) : SurfaceCallback {

    val drawer = SurfaceFrameDrawer(context.getString(R.string.car_waiting))
    private val input = InputForwarder(drawer::toPhone)

    private val stateListener: () -> Unit = {
        if (!MirrorHub.state.active) drawer.drawIdle()
    }

    init {
        MirrorHub.addListener(stateListener)
    }

    fun release() {
        MirrorHub.removeListener(stateListener)
        input.cancel()
        drawer.setSurface(null, 0, 0, 160)
    }

    override fun onSurfaceAvailable(container: SurfaceContainer) =
        drawer.setSurface(container.surface, container.width, container.height, container.dpi)

    override fun onVisibleAreaChanged(visibleArea: Rect) = drawer.setVisibleArea(visibleArea)

    override fun onStableAreaChanged(stableArea: Rect) = Unit

    override fun onSurfaceDestroyed(container: SurfaceContainer) =
        drawer.setSurface(null, 0, 0, 160)

    // Requires car host API level 5+.
    override fun onClick(x: Float, y: Float) = input.onClick(x, y)

    override fun onScroll(distanceX: Float, distanceY: Float) = input.onScroll(distanceX, distanceY)

    override fun onFling(velocityX: Float, velocityY: Float) = input.onFling(velocityX, velocityY)
}
