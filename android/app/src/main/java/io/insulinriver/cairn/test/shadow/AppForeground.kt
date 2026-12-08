package io.insulinriver.cairn.test.shadow

import android.app.Activity
import android.app.Application
import java.util.concurrent.atomic.AtomicInteger

/**
 * Started-activity count. A convenience only: a blocked model call still fails closed.
 * Registered from the application, not from a foreground service.
 */
object AppForeground {
    private val started = AtomicInteger(0)
    @Volatile private var installed = false

    fun isOpen(): Boolean = started.get() > 0

    fun onStarted() {
        started.incrementAndGet()
    }

    fun onStopped() {
        started.updateAndGet { (it - 1).coerceAtLeast(0) }
    }

    fun install(app: Application) {
        if (installed) return
        installed = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = onStarted()
            override fun onActivityStopped(activity: Activity) = onStopped()
            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    fun resetForTest() {
        started.set(0)
        installed = false
    }
}
