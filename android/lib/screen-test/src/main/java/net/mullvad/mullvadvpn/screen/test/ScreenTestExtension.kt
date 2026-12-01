package net.mullvad.mullvadvpn.screen.test

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.core.view.WindowCompat
import org.junit.jupiter.api.extension.Extension

@OptIn(ExperimentalTestApi::class)
class ScreenTestExtension internal constructor() : Extension {
    fun use(block: ComposeContext.() -> Unit) {
        runAndroidComposeUiTest(ComponentActivity::class.java) {
            runOnUiThread {
                WindowCompat.setDecorFitsSystemWindows(checkNotNull(activity).window, false)
            }
            ComposeContext(this).block()
        }
    }
}
