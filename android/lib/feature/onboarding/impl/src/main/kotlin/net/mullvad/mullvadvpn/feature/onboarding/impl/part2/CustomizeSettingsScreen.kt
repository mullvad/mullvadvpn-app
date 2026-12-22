package net.mullvad.mullvadvpn.feature.onboarding.impl.part2

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.core.LocalResultStore
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingCompletePart2NavResult
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoNavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.BackIconType
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBottomBar
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingScaffold
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.navigation.OnboardingEditSettingNavKey
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.navigation.OnboardingEditSettingNavResult
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.ContentBlockersPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.DaitaPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.LocalNetworkSharingPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.MultihopPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.PreferredSettingsPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.SetupSection
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.YourSetupPage
import net.mullvad.mullvadvpn.lib.common.compose.CollectSideEffectWithLifecycle
import net.mullvad.mullvadvpn.lib.common.compose.dropUnlessResumed
import net.mullvad.mullvadvpn.lib.common.compose.showSnackbarImmediately
import net.mullvad.mullvadvpn.lib.common.util.then
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.ui.component.CustomCarousel
import net.mullvad.mullvadvpn.lib.ui.component.PageIndicator
import net.mullvad.mullvadvpn.lib.ui.component.dialog.DiscardChangesConfirmedNavResult
import net.mullvad.mullvadvpn.lib.ui.component.dialog.DiscardChangesNegativeConfirmNavKey
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryButton
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryOutlinedButton
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewCustomizeSettingsScreen() {
    AppTheme {
        CustomizeSettingsScreen(
            state = CustomizeSettingsUiState(),
            onDismissClick = {},
            onApplySettingsClick = {},
            onSelectMultihopMode = {},
            onPrivacyPolicySelected = {},
            onInfoClick = {},
            onContentBlockerClick = {},
            onDaitaEnabledChange = {},
            onSectionClick = {},
            onLanSharingEnabledChange = {},
        )
    }
}

@Composable
fun CustomizeSettings(navigator: Navigator) {
    val vm: CustomizeSettingsViewModel = metroViewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val resultStore = LocalResultStore.current

    resultStore.consumeResult<OnboardingEditSettingNavResult> { result ->
        vm.onEditSettingResult(result)
    }

    resultStore.consumeResult<DiscardChangesConfirmedNavResult> {
        vm.onSkipOnboarding()
    }

    CollectSideEffectWithLifecycle(vm.uiSideEffect) { effect ->
        when (effect) {
            is CustomizeSettingsSideEffect.CloseScreen ->
                if (effect.didCompleteOnboarding) {
                    navigator.goBack(result = OnboardingCompletePart2NavResult)
                } else {
                    navigator.goBack()
                }

            CustomizeSettingsSideEffect.ShowToast.FailedToApplySettings ->
                launch {
                    snackbarHostState.showSnackbarImmediately(
                        message = resources.getString(R.string.onboarding_failed_to_save_settings),
                    )
                }
        }
    }

    val onBack = dropUnlessResumed {
        navigator.navigate(
            DiscardChangesNegativeConfirmNavKey(
                text = resources.getString(R.string.onboarding_skip_warning),
                confirmButtonText = resources.getString(R.string.skip_setup),
                cancelButtonText = resources.getString(R.string.cancel),
            ),
        )
    }

    BackHandler(onBack = onBack)

    CustomizeSettingsScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onDismissClick = onBack,
        onApplySettingsClick =
            dropUnlessResumed {
                vm.onApplySettings()
            },
        onPrivacyPolicySelected = vm::onPrivacyPolicySelected,
        onDaitaEnabledChange = vm::onDaitaEnabledChange,
        onLanSharingEnabledChange = vm::onLanSharingEnabledChange,
        onSelectMultihopMode = vm::onSelectMultihopMode,
        onContentBlockerClick = vm::onUpdateContentBlocker,
        onInfoClick =
            dropUnlessResumed { infoType ->
                navigator.navigate(OnboardingInfoNavKey(infoType = infoType))
            },
        onSectionClick =
            dropUnlessResumed { section ->
                navigator.navigate(
                    OnboardingEditSettingNavKey(
                        section = section,
                        contentBlockers = state.contentBlockers,
                        daitaEnabled = state.daitaEnabled,
                        lanSharingEnabled = state.lanSharingEnabled,
                        multihopMode = state.multihopMode,
                    ),
                )
            },
    )
}

