@file:Suppress("MatchingDeclarationName")

package net.mullvad.mullvadvpn.feature.onboarding.impl.part2

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.dropUnlessResumed
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoNavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.BackIconType
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingScaffold
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.navigation.OnboardingEditSettingNavKey
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.navigation.OnboardingEditSettingNavResult
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.ContentBlockersPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.DaitaPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.LocalNetworkSharingPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.MultihopPage
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.SetupSection
import net.mullvad.mullvadvpn.lib.common.compose.dropUnlessResumed as dropUnlessResumedWithResult
import net.mullvad.mullvadvpn.lib.common.util.toggle
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme

@Preview
@Composable
private fun PreviewEditSettingScreen() {
    AppTheme {
        EditSettingScreen(
            section = SetupSection.Multihop,
            contentBlockers = emptySet(),
            daitaEnabled = false,
            lanSharingEnabled = false,
            multihopMode = MultihopMode.WHEN_NEEDED,
            onBackClick = {},
            onInfoClick = {},
            onSelectMultihopMode = {},
            onDaitaEnabledChange = {},
            onContentBlockerClick = {},
            onLanSharingEnabledChange = {},
        )
    }
}

@Composable
fun EditSetting(navigator: Navigator, navKey: OnboardingEditSettingNavKey) {
    var contentBlockers by rememberSaveable { mutableStateOf(navKey.contentBlockers) }
    var daitaEnabled by rememberSaveable { mutableStateOf(navKey.daitaEnabled) }
    var lanSharingEnabled by rememberSaveable { mutableStateOf(navKey.lanSharingEnabled) }
    var multihopMode by rememberSaveable { mutableStateOf(navKey.multihopMode) }

    val goBackWithResult = {
        navigator.goBack(
            OnboardingEditSettingNavResult(
                contentBlockers = contentBlockers,
                daitaEnabled = daitaEnabled,
                lanSharingEnabled = lanSharingEnabled,
                multihopMode = multihopMode,
            ),
        )
    }

    // Make sure the result is returned even when the user swipes back
    BackHandler(onBack = goBackWithResult)

    EditSettingScreen(
        section = navKey.section,
        contentBlockers = contentBlockers,
        daitaEnabled = daitaEnabled,
        multihopMode = multihopMode,
        lanSharingEnabled = lanSharingEnabled,
        onBackClick = dropUnlessResumed(block = goBackWithResult),
        onInfoClick =
            dropUnlessResumedWithResult { infoType ->
                navigator.navigate(OnboardingInfoNavKey(infoType = infoType))
            },
        onSelectMultihopMode = { multihopMode = it },
        onDaitaEnabledChange = { daitaEnabled = it },
        onLanSharingEnabledChange = { lanSharingEnabled = it },
        onContentBlockerClick = { blocker ->
            contentBlockers = contentBlockers.toggle(blocker)
        },
    )
}

@Composable
fun EditSettingScreen(
    section: SetupSection,
    contentBlockers: Set<ContentBlocker>,
    daitaEnabled: Boolean,
    lanSharingEnabled: Boolean,
    multihopMode: MultihopMode,
    onBackClick: () -> Unit,
    onInfoClick: (OnboardingInfoType) -> Unit,
    onSelectMultihopMode: (MultihopMode) -> Unit,
    onDaitaEnabledChange: (Boolean) -> Unit,
    onLanSharingEnabledChange: (Boolean) -> Unit,
    onContentBlockerClick: (ContentBlocker) -> Unit,
) {
    OnboardingScaffold(
        backIcon = BackIconType.Arrow,
        scrollEnabled = false,
        topMargin = null,
        sideMargin = null,
        onBackClick = onBackClick,
        bottomBar = {},
    ) {
        when (section) {
            SetupSection.LocalNetworkSharing ->
                LocalNetworkSharingPage(
                    enabled = lanSharingEnabled,
                    onEnabledChange = onLanSharingEnabledChange,
                )
            SetupSection.ContentBlockers ->
                ContentBlockersPage(
                    selectedBlockers = contentBlockers,
                    onBlockerClick = onContentBlockerClick,
                    onInfoClick = onInfoClick,
                )
            SetupSection.Daita ->
                DaitaPage(
                    enabled = daitaEnabled,
                    onEnabledChange = onDaitaEnabledChange,
                    onInfoClick = onInfoClick,
                )
            SetupSection.Multihop ->
                MultihopPage(
                    selectedMode = multihopMode,
                    onSelectMultihopMode = onSelectMultihopMode,
                    onInfoClick = onInfoClick,
                )
        }
    }
}
