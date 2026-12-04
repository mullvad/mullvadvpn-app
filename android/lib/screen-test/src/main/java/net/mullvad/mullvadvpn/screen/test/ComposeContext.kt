package net.mullvad.mullvadvpn.screen.test

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks

// The previously used ComposeContext in android-test-compose hides the ComposeUiTest that
// accessibility checks need.
@OptIn(ExperimentalTestApi::class)
class ComposeContext(private val test: ComposeUiTest) : ComposeUiTest by test {
    override fun setContent(composable: @Composable () -> Unit) {
        test.setContent(composable)
        // Accessibility checks are automatically run before actions. But here we also explicitly
        // check the initial content since some cases might otherwise be missed.
        onRoot().tryPerformAccessibilityChecks()
    }
}
