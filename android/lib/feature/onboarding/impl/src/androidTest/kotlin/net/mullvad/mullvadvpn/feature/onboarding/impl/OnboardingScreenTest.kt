package net.mullvad.mullvadvpn.feature.onboarding.impl

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.mockk.mockk
import io.mockk.verify
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.AddTimeOnboardingScreen
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.AddTimeOnboardingUiState
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.GoodToKnowOnboardingPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.GoodToKnowOnboardingScreen
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.GoodToKnowUiState
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.NotificationsOnboardingScreen
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.ReadyToConnectOnboardingScreen
import net.mullvad.mullvadvpn.feature.onboarding.impl.part1.ReadyToConnectUiState
import net.mullvad.mullvadvpn.lib.payment.model.PaymentStatus
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_ADD_TIME_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_CONNECT_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_ENABLE_NOTIFICATIONS_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_LATER_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_NEXT_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_NO_THANKS_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_SKIP_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.PLAY_PAYMENT_INFO_ICON_TEST_TAG
import net.mullvad.mullvadvpn.screen.test.ComposeContext
import net.mullvad.mullvadvpn.screen.test.createEdgeToEdgeComposeExtension
import net.mullvad.mullvadvpn.screen.test.setContentWithTheme
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalTestApi::class)
class OnboardingScreenTest {
    @JvmField @RegisterExtension val composeExtension = createEdgeToEdgeComposeExtension()

    private fun ComposeContext.setAddTimeScreen(
        state: AddTimeOnboardingUiState = AddTimeOnboardingUiState(showSitePaymentText = true),
        onAddTimeClick: () -> Unit = {},
        onPaymentInfoClick: (PaymentStatus) -> Unit = {},
    ) = setContentWithTheme {
        AddTimeOnboardingScreen(
            state = state,
            onPaymentInfoClick = onPaymentInfoClick,
            onBackClick = {},
            onAddTimeClick = onAddTimeClick,
        )
    }

    @Test
    fun testAddTimeButton() = composeExtension.use {
        // Arrange
        val onAddTimeClick: () -> Unit = mockk(relaxed = true)
        setAddTimeScreen(onAddTimeClick = onAddTimeClick)

        // Act
        onNodeWithTag(ONBOARDING_ADD_TIME_BUTTON_TEST_TAG).performClick()

        // Assert
        onNodeWithTag(ONBOARDING_ADD_TIME_BUTTON_TEST_TAG).assertExists()
        verify(exactly = 1) { onAddTimeClick() }
    }

    @Test
    fun testShowPendingPaymentInfoDialog() = composeExtension.use {
        // Arrange
        val onPaymentInfoClick: (PaymentStatus) -> Unit = mockk(relaxed = true)
        setAddTimeScreen(
            state =
                AddTimeOnboardingUiState(
                    paymentStatus = PaymentStatus.PURCHASED_UNVERIFIED,
                    showSitePaymentText = true,
                ),
            onPaymentInfoClick = onPaymentInfoClick,
        )

        // Act
        onNodeWithTag(PLAY_PAYMENT_INFO_ICON_TEST_TAG).performClick()

        // Assert
        onNodeWithTag(PLAY_PAYMENT_INFO_ICON_TEST_TAG).assertExists()
        verify(exactly = 1) { onPaymentInfoClick(PaymentStatus.PURCHASED_UNVERIFIED) }
    }

    @Test
    fun testShowVerificationInProgress() = composeExtension.use {
        // Arrange
        setAddTimeScreen(
            state =
                AddTimeOnboardingUiState(
                    paymentStatus = PaymentStatus.PENDING,
                    showSitePaymentText = true,
                ),
        )

        // Assert
        onNodeWithText("Google Play payment pending").assertExists()
    }

    @Test
    fun testShowVerificationFailed() = composeExtension.use {
        // Arrange
        setAddTimeScreen(
            state =
                AddTimeOnboardingUiState(
                    paymentStatus = PaymentStatus.PURCHASED_UNVERIFIED,
                    showSitePaymentText = true,
                ),
        )

        // Assert
        onNodeWithText("Google Play payment verification failed").assertExists()
    }

