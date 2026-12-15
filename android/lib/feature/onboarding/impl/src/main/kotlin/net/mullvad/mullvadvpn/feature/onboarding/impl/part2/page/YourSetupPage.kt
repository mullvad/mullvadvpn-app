@file:Suppress("MatchingDeclarationName")

package net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page

import android.icu.text.ListFormatter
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
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.ContentBlocker
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.SectionNavigationCard
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview(name = "Your setup")
@Composable
private fun PreviewYourSetupPage() {
    AppTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            YourSetupPage(
                contentBlockers =
                    setOf(ContentBlocker.Ads, ContentBlocker.Trackers, ContentBlocker.SocialMedia),
                showDaitaPage = true,
                daitaEnabled = true,
                multihopMode = MultihopMode.ALWAYS,
                localNetworkSharingEnabled = true,
            )
        }
    }
}

/** The settings shown on the summary page. Used to navigate back to the corresponding page. */
enum class SetupSection {
    LocalNetworkSharing,
    ContentBlockers,
    Daita,
    Multihop,
}

@Composable
fun YourSetupPage(
    modifier: Modifier = Modifier,
    contentBlockers: Set<ContentBlocker>,
    showDaitaPage: Boolean,
    daitaEnabled: Boolean,
    localNetworkSharingEnabled: Boolean,
    multihopMode: MultihopMode,
    onSectionClick: (SetupSection) -> Unit = {},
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
            text = stringResource(R.string.your_setup),
            modifier = Modifier.fillMaxWidth(),
        )
        SectionNavigationCard(
            title = stringResource(R.string.local_network_sharing),
            selection =
                if (localNetworkSharingEnabled) stringResource(R.string.enabled)
                else stringResource(R.string.disabled),
            onClick = { onSectionClick(SetupSection.LocalNetworkSharing) },
        )
        SectionNavigationCard(
            title = stringResource(R.string.dns_content_blockers),
            selection =
                if (contentBlockers.isEmpty()) {
                    stringResource(R.string.disabled)
                } else {
                    contentBlockers.formatAsList()
                },
            onClick = { onSectionClick(SetupSection.ContentBlockers) },
        )
        if (showDaitaPage) {
            SectionNavigationCard(
                title = stringResource(R.string.daita),
                selection =
                    if (daitaEnabled) stringResource(R.string.enabled)
                    else stringResource(R.string.disabled),
                onClick = { onSectionClick(SetupSection.Daita) },
            )
        }
        SectionNavigationCard(
            title = stringResource(R.string.multihop),
            selection =
                when (multihopMode) {
                    MultihopMode.NEVER -> stringResource(R.string.never)
                    MultihopMode.ALWAYS -> stringResource(R.string.always)
                    MultihopMode.WHEN_NEEDED -> stringResource(R.string.when_needed)
                },
            onClick = { onSectionClick(SetupSection.Multihop) },
        )
    }
}

@Composable
private fun Set<ContentBlocker>.formatAsList(): String {
    val orderedBlockers = ContentBlocker.entries.toList().filter { it in this }

    return ListFormatter.getInstance(LocalLocale.current.platformLocale)
        .format(orderedBlockers.map { stringResource(it.titleRes) })
}
