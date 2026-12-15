@file:Suppress("MatchingDeclarationName")

package net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBodyText
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingIllustration
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.ContentBlocker
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OneRowSettingsCard
import net.mullvad.mullvadvpn.lib.ui.component.text.FirstBaselineAlignedIconAndText
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview(name = "Content blockers", heightDp = 1000)
@Composable
private fun PreviewContentBlockersPage() {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var selectedBlockers by remember { mutableStateOf(ContentBlocker.entries.toSet()) }
            ContentBlockersPage(
                selectedBlockers = selectedBlockers,
                onBlockerClick = { blocker ->
                    selectedBlockers =
                        if (blocker in selectedBlockers) {
                            selectedBlockers - blocker
                        } else {
                            selectedBlockers + blocker
                        }
                },
                onInfoClick = {},
            )
        }
    }
}

@Composable
fun ContentBlockersPage(
    modifier: Modifier = Modifier,
    selectedBlockers: Set<ContentBlocker>,
    onBlockerClick: (ContentBlocker) -> Unit = {},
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
            text = stringResource(R.string.dns_content_blockers),
            modifier = Modifier.fillMaxWidth(),
        )
        OnboardingIllustration(drawableRes = R.drawable.dns_content_blockers_illustration)
        OnboardingBodyText(
            text = stringResource(R.string.onboarding_dns_content_blockers_description),
            modifier = Modifier.fillMaxWidth(),
        )
        FirstBaselineAlignedIconAndText(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(R.string.onboarding_dns_content_blockers_warning),
            icon = Icons.Outlined.Info,
            iconSize = Dimens.smallishIconSize,
            iconToTextPadding = Dimens.smallSpacer,
        )
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding)) {
            ContentBlocker.entries.forEach { blocker ->
                OneRowSettingsCard(
                    title = stringResource(blocker.titleRes),
                    selected = blocker in selectedBlockers,
                    isCheckbox = true,
                    onInfoClick = { onInfoClick(blocker.infoType) },
                    onClick = { onBlockerClick(blocker) },
                )
            }
        }
    }
}