    @Test
    fun testHidePaymentInfoWhenNoPendingPayment() = composeExtension.use {
        // Arrange
        setAddTimeScreen()

        // Assert
        onNodeWithTag(PLAY_PAYMENT_INFO_ICON_TEST_TAG).assertDoesNotExist()
    }

    @Test
    fun testGoodToKnowNextAndSkip() = composeExtension.use {
        // Arrange
        val onNextClick: () -> Unit = mockk(relaxed = true)
        val onSkipClick: () -> Unit = mockk(relaxed = true)
        setContentWithTheme {
            GoodToKnowOnboardingScreen(
                state = GoodToKnowUiState(GoodToKnowOnboardingPage.BLOCKED_CONTENT),
                onBackClick = null,
                onNextClick = onNextClick,
                onSkipClick = onSkipClick,
            )
        }

        // Act
        onNodeWithTag(ONBOARDING_NEXT_BUTTON_TEST_TAG).performClick()
        onNodeWithTag(ONBOARDING_SKIP_BUTTON_TEST_TAG).performClick()

        // Assert
        onNodeWithText("Good to know:", substring = true).assertExists()
        onNodeWithText("Blocked content", substring = true).assertExists()
        verify(exactly = 1) { onNextClick() }
        verify(exactly = 1) { onSkipClick() }
    }

    @Test
    fun testGoodToKnowSecondPageBack() = composeExtension.use {
        // Arrange
        val onBackClick: () -> Unit = mockk(relaxed = true)
        setContentWithTheme {
            GoodToKnowOnboardingScreen(
                state = GoodToKnowUiState(GoodToKnowOnboardingPage.EXCLUDING_APPS),
                onBackClick = onBackClick,
                onNextClick = {},
                onSkipClick = {},
            )
        }

        // Act
        onNodeWithContentDescription("Back").performClick()

        // Assert
        onNodeWithText("Excluding apps", substring = true).assertExists()
        verify(exactly = 1) { onBackClick() }
    }

    @Test
    fun testNotificationsButtons() = composeExtension.use {
        // Arrange
        val onEnableNotificationsClick: () -> Unit = mockk(relaxed = true)
        val onNextClick: () -> Unit = mockk(relaxed = true)
        setContentWithTheme {
            NotificationsOnboardingScreen(
                onEnableNotificationsClick = onEnableNotificationsClick,
                onNextClick = onNextClick,
            )
        }

        // Act
        onNodeWithTag(ONBOARDING_ENABLE_NOTIFICATIONS_BUTTON_TEST_TAG).performClick()
        onNodeWithTag(ONBOARDING_NO_THANKS_BUTTON_TEST_TAG).performClick()

        // Assert
        onNodeWithText("Want notifications?").assertExists()
        onNodeWithText("Get notified about your connection status", substring = true).assertExists()
        verify(exactly = 1) { onEnableNotificationsClick() }
        verify(exactly = 1) { onNextClick() }
    }

    @Test
    fun testReadyToConnectButtons() = composeExtension.use {
        // Arrange
        val onConnectClick: () -> Unit = mockk(relaxed = true)
        val onLaterClick: () -> Unit = mockk(relaxed = true)
        setContentWithTheme {
            ReadyToConnectOnboardingScreen(
                state = ReadyToConnectUiState(selectedLocationTitle = "Sweden"),
                onBackClick = {},
                onConnectClick = onConnectClick,
                onLaterClick = onLaterClick,
            )
        }

        // Act
        onNodeWithTag(ONBOARDING_CONNECT_BUTTON_TEST_TAG).performClick()
        onNodeWithTag(ONBOARDING_LATER_BUTTON_TEST_TAG).performClick()

        // Assert
        onNodeWithText("Sweden").assertExists()
        verify(exactly = 1) { onConnectClick() }
        verify(exactly = 1) { onLaterClick() }
    }
}
