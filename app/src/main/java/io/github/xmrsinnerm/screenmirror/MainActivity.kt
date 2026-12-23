package io.github.xmrsinnerm.screenmirror

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.github.xmrsinnerm.screenmirror.capture.ScreenCaptureService
import io.github.xmrsinnerm.screenmirror.input.TouchInjectionService

/** Phone-side controls: safety notice, capture consent, start/stop, and touch-input setup. */
class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_AUTO_START = "autoStart"
        private const val PREFS = "prefs"
        private const val KEY_SAFETY_ACCEPTED = "safetyAccepted"
    }

    private lateinit var status: TextView
    private lateinit var touchStatus: TextView
    private lateinit var startButton: Button
    private lateinit var stopButton: Button

    private val stateListener: () -> Unit = { render() }

    private val captureConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                ScreenCaptureService.start(this, result.resultCode, data)
            }
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // The foreground service works without it; the notification is just hidden.
            requestCapture()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad, pad, pad)
        }
        fun text(size: Float) = TextView(this).apply {
            textSize = size
            setPadding(0, pad / 2, 0, pad / 2)
        }.also { root.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        fun button(label: Int, onClick: () -> Unit) = Button(this).apply {
            setText(label)
            setOnClickListener { onClick() }
        }.also { root.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }

        text(20f).setText(R.string.safety_title)
        text(14f).setText(R.string.safety_body)
        status = text(16f)
        startButton = button(R.string.start_mirroring) { onStartClicked() }
        stopButton = button(R.string.stop_mirroring) { ScreenCaptureService.stop(this) }
        touchStatus = text(14f)
        if (BuildConfig.TOUCH_INPUT) {
            button(R.string.enable_touch) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        setContentView(root)

        if (intent?.getBooleanExtra(EXTRA_AUTO_START, false) == true) onStartClicked()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_AUTO_START, false)) onStartClicked()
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
        status.setText(if (active) R.string.status_running else R.string.status_idle)
        startButton.isEnabled = !active
        stopButton.isEnabled = active
        touchStatus.setText(
            when {
                !BuildConfig.TOUCH_INPUT -> R.string.touch_lite
                TouchInjectionService.isEnabled(this) -> R.string.touch_on
                else -> R.string.touch_off
            }
        )
    }

    private fun onStartClicked() {
        if (MirrorHub.state.active) return
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SAFETY_ACCEPTED, false)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.safety_title)
                .setMessage(R.string.safety_body)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    prefs.edit().putBoolean(KEY_SAFETY_ACCEPTED, true).apply()
                    onStartClicked()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestCapture()
        }
    }

    private fun requestCapture() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Ask for the whole screen rather than a single app.
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        captureConsent.launch(intent)
    }
}
