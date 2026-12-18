package net.mullvad.mullvadvpn.screen.test

import android.os.Build
import android.view.inspector.WindowInspector
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.then
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// The previously used ComposeContext in android-test-compose hides the ComposeUiTest that
// accessibility checks need.
@OptIn(ExperimentalTestApi::class)
class ComposeContext(private val test: ComposeUiTest) : ComposeUiTest by test {
    override fun setContent(composable: @Composable () -> Unit) {
        // Pin the size, insets and font scale so the results don't depend on the device.
        test.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(DpSize(400.dp, 880.dp)) then
                    DeviceConfigurationOverride.WindowInsets(
                        WindowInsetsCompat.Builder().build(),
                    ) then
                    DeviceConfigurationOverride.FontScale(1f),
            ) {
                composable()
            }
        }
        // Needed to avoid empty screenshots and flaky results in the first check.
        waitForWindowsToRedraw()
        // Accessibility checks are automatically run before actions. But here we also explicitly
        // check the initial content since some cases might otherwise be missed.
        onRoot().tryPerformAccessibilityChecks()
    }

    private fun waitForWindowsToRedraw() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val drawn = runOnUiThread {
            val windowViews = WindowInspector.getGlobalWindowViews()
            val latch = CountDownLatch(windowViews.size)
            windowViews.forEach {
                it.viewTreeObserver.registerFrameCommitCallback(latch::countDown)
                it.invalidate()
            }
            latch
        }
        drawn.await(DRAW_TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    companion object {
        private const val DRAW_TIMEOUT_SECONDS = 5L
    }
}
