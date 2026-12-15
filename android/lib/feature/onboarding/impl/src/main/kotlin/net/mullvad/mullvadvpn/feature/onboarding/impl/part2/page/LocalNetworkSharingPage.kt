package net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.feature.onboarding.impl.R
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OneRowSettingsCard
import net.mullvad.mullvadvpn.lib.ui.component.annotatedStringResource
import net.mullvad.mullvadvpn.lib.ui.component.text.FirstBaselineAlignedIconAndText
import net.mullvad.mullvadvpn.lib.ui.component.text.ScreenDescription
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewLocalNetworkSharingPage() {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            LocalNetworkSharingPage(
                enabled = true,
                onEnabledChange = {},
            )
        }
    }
}

@Composable
fun LocalNetworkSharingPage(enabled: Boolean, onEnabledChange: (Boolean) -> Unit) {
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
            text = stringResource(R.string.local_network_sharing),
        )

        Image(
            contentScale = ContentScale.FillWidth,
            modifier =
                Modifier.widthIn(max = Dimens.settingsDetailsImageMaxWidth)
                    .fillMaxWidth()
                    .align(Alignment.CenterHorizontally),
            painter = painterResource(id = R.drawable.local_network_sharing_illustration),
            contentDescription = stringResource(R.string.local_network_sharing),
        )

        ScreenDescription(
            text =
                buildAnnotatedString {
                    appendLine(
                        annotatedStringResource(R.string.onboarding_local_network_sharing_info),
                    )
                    appendLine()
                    append(
                        annotatedStringResource(
                            R.string.onboarding_local_network_sharing_info2,
                        ),
                    )
                },
        )

        FirstBaselineAlignedIconAndText(
            text = stringResource(R.string.onboarding_local_network_sharing_warning),
            textStyle = MaterialTheme.typography.labelLarge,
            icon = Icons.Outlined.Info,
            iconSize = Dimens.smallishIconSize,
            iconToTextPadding = Dimens.smallSpacer,
            shiftIconDown = true,
        )

        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
        ) {
            OneRowSettingsCard(
                title = stringResource(R.string.enabled),
                selected = enabled,
                onClick = { onEnabledChange(true) },
            )
            OneRowSettingsCard(
                title = stringResource(R.string.disabled),
                badge = stringResource(R.string.better_privacy),
                selected = !enabled,
                onClick = { onEnabledChange(false) },
            )
        }
    }
}
