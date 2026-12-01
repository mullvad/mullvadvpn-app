package net.mullvad.mullvadvpn.screen.test

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi

// The previously used ComposeContext in android-test-compose hides the ComposeUiTest that
// accessibility checks need.
@OptIn(ExperimentalTestApi::class) class ComposeContext(test: ComposeUiTest) : ComposeUiTest by test