@Composable
@Suppress("LongMethod")
fun CustomizeSettingsScreen(
    state: CustomizeSettingsUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onDismissClick: () -> Unit,
    onApplySettingsClick: () -> Unit,
    onSelectMultihopMode: (MultihopMode) -> Unit,
    onPrivacyPolicySelected: (PrivacyPolicy) -> Unit,
    onDaitaEnabledChange: (Boolean) -> Unit,
    onLanSharingEnabledChange: (Boolean) -> Unit,
    onContentBlockerClick: (ContentBlocker) -> Unit,
    onInfoClick: (OnboardingInfoType) -> Unit,
    onSectionClick: (SetupSection) -> Unit,
) {
    val pages =
        listOfNotNull(
            @Composable {
                PreferredSettingsPage(
                    privacyPolicy = state.privacyPolicy,
                    onPrivacyPolicySelected = onPrivacyPolicySelected,
                    onInfoClick = onInfoClick,
                )
            },
            @Composable {
                LocalNetworkSharingPage(
                    enabled = state.lanSharingEnabled,
                    onEnabledChange = onLanSharingEnabledChange,
                )
            },
            @Composable {
                ContentBlockersPage(
                    onInfoClick = onInfoClick,
                    onBlockerClick = onContentBlockerClick,
                    selectedBlockers = state.contentBlockers,
                )
            },
            state.showDaitaPage then
                @Composable {
                    DaitaPage(
                        onInfoClick = onInfoClick,
                        enabled = state.daitaEnabled,
                        onEnabledChange = onDaitaEnabledChange,
                    )
                },
            @Composable {
                MultihopPage(
                    selectedMode = state.multihopMode,
                    onSelectMultihopMode = onSelectMultihopMode,
                    onInfoClick = onInfoClick,
                )
            },
            @Composable {
                YourSetupPage(
                    onSectionClick = onSectionClick,
                    showDaitaPage = state.showDaitaPage,
                    contentBlockers = state.contentBlockers,
                    daitaEnabled = state.daitaEnabled,
                    multihopMode = state.multihopMode,
                    localNetworkSharingEnabled = state.lanSharingEnabled,
                )
            },
        )

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    OnboardingScaffold(
        snackbarHostState = snackbarHostState,
        backIcon = BackIconType.Cross,
        scrollEnabled = false,
        topMargin = null,
        sideMargin = null,
        onBackClick = onDismissClick,
        bottomBar = {
            OnboardingBottomBar {
                PageIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    pagerState = pagerState,
                    isFocused = isFocused,
                )
                NavigationButtons(
                    pagerState = pagerState,
                    onApplyClick = onApplySettingsClick,
                )
            }
        },
    ) {
        CustomCarousel(
            modifier = Modifier.fillMaxSize(),
            interactionSource = interactionSource,
            pagerState = pagerState,
            pages = pages,
        )
    }
}

@Composable
fun NavigationButtons(
    pagerState: PagerState,
    onApplyClick: () -> Unit,
) {
    val currentPage = pagerState.currentPage
    val scope = rememberCoroutineScope()

    val previousButton: @Composable RowScope.() -> Unit = {
        PrimaryOutlinedButton(
            modifier = Modifier.weight(1f),
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage(currentPage - 1)
                }
            },
            text = AnnotatedString(stringResource(R.string.previous)),
        )
    }

    val nextButton: @Composable RowScope.() -> Unit = {
        PrimaryButton(
            modifier = Modifier.weight(1f),
            onClick = {
                scope.launch {
                    pagerState.animateScrollToPage(currentPage + 1)
                }
            },
            text = AnnotatedString(stringResource(R.string.next)),
        )
    }

    val applyButton: @Composable RowScope.() -> Unit = {
        PrimaryButton(
            modifier = Modifier.weight(1f),
            onClick = onApplyClick,
            text = AnnotatedString(stringResource(R.string.apply)),
        )
    }

    val fadeTime =
        if (currentPage == 0) {
            NavigationButtonFadeMillis
        } else {
            0
        }

    AnimatedContent(
        targetState = currentPage,
        transitionSpec = {
            fadeIn(tween(fadeTime)) togetherWith fadeOut(tween(fadeTime))
        },
    ) { page ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (page) {
                0 -> nextButton()

                pagerState.pageCount - 1 -> {
                    previousButton()
                    Spacer(Modifier.width(Dimens.smallPadding))
                    applyButton()
                }

                else -> {
                    previousButton()
                    Spacer(Modifier.width(Dimens.smallPadding))
                    nextButton()
                }
            }
        }
    }
}

private const val NavigationButtonFadeMillis = 200
