package net.mullvad.mullvadvpn.screen.test

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType.WARNING
import com.google.android.apps.common.testing.accessibility.framework.integrations.espresso.AccessibilityValidator
import org.junit.jupiter.api.extension.Extension

@OptIn(ExperimentalTestApi::class)
class ScreenTestExtension internal constructor() : Extension {
    fun use(block: ComposeContext.() -> Unit) {
        runAndroidComposeUiTest(ComponentActivity::class.java) {
            runOnUiThread {
                WindowCompat.setDecorFitsSystemWindows(checkNotNull(activity).window, false)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Turns on accessibility. Without it some elements such as dialogs get the wrong
                // bounds.
                InstrumentationRegistry.getInstrumentation().uiAutomation
                enableAccessibilityChecks(AccessibilityValidator().setThrowExceptionFor(WARNING))
            }
            ComposeContext(this).block()
            // UI revealed by the last action is otherwise never checked.
            onRoot().tryPerformAccessibilityChecks()
        }
    }
}
