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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBodyText
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingIllustration
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OneRowSettingsCard
import net.mullvad.mullvadvpn.lib.ui.component.text.FirstBaselineAlignedIconAndText
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryTextButton
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview(name = "DAITA enabled")
@Composable
private fun PreviewDaitaPageEnabled() {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            DaitaPage(
                enabled = true,
                onEnabledChange = {},
                onInfoClick = {},
            )
        }
    }
}

@Preview(name = "DAITA disabled")
@Composable
private fun PreviewDaitaPageDisabled() {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            DaitaPage(
                enabled = false,
                onEnabledChange = {},
                onInfoClick = {},
            )
        }
    }
}

@Composable
fun DaitaPage(
    modifier: Modifier = Modifier,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit = {},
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
            text = stringResource(R.string.daita_full_parens),
            modifier = Modifier.fillMaxWidth(),
        )
        OnboardingIllustration(drawableRes = R.drawable.daita_illustration_1)

        Column(verticalArrangement = Arrangement.spacedBy(Dimens.tinyPadding)) {
            OnboardingBodyText(
                text = stringResource(R.string.onboarding_daita_description),
                modifier = Modifier.fillMaxWidth(),
            )
            PrimaryTextButton(
                modifier = Modifier.align(Alignment.Start),
                text = stringResource(R.string.learn_more_about_daita),
                textDecoration = TextDecoration.Underline,
                onClick = { onInfoClick(OnboardingInfoType.Daita) },
            )
            FirstBaselineAlignedIconAndText(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(R.string.onboarding_daita_warning),
                icon = Icons.Outlined.Info,
                iconSize = Dimens.smallishIconSize,
                iconToTextPadding = Dimens.smallSpacer,
                shiftIconDown = true,
            )
        }

        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
        ) {
            OneRowSettingsCard(
                title = stringResource(R.string.enabled),
                badge = stringResource(R.string.better_privacy),
                selected = enabled,
                onClick = { onEnabledChange(true) },
            )
            OneRowSettingsCard(
                title = stringResource(R.string.disabled),
                badge = stringResource(R.string.better_performance),
                selected = !enabled,
                onClick = { onEnabledChange(false) },
            )
        }
    }
}
