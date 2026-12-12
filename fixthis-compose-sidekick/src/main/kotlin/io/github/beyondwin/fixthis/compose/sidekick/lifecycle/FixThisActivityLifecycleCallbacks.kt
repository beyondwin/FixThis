package io.github.beyondwin.fixthis.compose.sidekick.lifecycle

import android.app.Activity
import android.app.Application
import android.os.Bundle
import io.github.beyondwin.fixthis.compose.sidekick.overlay.FixThisConnectionStatusHostLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger

class FixThisActivityLifecycleCallbacks : Application.ActivityLifecycleCallbacks {
    private val resumedCounter = AtomicInteger(0)

    // Bridge startup runs on IO and can finish after the first resume.
    // Keep a single weak reference here so a late bridge observes that resume.
    private val lastResumed = LastResumedActivity()

    fun isAppForeground(): Boolean = resumedCounter.get() > 0

    fun lastResumedActivity(): Activity? = lastResumed.get()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) {
        resumedCounter.incrementAndGet()
        lastResumed.record(activity)
        FixThisConnectionStatusHostLayout.attachTo(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        decrementResumedCounter()
        FixThisConnectionStatusHostLayout.detachFrom(activity)
    }

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        FixThisConnectionStatusHostLayout.detachFrom(activity)
        lastResumed.clearIfDestroyed(activity)
    }

    private fun decrementResumedCounter() {
        while (true) {
            val current = resumedCounter.get()
            val next = if (current > 0) current - 1 else 0
            if (resumedCounter.compareAndSet(current, next)) return
        }
    }
}

internal class LastResumedActivity {
    private val reference = MutableStateFlow<WeakReference<Activity>?>(null)

    fun get(): Activity? = reference.value?.get()

    fun record(activity: Activity) {
        reference.value = WeakReference(activity)
    }

    fun clearIfDestroyed(activity: Activity) {
        reference.update { current -> if (current?.get() === activity) null else current }
    }
}
