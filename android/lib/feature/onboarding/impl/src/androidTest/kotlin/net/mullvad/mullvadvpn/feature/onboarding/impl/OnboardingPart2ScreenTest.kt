package net.mullvad.mullvadvpn.feature.onboarding.impl

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.mockk.mockk
import io.mockk.verify
import net.mullvad.mullvadvpn.core.NavKey2
import net.mullvad.mullvadvpn.core.NavigationState
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.core.ResultStore
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingCheckShouldStartPart2NavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingCheckShouldStartPart2NavResult
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoNavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingPart2NavKey
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.ContentBlocker
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsScreen
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsUiState
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.EditSettingScreen
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OnboardingInfo
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OnboardingPart2BottomSheet
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.PrivacyPolicy
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.SetupSection
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.screen.test.ComposeContext
import net.mullvad.mullvadvpn.screen.test.createEdgeToEdgeComposeExtension
import net.mullvad.mullvadvpn.screen.test.setContentWithTheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalTestApi::class)
class OnboardingPart2ScreenTest {
    @JvmField @RegisterExtension val composeExtension = createEdgeToEdgeComposeExtension()

    private fun ComposeContext.setCustomizeSettingsScreen(
        state: CustomizeSettingsUiState = CustomizeSettingsUiState(),
        onDismissClick: () -> Unit = {},
        onApplySettingsClick: () -> Unit = {},
        onSelectMultihopMode: (MultihopMode) -> Unit = {},
        onPrivacyPolicySelected: (PrivacyPolicy) -> Unit = {},
        onDaitaEnabledChange: (Boolean) -> Unit = {},
        onLanSharingEnabledChange: (Boolean) -> Unit = {},
        onContentBlockerClick: (ContentBlocker) -> Unit = {},
        onInfoClick: (OnboardingInfoType) -> Unit = {},
        onSectionClick: (SetupSection) -> Unit = {},
    ) = setContentWithTheme {
        CustomizeSettingsScreen(
            state = state,
            snackbarHostState = SnackbarHostState(),
            onDismissClick = onDismissClick,
            onApplySettingsClick = onApplySettingsClick,
            onSelectMultihopMode = onSelectMultihopMode,
            onPrivacyPolicySelected = onPrivacyPolicySelected,
            onDaitaEnabledChange = onDaitaEnabledChange,
            onLanSharingEnabledChange = onLanSharingEnabledChange,
            onContentBlockerClick = onContentBlockerClick,
            onInfoClick = onInfoClick,
            onSectionClick = onSectionClick,
        )
    }

    private fun ComposeContext.setEditSettingScreen(
        section: SetupSection,
        contentBlockers: Set<ContentBlocker> = emptySet(),
        daitaEnabled: Boolean = false,
        lanSharingEnabled: Boolean = false,
        multihopMode: MultihopMode = MultihopMode.WHEN_NEEDED,
        onBackClick: () -> Unit = {},
        onInfoClick: (OnboardingInfoType) -> Unit = {},
        onSelectMultihopMode: (MultihopMode) -> Unit = {},
        onDaitaEnabledChange: (Boolean) -> Unit = {},
        onLanSharingEnabledChange: (Boolean) -> Unit = {},
        onContentBlockerClick: (ContentBlocker) -> Unit = {},
    ) = setContentWithTheme {
        EditSettingScreen(
            section = section,
            contentBlockers = contentBlockers,
            daitaEnabled = daitaEnabled,
            lanSharingEnabled = lanSharingEnabled,
            multihopMode = multihopMode,
            onBackClick = onBackClick,
            onInfoClick = onInfoClick,
            onSelectMultihopMode = onSelectMultihopMode,
            onDaitaEnabledChange = onDaitaEnabledChange,
            onLanSharingEnabledChange = onLanSharingEnabledChange,
            onContentBlockerClick = onContentBlockerClick,
        )
    }

    @Test
    fun testCustomizeSettingsDefaultState() = composeExtension.use {
        // Arrange
        setCustomizeSettingsScreen()

        // Assert
        onNodeWithText("What settings do you prefer?").assertIsDisplayed()
        onNodeWithText("Good privacy,\ngood performance").assertIsDisplayed()
        onNodeWithText("Recommended").assertIsDisplayed()
        onNodeWithText("Better privacy,\nlower performance").assertIsDisplayed()
        onNodeWithText("Next").assertIsDisplayed()
        onNodeWithContentDescription("Close").assertIsDisplayed()
    }

    @Test
    fun testCustomizeSettingsPrivacyPolicySelection() = composeExtension.use {
        // Arrange
        val onPrivacyPolicySelected: (PrivacyPolicy) -> Unit = mockk(relaxed = true)
        setCustomizeSettingsScreen(onPrivacyPolicySelected = onPrivacyPolicySelected)

        // Act
        onNodeWithText("Better privacy,\nlower performance").performClick()

        // Assert
        verify(exactly = 1) { onPrivacyPolicySelected(PrivacyPolicy.BetterPrivacyLowerPerf) }
    }

