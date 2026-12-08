package net.mullvad.mullvadvpn.screen.test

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
        // Accessibility checks are automatically run before actions. But here we also explicitly
        // check the initial content since some cases might otherwise be missed.
        onRoot().tryPerformAccessibilityChecks()
    }
}
