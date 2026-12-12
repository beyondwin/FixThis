package io.github.beyondwin.fixthis.compose.sidekick.bridge

import android.app.Activity
import androidx.test.core.app.ApplicationProvider
import io.github.beyondwin.fixthis.compose.sidekick.lifecycle.FixThisActivityLifecycleCallbacks
import io.github.beyondwin.fixthis.compose.sidekick.screenshot.PixelCopyRequester
import io.github.beyondwin.fixthis.compose.sidekick.screenshot.ScreenshotCapturer
import io.github.beyondwin.fixthis.compose.sidekick.screenshot.ScreenshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.FileNotFoundException

@RunWith(RobolectricTestRunner::class)
class BridgeAssetPolicyTest {
    @Test
    fun validUtf8BoundaryAndMalformedIndexAreDistinguishable() {
        val limit = 4 * 1024 * 1024
        val base = """{"entries":[],"sourceRoot":{"projectDir":"한글"}}"""
        for (size in listOf(limit - 1, limit, limit + 1)) {
            val asset = base + " ".repeat(size - base.toByteArray().size)
            val result = readSourceIndexAsset { asset.byteInputStream() }
            assertEquals(size <= limit, result.sourceIndexAvailable)
            if (size > limit) assertTrue(result.sourceIndexError.orEmpty().contains("exceeds"))
        }
        val invalid = readSourceIndexAsset { "{".byteInputStream() }
        assertTrue(!invalid.sourceIndexAvailable && invalid.sourceIndexError != null)
    }

    @Test
    fun metadataOnlyAndPrePolicyBuildsAreSupported() {
        for (include in listOf(true, false)) {
            val enabled = screenshotsEnabled { name ->
                if (!name.endsWith("build-info.json")) throw FileNotFoundException()
                """{"includeScreenshots":$include,"redactEditableText":false}""".byteInputStream()
            }
            assertEquals(include, enabled)
        }
        assertTrue(screenshotsEnabled { throw FileNotFoundException() })
    }

    @Test
    fun disabledCaptureLeavesNoImageInCurrentOrLastSnapshot() = runBlocking {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val lifecycle = FixThisActivityLifecycleCallbacks()
        lifecycle.onActivityResumed(activity)
        for (disabled in listOf(true, false)) {
            var copies = 0
            val environment = AndroidBridgeEnvironment(
                context = ApplicationProvider.getApplicationContext(),
                sidekickVersion = "test",
                lifecycleCallbacks = lifecycle,
                mainDispatcher = Dispatchers.Unconfined,
                screenshotCapturer = ScreenshotCapturer(
                    store = ScreenshotStore(activity),
                    mainDispatcher = Dispatchers.Unconfined,
                    pixelCopyRequester = PixelCopyRequester { _, _, complete, _ ->
                        copies++
                        complete(android.view.PixelCopy.SUCCESS)
                    },
                ),
                openAsset = { path ->
                    if (disabled && path == "fixthis/screenshots-disabled") "off".byteInputStream() else throw FileNotFoundException()
                },
            )
            val snapshot = environment.captureScreenSnapshot(null)
            assertNotNull(snapshot.inspection.activity)
            if (disabled) {
                assertEquals(0, copies)
                assertNull(snapshot.screenshot)
                assertNull(environment.getLastScreenSnapshot()?.screenshot)
            } else {
                assertEquals(1, copies)
                assertNotNull(snapshot.screenshot)
            }
        }
    }
}
