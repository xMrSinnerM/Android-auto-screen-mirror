package io.github.xmrsinnerm.screenmirror.car

import android.content.Intent
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.xmrsinnerm.screenmirror.MainActivity
import io.github.xmrsinnerm.screenmirror.MirrorHub
import io.github.xmrsinnerm.screenmirror.R
import io.github.xmrsinnerm.screenmirror.capture.ScreenCaptureService

/**
 * The only screen on the car. The NavigationTemplate gives the app the full map surface, which
 * [CarSurfaceRenderer] fills with the mirrored phone screen. The host draws an action strip on top.
 */
class MirrorScreen(carContext: CarContext) : Screen(carContext) {

    private val stateListener: () -> Unit = { invalidate() }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                MirrorHub.addListener(stateListener)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                MirrorHub.removeListener(stateListener)
            }
        })
    }

    override fun onGetTemplate(): Template {
        val active = MirrorHub.state.active
        val mainAction = if (active) {
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_action_stop))
                .setOnClickListener { ScreenCaptureService.stop(carContext) }
                .build()
        } else {
            Action.Builder()
                .setTitle(carContext.getString(R.string.car_action_start))
                .setOnClickListener(::openPhoneApp)
                .build()
        }

        val builder = NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().addAction(mainAction).build())

        // Scroll/fling events on the surface are delivered in pan mode, which needs API level 2+.
        if (carContext.carAppApiLevel >= 2) {
            builder.setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
            builder.setPanModeListener { }
        }
        return builder.build()
    }

    private fun openPhoneApp() {
        // Screen capture consent has to be given on the phone. Background activity starts may be
        // blocked on some Android versions, so we also tell the driver to look at the phone.
        try {
            carContext.applicationContext.startActivity(
                Intent(carContext, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(MainActivity.EXTRA_AUTO_START, true)
            )
        } catch (e: RuntimeException) {
            // Ignored: the toast below still tells the user what to do.
        }
        CarToast.makeText(carContext, R.string.car_toast_check_phone, CarToast.LENGTH_LONG).show()
    }
}
