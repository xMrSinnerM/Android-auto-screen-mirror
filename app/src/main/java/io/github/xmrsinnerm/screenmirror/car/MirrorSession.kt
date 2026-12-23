package io.github.xmrsinnerm.screenmirror.car

import android.content.Intent
import androidx.car.app.AppManager
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.github.xmrsinnerm.screenmirror.MirrorHub

class MirrorSession : Session() {

    private var renderer: CarSurfaceRenderer? = null

    override fun onCreateScreen(intent: Intent): Screen {
        val r = CarSurfaceRenderer(carContext)
        renderer = r
        MirrorHub.renderer = r.drawer
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(r)

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (MirrorHub.renderer === r.drawer) MirrorHub.renderer = null
                r.release()
                renderer = null
            }
        })
        return MirrorScreen(carContext)
    }
}
