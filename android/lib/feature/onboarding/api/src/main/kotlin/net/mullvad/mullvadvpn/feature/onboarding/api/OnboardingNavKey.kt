package net.mullvad.mullvadvpn.feature.onboarding.api

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import net.mullvad.mullvadvpn.core.NavKey2
import net.mullvad.mullvadvpn.core.NavResult

@Parcelize data class OnboardingNavKey(val step: OnboardingStep) : NavKey2

@Parcelize data object OnboardingCheckShouldStartPart2NavKey : NavKey2

@Parcelize data object OnboardingPart2NavKey : NavKey2

@Parcelize data class OnboardingInfoNavKey(val infoType: OnboardingInfoType) : NavKey2

@Parcelize data object OnboardingConnectNavResult : NavResult

@Parcelize
data class OnboardingCheckShouldStartPart2NavResult(val startOnboarding: Boolean) : NavResult

@Parcelize data object OnboardingCompletePart2NavResult : NavResult

@Parcelize
sealed interface OnboardingStep : Parcelable {
    data object AddTime : OnboardingStep

    data object Notifications : OnboardingStep

    data object ReadyToConnect : OnboardingStep
}

@Parcelize
sealed interface GoodToKnowStep : OnboardingStep {
    data object GoodToKnow1 : GoodToKnowStep

    data object GoodToKnow2 : GoodToKnowStep
}

@Parcelize
enum class OnboardingInfoType : Parcelable {
    GoodPrivacyGoodPerf,
    BetterPrivacyLowerPerf,
    WhenNeededMultihop,
    Ads,
    Trackers,
    Malware,
    Gambling,
    AdultContent,
    SocialMedia,
    Daita,
}
