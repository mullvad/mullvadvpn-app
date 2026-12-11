package net.mullvad.mullvadvpn.feature.onboarding.impl.part1

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.MutableCreationExtras
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.home.api.ConnectNavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.GoodToKnowStep
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingNavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingStep
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBodyText
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBottomBar
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingIllustration
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingInfoIcon
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingScaffold
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryButton
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_NEXT_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewGoodToKnowBlockedContentOnboardingScreen() {
    AppTheme {
        GoodToKnowOnboardingScreen(
            state = GoodToKnowUiState(GoodToKnowOnboardingPage.BLOCKED_CONTENT),
            onBackClick = null,
            onNextClick = {},
            onSkipClick = {},
        )
    }
}

@Preview
@Composable
private fun PreviewGoodToKnowExcludingAppsOnboardingScreen() {
    AppTheme {
        GoodToKnowOnboardingScreen(
            state = GoodToKnowUiState(GoodToKnowOnboardingPage.EXCLUDING_APPS),
            onBackClick = {},
            onNextClick = {},
            onSkipClick = {},
        )
    }
}

@Composable
fun GoodToKnowOnboarding1(navigator: Navigator) {
    GoodToKnowOnboarding(
        step = GoodToKnowStep.GoodToKnow1,
        nextStep = GoodToKnowStep.GoodToKnow2,
        navigator = navigator,
    )
}

@Composable
fun GoodToKnowOnboarding2(navigator: Navigator) {
    GoodToKnowOnboarding(
        step = GoodToKnowStep.GoodToKnow2,
        nextStep = OnboardingStep.ReadyToConnect,
        navigator = navigator,
    )
}

@Composable
private fun GoodToKnowOnboarding(
    step: GoodToKnowStep,
    nextStep: OnboardingStep,
    navigator: Navigator,
) {
    val vm: GoodToKnowOnboardingViewModel =
        assistedMetroViewModel(
            extras =
                MutableCreationExtras().apply {
                    set(GoodToKnowOnboardingViewModel.StepKey, step)
                },
        )
    val state by vm.uiState.collectAsStateWithLifecycle()

    fun finish() {
        vm.complete()
        navigator.navigate(ConnectNavKey, clearBackStack = true)
    }

    GoodToKnowOnboardingScreen(
        state = state,
        onBackClick =
            if (step == GoodToKnowStep.GoodToKnow1) {
                null
            } else {
                dropUnlessResumed { navigator.goBack() }
            },
        onNextClick = dropUnlessResumed { navigator.navigate(OnboardingNavKey(nextStep)) },
        onSkipClick = dropUnlessResumed { finish() },
    )
}

@Composable
fun GoodToKnowOnboardingScreen(
    state: GoodToKnowUiState,
    onBackClick: (() -> Unit)?,
    onNextClick: () -> Unit,
    onSkipClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val page = state.page
    OnboardingScaffold(
        modifier = modifier,
        onBackClick = onBackClick,
        onSkipClick = onSkipClick,
        bottomBar = {
            OnboardingBottomBar {
                PrimaryButton(
                    onClick = onNextClick,
                    text = stringResource(id = R.string.next),
                    modifier = Modifier.fillMaxWidth().testTag(ONBOARDING_NEXT_BUTTON_TEST_TAG),
                )
            }
        },
    ) {
        OnboardingInfoIcon()
        OnboardingTitleText(text = stringResource(id = page.title))
        Spacer(Modifier.height(Dimens.smallPadding))
        OnboardingIllustration(
            drawableRes = page.illustration,
        )
        OnboardingBodyText(text = stringResource(id = page.body))
    }
}
