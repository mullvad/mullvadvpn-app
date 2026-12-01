package net.mullvad.mullvadvpn.screen.test

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme

fun ComposeContext.setContentWithTheme(content: @Composable () -> Unit) {
    setContent { AppTheme { content() } }
}

@ExperimentalTestApi fun createEdgeToEdgeComposeExtension() = ScreenTestExtension()
