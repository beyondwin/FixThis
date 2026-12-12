package io.github.beyondwin.fixthis.compose.sidekick.bridge

import android.app.Activity
import io.github.beyondwin.fixthis.compose.sidekick.lifecycle.LastResumedActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FixThisBridgeRuntimeTest {

    @Test
    fun onActivityResumedAndDestroyedAreSequencedAcrossThreads() = runBlocking {
        val current = LastResumedActivity()
        val activities = (0 until 100).map { object : Activity() {} }
        activities.map { activity ->
            async(Dispatchers.Default) {
                current.record(activity)
                current.clearIfDestroyed(activity)
            }
        }.awaitAll()
        assertNull(current.get())
    }
}
