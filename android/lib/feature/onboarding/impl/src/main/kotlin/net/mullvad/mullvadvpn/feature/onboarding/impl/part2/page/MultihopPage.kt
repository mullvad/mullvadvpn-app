package net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBodyText
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingIllustration
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OneRowSettingsCard
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.SettingsCard
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.ui.component.text.FirstBaselineAlignedIconAndText
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewMultihopPageWhenNeeded() {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MultihopPage(
                selectedMode = MultihopMode.WHEN_NEEDED,
                onInfoClick = {},
                onSelectMultihopMode = {},
            )
        }
    }
}

@Composable
fun MultihopPage(
    modifier: Modifier = Modifier,
    selectedMode: MultihopMode = MultihopMode.WHEN_NEEDED,
    onSelectMultihopMode: (MultihopMode) -> Unit,
    onInfoClick: (OnboardingInfoType) -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.sideMarginNew),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
    ) {
        OnboardingTitleText(
            text = stringResource(R.string.multihop),
            modifier = Modifier.fillMaxWidth(),
        )
        OnboardingIllustration(drawableRes = R.drawable.multihop_slide_1_main)
        OnboardingBodyText(
            text = stringResource(R.string.onboarding_multihop_description),
            modifier = Modifier.fillMaxWidth(),
        )
        FirstBaselineAlignedIconAndText(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(R.string.onboarding_multihop_warning),
            icon = Icons.Outlined.Info,
            iconSize = Dimens.smallishIconSize,
            iconToTextPadding = Dimens.smallSpacer,
        )
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
        ) {
            OneRowSettingsCard(
                title = stringResource(R.string.always),
                badge = stringResource(R.string.better_privacy),
                selected = selectedMode == MultihopMode.ALWAYS,
                onClick = { onSelectMultihopMode(MultihopMode.ALWAYS) },
            )
            SettingsCard(
                title = stringResource(R.string.when_needed),
                selected = selectedMode == MultihopMode.WHEN_NEEDED,
                onInfoClick = { onInfoClick(OnboardingInfoType.WhenNeededMultihop) },
                onClick = { onSelectMultihopMode(MultihopMode.WHEN_NEEDED) },
            )
        }
    }
}
