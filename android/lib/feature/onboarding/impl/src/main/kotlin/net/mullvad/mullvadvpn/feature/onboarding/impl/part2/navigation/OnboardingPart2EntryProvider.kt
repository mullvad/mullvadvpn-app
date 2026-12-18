package net.mullvad.mullvadvpn.feature.onboarding.impl.part2.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.scene.DialogSceneStrategy
import kotlinx.parcelize.Parcelize
import net.mullvad.mullvadvpn.core.NavKey2
import net.mullvad.mullvadvpn.core.NavResult
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.core.animation.slideInHorizontalTransition
import net.mullvad.mullvadvpn.core.scene.SingleOverlaySceneStrategy
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingCheckShouldStartPart2NavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoNavKey
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingPart2NavKey
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.ContentBlocker
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettings
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.EditSetting
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OnboardingInfo
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.OnboardingPart2BottomSheet
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.page.SetupSection
import net.mullvad.mullvadvpn.lib.model.MultihopMode

@Parcelize
data class OnboardingEditSettingNavKey(
    val section: SetupSection,
    val contentBlockers: Set<ContentBlocker>,
    val daitaEnabled: Boolean,
    val lanSharingEnabled: Boolean,
    val multihopMode: MultihopMode,
) : NavKey2

@Parcelize
data class OnboardingEditSettingNavResult(
    val contentBlockers: Set<ContentBlocker>,
    val daitaEnabled: Boolean,
    val lanSharingEnabled: Boolean,
    val multihopMode: MultihopMode,
) : NavResult

fun EntryProviderScope<NavKey2>.onboardingPart2Entry(navigator: Navigator) {
    entry<OnboardingPart2NavKey>(
        metadata = slideInHorizontalTransition(),
    ) {
        CustomizeSettings(navigator = navigator)
    }

    entry<OnboardingEditSettingNavKey>(
        metadata = slideInHorizontalTransition(),
    ) { navKey ->
        EditSetting(navigator = navigator, navKey = navKey)
    }

    entry<OnboardingCheckShouldStartPart2NavKey>(metadata = SingleOverlaySceneStrategy.overlay()) {
        OnboardingPart2BottomSheet(navigator = navigator)
    }

    entry<OnboardingInfoNavKey>(metadata = DialogSceneStrategy.dialog()) { navKey ->
        OnboardingInfo(navigator = navigator, infoType = navKey.infoType)
    }
}
