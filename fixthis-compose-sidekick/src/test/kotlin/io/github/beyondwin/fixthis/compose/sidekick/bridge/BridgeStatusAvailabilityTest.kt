package io.github.beyondwin.fixthis.compose.sidekick.bridge

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import io.github.beyondwin.fixthis.compose.sidekick.lifecycle.FixThisActivityLifecycleCallbacks
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

@RunWith(RobolectricTestRunner::class)
class BridgeStatusAvailabilityTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `legacy constructor populates new fields with null`() {
        val status = BridgeStatus(
            activity = "MainActivity",
            rootsCount = 1,
            sidekickVersion = "1",
            bridgeProtocolVersion = "1",
            sourceIndexAvailable = true,
        )
        assertNull(status.screenInteractive)
        assertNull(status.keyguardLocked)
        assertNull(status.appForeground)
        assertNull(status.pictureInPicture)
    }

    @Test
    fun `serializing populated status emits availability fields`() {
        val status = BridgeStatus(
            activity = "MainActivity",
            rootsCount = 2,
            sidekickVersion = "1",
            bridgeProtocolVersion = "1",
            sourceIndexAvailable = true,
            capabilities = BridgeCapabilities(),
            screenInteractive = true,
            keyguardLocked = false,
            appForeground = true,
            pictureInPicture = false,
        )
        val text = json.encodeToString(BridgeStatus.serializer(), status)
        assertTrue(text.contains("\"screenInteractive\":true"))
        assertTrue(text.contains("\"keyguardLocked\":false"))
        assertTrue(text.contains("\"appForeground\":true"))
        assertTrue(text.contains("\"pictureInPicture\":false"))
    }

    @Test
    fun `deserializing legacy payload yields null availability fields`() {
        val legacy = """
            {
              "activity": "MainActivity",
              "rootsCount": 1,
              "sidekickVersion": "1",
              "bridgeProtocolVersion": "1",
              "sourceIndexAvailable": true
            }
        """.trimIndent()
        val status = json.decodeFromString(BridgeStatus.serializer(), legacy)
        assertEquals("MainActivity", status.activity)
        assertNull(status.screenInteractive)
        assertNull(status.keyguardLocked)
        assertNull(status.appForeground)
        assertNull(status.pictureInPicture)
    }

    @Test
    fun `runtime status reports sidekick build epoch`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val lifecycle = FixThisActivityLifecycleCallbacks()

        val environment = AndroidBridgeEnvironment(
            context = app,
            sidekickVersion = "test",
            lifecycleCallbacks = lifecycle,
        )

        val status = environment.status()
        assertNotNull("sidekickBuildEpochMs must be set", status.sidekickBuildEpochMs)
        assertTrue("sidekickBuildEpochMs must be positive", status.sidekickBuildEpochMs!! > 0L)
    }

    @Test
    fun `late bridge observes the first resume and tracks replacement and destruction`() = runBlocking {
        val lifecycle = FixThisActivityLifecycleCallbacks()
        val first = Robolectric.buildActivity(Activity::class.java).setup().get()
        lifecycle.onActivityResumed(first)
        val environment = AndroidBridgeEnvironment(
            context = ApplicationProvider.getApplicationContext(),
            sidekickVersion = "test",
            lifecycleCallbacks = lifecycle,
        )

        assertEquals(first.javaClass.name, environment.status().activity)
        lifecycle.onActivityPaused(first)
        val next = Robolectric.buildActivity(Activity::class.java).setup().get()
        lifecycle.onActivityResumed(next)
        lifecycle.onActivityDestroyed(first)
        assertEquals(next, lifecycle.lastResumedActivity())
        assertEquals(next.javaClass.name, environment.inspectCurrentScreen().activity)
        lifecycle.onActivityPaused(next)
        lifecycle.onActivityDestroyed(next)
        assertNull(lifecycle.lastResumedActivity())
        assertNull(environment.status().activity)
    }

    @Test
    fun `runtime status reports availability from collaborators`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val powerManager = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val keyguardManager = app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val shadowPower = Shadows.shadowOf(powerManager)
        val shadowKeyguard = Shadows.shadowOf(keyguardManager)
        shadowPower.setIsInteractive(false)
        shadowKeyguard.setKeyguardLocked(true)

        val lifecycle = FixThisActivityLifecycleCallbacks()
        val controller = Robolectric.buildActivity(Activity::class.java)
        val activity = controller.get()
        lifecycle.onActivityResumed(activity)

        val environment = AndroidBridgeEnvironment(
            context = app,
            sidekickVersion = "test",
            lifecycleCallbacks = lifecycle,
        )

        val status = environment.status()
        assertEquals(false, status.screenInteractive)
        assertEquals(true, status.keyguardLocked)
        assertEquals(true, status.appForeground)
        assertNotNull(status.pictureInPicture)
    }
}