    @Test
    fun testCustomizeSettingsDismissClick() = composeExtension.use {
        // Arrange
        val onDismissClick: () -> Unit = mockk(relaxed = true)
        setCustomizeSettingsScreen(onDismissClick = onDismissClick)

        // Act
        onNodeWithContentDescription("Close").performClick()

        // Assert
        verify(exactly = 1) { onDismissClick() }
    }

    @Test
    fun testCustomizeSettingsNextPreviousApply() = composeExtension.use {
        // Arrange
        val onApplySettingsClick: () -> Unit = mockk(relaxed = true)
        setCustomizeSettingsScreen(onApplySettingsClick = onApplySettingsClick)

        // Act and assert page 2
        onNodeWithText("Next").performClick()
        onNodeWithText("If you enable this setting", substring = true).assertIsDisplayed()

        // Act and assert page 3
        onNodeWithText("Next").performClick()
        onNodeWithText("Blocks different categories of content", substring = true)
            .assertIsDisplayed()

        // Act and assert page 4
        onNodeWithText("Next").performClick()
        onNodeWithText("Routes your traffic through two servers", substring = true)
            .assertIsDisplayed()

        // Act and assert last page
        onNodeWithText("Next").performClick()
        onNodeWithText("Your setup").assertIsDisplayed()
        onNodeWithText("Apply").assertIsDisplayed()

        // Act and assert previous navigation
        onNodeWithText("Previous").performClick()
        onNodeWithText("Routes your traffic through two servers", substring = true)
            .assertIsDisplayed()

        // Act and assert apply
        onNodeWithText("Next").performClick()
        onNodeWithText("Apply").performClick()

        // Assert
        verify(exactly = 1) { onApplySettingsClick() }
    }

    @Test
    fun testCustomizeSettingsShowsDaitaPageForBetterPrivacy() = composeExtension.use {
        // Arrange
        setCustomizeSettingsScreen(
            state =
                CustomizeSettingsUiState(
                    privacyPolicy = PrivacyPolicy.BetterPrivacyLowerPerf,
                    showDaitaPage = true,
                    daitaEnabled = true,
                    contentBlockers = ContentBlocker.entries.toSet(),
                ),
        )

        // Act
        repeat(3) { onNodeWithText("Next").performClick() }

        // Assert
        onNodeWithText("Hides patterns in your encrypted VPN traffic", substring = true)
            .assertIsDisplayed()
        onNodeWithText("Learn more about DAITA").assertIsDisplayed()
    }

    @Test
    fun testCustomizeSettingsDaitaEnabledChange() = composeExtension.use {
        // Arrange
        val onDaitaEnabledChange: (Boolean) -> Unit = mockk(relaxed = true)
        setCustomizeSettingsScreen(
            state =
                CustomizeSettingsUiState(
                    privacyPolicy = PrivacyPolicy.BetterPrivacyLowerPerf,
                    showDaitaPage = true,
                    daitaEnabled = true,
                    contentBlockers = ContentBlocker.entries.toSet(),
                ),
            onDaitaEnabledChange = onDaitaEnabledChange,
        )
        repeat(3) { onNodeWithText("Next").performClick() }

        // Act
        onNodeWithText("Better performance").performScrollTo().performClick()

        // Assert
        verify(exactly = 1) { onDaitaEnabledChange(false) }
    }

    @Test
    fun testEditSettingLocalNetworkSharing() = composeExtension.use {
        // Arrange
        val onLanSharingEnabledChange: (Boolean) -> Unit = mockk(relaxed = true)
        setEditSettingScreen(
            section = SetupSection.LocalNetworkSharing,
            onLanSharingEnabledChange = onLanSharingEnabledChange,
        )

        // Act
        onNodeWithText("Enabled").performScrollTo().performClick()
        onNodeWithText("Disabled").performScrollTo().performClick()

        // Assert
        verify(exactly = 1) { onLanSharingEnabledChange(true) }
        verify(exactly = 1) { onLanSharingEnabledChange(false) }
    }

    @Test
    fun testEditSettingContentBlockers() = composeExtension.use {
        // Arrange
        val onContentBlockerClick: (ContentBlocker) -> Unit = mockk(relaxed = true)
        val onInfoClick: (OnboardingInfoType) -> Unit = mockk(relaxed = true)
        setEditSettingScreen(
            section = SetupSection.ContentBlockers,
            contentBlockers = setOf(ContentBlocker.Ads),
            onContentBlockerClick = onContentBlockerClick,
            onInfoClick = onInfoClick,
        )

        // Act
        onNodeWithText("Ads").performScrollTo().performClick()
        onNodeWithContentDescription("More information about Ads").performScrollTo().performClick()

        // Assert
        verify(exactly = 1) { onContentBlockerClick(ContentBlocker.Ads) }
        verify(exactly = 1) { onInfoClick(OnboardingInfoType.Ads) }
    }

