package net.mullvad.mullvadvpn.feature.onboarding.impl

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.mockk.mockk
import io.mockk.verify
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.ContentBlocker
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.PrivacyPolicy
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.ContentBlockersPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.DaitaPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.LocalNetworkSharingPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.MultihopPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.PreferredSettingsPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.SetupSection
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.YourSetupPage
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.screen.test.ComposeContext
import net.mullvad.mullvadvpn.screen.test.createEdgeToEdgeComposeExtension
import net.mullvad.mullvadvpn.screen.test.setContentWithTheme
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalTestApi::class)
class OnboardingPart2PageTest {
    @JvmField @RegisterExtension val composeExtension = createEdgeToEdgeComposeExtension()

    private fun ComposeContext.setPage(content: @Composable () -> Unit) = setContentWithTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }

    @Test
    fun testPreferredSettingsPageSelectPolicy() = composeExtension.use {
        // Arrange
        val onPrivacyPolicySelected: (PrivacyPolicy) -> Unit = mockk(relaxed = true)
        setPage {
            PreferredSettingsPage(
                privacyPolicy = PrivacyPolicy.GoodPrivacyGoodPerf,
                onPrivacyPolicySelected = onPrivacyPolicySelected,
                onInfoClick = {},
            )
        }

        // Act
        onNodeWithText("Better privacy", substring = true).performClick()

        // Assert
        verify(exactly = 1) { onPrivacyPolicySelected(PrivacyPolicy.BetterPrivacyLowerPerf) }
    }

    @Test
    fun testPreferredSettingsPageInfoClicks() = composeExtension.use {
        // Arrange
        val onInfoClick: (OnboardingInfoType) -> Unit = mockk(relaxed = true)
        setPage {
            PreferredSettingsPage(
                privacyPolicy = PrivacyPolicy.GoodPrivacyGoodPerf,
                onPrivacyPolicySelected = {},
                onInfoClick = onInfoClick,
            )
        }

        // Act
        onNodeWithContentDescription("More information about Good privacy, good performance")
            .performClick()
        onNodeWithContentDescription("More information about Better privacy, lower performance")
            .performClick()

        // Assert
        verify(exactly = 1) { onInfoClick(OnboardingInfoType.GoodPrivacyGoodPerf) }
        verify(exactly = 1) { onInfoClick(OnboardingInfoType.BetterPrivacyLowerPerf) }
    }

    @Test
    fun testLocalNetworkSharingPageToggle() = composeExtension.use {
        // Arrange
        val onEnabledChange: (Boolean) -> Unit = mockk(relaxed = true)
        setPage {
            LocalNetworkSharingPage(
                enabled = false,
                onEnabledChange = onEnabledChange,
            )
        }

        // Assert
        onNodeWithText("Local network sharing").assertIsDisplayed()

        // Act
        onNodeWithText("Enabled").performScrollTo().performClick()
        onNodeWithText("Disabled").performScrollTo().performClick()

        // Assert
        verify(exactly = 1) { onEnabledChange(true) }
        verify(exactly = 1) { onEnabledChange(false) }
    }

    @Test
    fun testContentBlockersPageSelectAndInfo() = composeExtension.use {
        // Arrange
        val onBlockerClick: (ContentBlocker) -> Unit = mockk(relaxed = true)
        val onInfoClick: (OnboardingInfoType) -> Unit = mockk(relaxed = true)
        setPage {
            ContentBlockersPage(
                selectedBlockers = setOf(ContentBlocker.Ads),
                onBlockerClick = onBlockerClick,
                onInfoClick = onInfoClick,
            )
        }

        // Act
        onNodeWithText("Ads").performScrollTo().performClick()
        onNodeWithContentDescription("More information about Ads").performScrollTo().performClick()

        // Assert
        verify(exactly = 1) { onBlockerClick(ContentBlocker.Ads) }
        verify(exactly = 1) { onInfoClick(OnboardingInfoType.Ads) }
    }

    @Test
    fun testDaitaPageToggleAndInfo() = composeExtension.use {
        // Arrange
        val onEnabledChange: (Boolean) -> Unit = mockk(relaxed = true)
        val onInfoClick: (OnboardingInfoType) -> Unit = mockk(relaxed = true)
        setPage {
            DaitaPage(
                enabled = false,
                onEnabledChange = onEnabledChange,
                onInfoClick = onInfoClick,
            )
        }

        // Act
        onNodeWithText("Enabled").performScrollTo().performClick()
        onNodeWithText("Learn more about DAITA").performScrollTo().performClick()

        // Assert
        verify(exactly = 1) { onEnabledChange(true) }
        verify(exactly = 1) { onInfoClick(OnboardingInfoType.Daita) }
    }

    @Test
    fun testMultihopPageSelectAndInfo() = composeExtension.use {
        // Arrange
        val onSelectMultihopMode: (MultihopMode) -> Unit = mockk(relaxed = true)
        val onInfoClick: (OnboardingInfoType) -> Unit = mockk(relaxed = true)
        setPage {
            MultihopPage(
                selectedMode = MultihopMode.WHEN_NEEDED,
                onSelectMultihopMode = onSelectMultihopMode,
                onInfoClick = onInfoClick,
            )
        }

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
    fun testYourSetupPageSummaryAndSectionClicks() = composeExtension.use {
        // Arrange
        val onSectionClick: (SetupSection) -> Unit = mockk(relaxed = true)
        setPage {
            YourSetupPage(
                contentBlockers = setOf(ContentBlocker.Ads, ContentBlocker.Trackers),
                showDaitaPage = true,
                daitaEnabled = true,
                localNetworkSharingEnabled = true,
                multihopMode = MultihopMode.ALWAYS,
                onSectionClick = onSectionClick,
            )
        }

        // Assert
        onNodeWithText("Your setup").assertIsDisplayed()
        onNodeWithText("Always").assertIsDisplayed()

        // Act
        onNodeWithText("Local network sharing").performClick()
        onNodeWithText("DNS content blockers").performClick()
        onNodeWithText("DAITA").performClick()
        onNodeWithText("Multihop").performClick()

        // Assert
        verify(exactly = 1) { onSectionClick(SetupSection.LocalNetworkSharing) }
        verify(exactly = 1) { onSectionClick(SetupSection.ContentBlockers) }
        verify(exactly = 1) { onSectionClick(SetupSection.Daita) }
        verify(exactly = 1) { onSectionClick(SetupSection.Multihop) }
    }

    @Test
    fun testYourSetupPageHidesDaitaWhenNotAvailable() = composeExtension.use {
        // Arrange
        setPage {
            YourSetupPage(
                contentBlockers = emptySet(),
                showDaitaPage = false,
                daitaEnabled = false,
                localNetworkSharingEnabled = false,
                multihopMode = MultihopMode.NEVER,
                onSectionClick = {},
            )
        }

        // Assert
        onNodeWithText("DAITA").assertDoesNotExist()
        onNodeWithText("Never").assertIsDisplayed()
    }
}
