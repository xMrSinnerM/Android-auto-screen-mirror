package io.github.xmrsinnerm.screenmirror.parked

import android.app.Activity
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.xmrsinnerm.screenmirror.MirrorHub
import io.github.xmrsinnerm.screenmirror.R
import io.github.xmrsinnerm.screenmirror.capture.ScreenCaptureService
import io.github.xmrsinnerm.screenmirror.render.SurfaceFrameDrawer

/**
 * Activity that Android Auto shows on the car display as a parked app. It fills a SurfaceView
 * with the mirrored phone screen. Taps on it are not forwarded to the phone in this flavor.
 */
class CarDisplayActivity : AppCompatActivity(), SurfaceHolder.Callback {

    private lateinit var drawer: SurfaceFrameDrawer
    private lateinit var startButton: Button

    private val stateListener: () -> Unit = { render() }

    private val captureConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                ScreenCaptureService.start(this, result.resultCode, data)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawer = SurfaceFrameDrawer(getString(R.string.parked_waiting))

        val surfaceView = SurfaceView(this).apply { holder.addCallback(this@CarDisplayActivity) }
        startButton = Button(this).apply {
            setText(R.string.start_mirroring)
            setOnClickListener { requestCapture() }
        }
        val root = FrameLayout(this).apply {
            addView(surfaceView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(
                startButton,
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                    .apply { bottomMargin = (24 * resources.displayMetrics.density).toInt() },
            )
        }
        setContentView(root)
        enterFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterFullscreen()
    }

    /**
     * Draw edge to edge and ask to hide the system bars on the car display. Android Auto decides
     * how much of its own UI it actually hides; a swipe from the edge shows the bars briefly.
     */
    private fun enterFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        }
    }

    override fun onStart() {
        super.onStart()
        MirrorHub.addListener(stateListener)
        render()
    }

    override fun onStop() {
        MirrorHub.removeListener(stateListener)
        super.onStop()
    }

    private fun render() {
        val active = MirrorHub.state.active
        startButton.visibility = if (active) View.GONE else View.VISIBLE
        if (!active) drawer.drawIdle()
    }

    private fun requestCapture() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        // minSdk for this flavor is 35, so the whole-screen config is always available.
        captureConsent.launch(
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        )
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        drawer.setSurface(holder.surface, width, height, resources.displayMetrics.densityDpi)
        MirrorHub.renderer = drawer
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (MirrorHub.renderer === drawer) MirrorHub.renderer = null
        drawer.setSurface(null, 0, 0, 160)
    }
}
