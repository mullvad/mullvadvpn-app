package net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.feature.onboarding.impl.R
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.PrivacyPolicy
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.SettingsCard
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewPreferredSettingsPage() {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            PreferredSettingsPage(
                privacyPolicy = PrivacyPolicy.BetterPrivacyLowerPerf,
                onPrivacyPolicySelected = {},
                onInfoClick = {},
            )
        }
    }
}

@Composable
fun PreferredSettingsPage(
    privacyPolicy: PrivacyPolicy,
    onPrivacyPolicySelected: (PrivacyPolicy) -> Unit,
    onInfoClick: (OnboardingInfoType) -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.sideMarginNew),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
    ) {
        OnboardingTitleText(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(R.string.what_settings_do_you_prefer),
        )
        SettingsCard(
            title = stringResource(R.string.good_privacy_good_performance_header),
            description = stringResource(R.string.good_privacy_description),
            badge = stringResource(R.string.recommended),
            selected = privacyPolicy == PrivacyPolicy.GoodPrivacyGoodPerf,
            onInfoClick = { onInfoClick(OnboardingInfoType.GoodPrivacyGoodPerf) },
            onClick = {
                onPrivacyPolicySelected(PrivacyPolicy.GoodPrivacyGoodPerf)
            },
        )
        SettingsCard(
            title = stringResource(R.string.better_privacy_lower_performance_header),
            description = stringResource(R.string.better_privacy_description),
            selected = privacyPolicy == PrivacyPolicy.BetterPrivacyLowerPerf,
            onInfoClick = { onInfoClick(OnboardingInfoType.BetterPrivacyLowerPerf) },
            onClick = {
                onPrivacyPolicySelected(PrivacyPolicy.BetterPrivacyLowerPerf)
            },
        )
    }
}
