package net.mullvad.mullvadvpn.feature.onboarding.impl.part2

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.core.EmptyNavigator
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.lib.common.compose.createUriHook
import net.mullvad.mullvadvpn.lib.ui.component.dialog.InfoDialog
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryButton
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryTextButton
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewOnboardingInfo() {
    AppTheme {
        OnboardingInfo(
            navigator = EmptyNavigator,
            infoType = OnboardingInfoType.GoodPrivacyGoodPerf,
        )
    }
}

@Composable
fun OnboardingInfo(navigator: Navigator, infoType: OnboardingInfoType) {
    when (infoType) {
        OnboardingInfoType.Daita -> DaitaInfoDialog(navigator = navigator)
        OnboardingInfoType.GoodPrivacyGoodPerf ->
            OnboardingInfoDialog(
                navigator = navigator,
                message = stringResource(R.string.onboarding_info_good_privacy_good_perf),
            )
        OnboardingInfoType.BetterPrivacyLowerPerf ->
            OnboardingInfoDialog(
                navigator = navigator,
                message = stringResource(R.string.onboarding_info_better_privacy_lower_perf),
            )
        OnboardingInfoType.WhenNeededMultihop ->
            OnboardingInfoDialog(
                navigator = navigator,
                message = stringResource(R.string.multihop_when_needed_info_first_paragraph),
            )
        OnboardingInfoType.Ads ->
            OnboardingInfoDialog(
                navigator = navigator,
                message = stringResource(R.string.onboarding_info_block_ads),
            )
        OnboardingInfoType.Trackers ->
            OnboardingInfoDialog(
                navigator = navigator,
                message = stringResource(R.string.onboarding_info_block_trackers),
            )
        OnboardingInfoType.Malware ->
            OnboardingInfoDialog(
                navigator = navigator,
                message = stringResource(R.string.onboarding_info_block_malware),
            )
        OnboardingInfoType.Gambling ->
            OnboardingInfoDialog(
                navigator = navigator,
                message =
                    stringResource(
                        R.string.onboarding_info_block_gambling,
                    ),
            )
        OnboardingInfoType.AdultContent ->
            OnboardingInfoDialog(
                navigator = navigator,
                message =
                    stringResource(
                        R.string.onboarding_info_block_adult,
                    ),
            )
        OnboardingInfoType.SocialMedia ->
            OnboardingInfoDialog(
                navigator = navigator,
                message =
                    stringResource(
                        R.string.onboarding_info_block_social_media,
                    ),
            )
    }
}

@Composable
private fun OnboardingInfoDialog(navigator: Navigator, message: String) {
    InfoDialog(
        message = message,
        onDismiss = navigator::goBack,
    )
}

@Composable
private fun DaitaInfoDialog(navigator: Navigator) {
    val uriHandler = LocalUriHandler.current

    InfoDialog(
        message = stringResource(R.string.onboarding_info_daita),
        onDismiss = navigator::goBack,
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Dimens.buttonSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PrimaryTextButton(
                    modifier = Modifier.fillMaxWidth().wrapContentHeight().background(Color.Red),
                    text = stringResource(R.string.onboarding_info_daita_blog_post_link),
                    textDecoration = TextDecoration.Underline,
                    onClick =
                        uriHandler.createUriHook(
                            stringResource(R.string.onboarding_info_daita_blog_post_url),
                        ),
                )
                PrimaryButton(
                    modifier = Modifier.wrapContentHeight().fillMaxWidth(),
                    text = stringResource(R.string.got_it),
                    onClick = navigator::goBack,
                )
            }
        },
    )
}