    @Test
    fun testEditSettingDaita() = composeExtension.use {
        // Arrange
        val onDaitaEnabledChange: (Boolean) -> Unit = mockk(relaxed = true)
        val onInfoClick: (OnboardingInfoType) -> Unit = mockk(relaxed = true)
        setEditSettingScreen(
            section = SetupSection.Daita,
            daitaEnabled = false,
            onDaitaEnabledChange = onDaitaEnabledChange,
            onInfoClick = onInfoClick,
        )

        // Act
        onNodeWithText("Enabled").performScrollTo().performClick()
        onNodeWithText("Learn more about DAITA").performScrollTo().performClick()

        // Assert
        verify(exactly = 1) { onDaitaEnabledChange(true) }
        verify(exactly = 1) { onInfoClick(OnboardingInfoType.Daita) }
    }

    @Test
    fun testEditSettingMultihop() = composeExtension.use {
        // Arrange
        val onSelectMultihopMode: (MultihopMode) -> Unit = mockk(relaxed = true)
        val onInfoClick: (OnboardingInfoType) -> Unit = mockk(relaxed = true)
        setEditSettingScreen(
            section = SetupSection.Multihop,
            multihopMode = MultihopMode.WHEN_NEEDED,
            onSelectMultihopMode = onSelectMultihopMode,
            onInfoClick = onInfoClick,
        )

        // Act
        onNodeWithText("Always").performScrollTo().performClick()
        onNodeWithContentDescription("More information about When needed")
            .performScrollTo()
            .performClick()

        // Assert
        verify(exactly = 1) { onSelectMultihopMode(MultihopMode.ALWAYS) }
        verify(exactly = 1) { onInfoClick(OnboardingInfoType.WhenNeededMultihop) }
    }

    @Test
    fun testEditSettingBackClick() = composeExtension.use {
        // Arrange
        val onBackClick: () -> Unit = mockk(relaxed = true)
        setEditSettingScreen(
            section = SetupSection.Multihop,
            onBackClick = onBackClick,
        )

        // Act
        onNodeWithContentDescription("Back").performClick()

        // Assert
        verify(exactly = 1) { onBackClick() }
    }

    @Test
    fun testOnboardingInfoDialogDismiss() = composeExtension.use {
        // Arrange
        val navigator =
            createNavigator(OnboardingInfoNavKey(OnboardingInfoType.GoodPrivacyGoodPerf))
        setContentWithTheme {
            OnboardingInfo(
                navigator = navigator,
                infoType = OnboardingInfoType.GoodPrivacyGoodPerf,
            )
        }

        // Assert
        onNodeWithText("Our recommended settings for most people", substring = true)
            .assertIsDisplayed()

        // Act
        onNodeWithText("Got it!").performClick()

        // Assert
        assertEquals(1, navigator.backStack.size)
    }

    @Test
    fun testOnboardingDaitaInfoDialogDismiss() = composeExtension.use {
        // Arrange
        val navigator = createNavigator(OnboardingInfoNavKey(OnboardingInfoType.Daita))
        setContentWithTheme {
            OnboardingInfo(navigator = navigator, infoType = OnboardingInfoType.Daita)
        }

        // Assert
        onNodeWithText("DAITA uses extra cover traffic", substring = true).assertIsDisplayed()
        onNodeWithText("For details, please see our blog post").assertIsDisplayed()

        // Act
        onNodeWithText("Got it!").performClick()

        // Assert
        assertEquals(1, navigator.backStack.size)
    }

    @Test
    fun testOnboardingPart2BottomSheetStart() = composeExtension.use {
        // Arrange
        val navigator = createNavigator(OnboardingCheckShouldStartPart2NavKey)
        setContentWithTheme { OnboardingPart2BottomSheet(navigator = navigator) }

        // Assert
        onNodeWithText("Connected successfully!").assertIsDisplayed()
        onNodeWithText("Would you like to set up your device settings?").assertIsDisplayed()

        // Act
        onNodeWithText("Start").performClick()

        // Assert
        assertEquals(1, navigator.backStack.size)
        val result = navigator.resultStore.resultStateMap.values.single().value
        assertTrue(result is OnboardingCheckShouldStartPart2NavResult)
        assertTrue((result as OnboardingCheckShouldStartPart2NavResult).startOnboarding)
    }

    @Test
    fun testOnboardingPart2BottomSheetSkip() = composeExtension.use {
        // Arrange
        val navigator = createNavigator(OnboardingCheckShouldStartPart2NavKey)
        setContentWithTheme { OnboardingPart2BottomSheet(navigator = navigator) }

        // Act
        onNodeWithText("Skip").performClick()

        // Assert
        assertEquals(1, navigator.backStack.size)
        val result = navigator.resultStore.resultStateMap.values.single().value
        assertTrue(result is OnboardingCheckShouldStartPart2NavResult)
        assertFalse((result as OnboardingCheckShouldStartPart2NavResult).startOnboarding)
    }

    private fun createNavigator(topKey: NavKey2): Navigator =
        Navigator(
            state = NavigationState(mutableStateListOf(OnboardingPart2NavKey, topKey)),
            resultStore = ResultStore(),
            screenIsListDetailTargetWidth = false,
        )
}
