package net.mullvad.mullvadvpn.feature.onboarding.impl.part2

import android.os.Parcelable
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.raise.either
import co.touchlab.kermit.Logger
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingInfoType
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.navigation.OnboardingEditSettingNavResult
import net.mullvad.mullvadvpn.lib.common.util.toggle
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.DefaultDnsOptions
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.repository.WireguardConstraintsRepository
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

data class CustomizeSettingsUiState(
    val privacyPolicy: PrivacyPolicy = PrivacyPolicy.GoodPrivacyGoodPerf,
    val multihopMode: MultihopMode = MultihopMode.ALWAYS,
    val daitaEnabled: Boolean = false,
    val showDaitaPage: Boolean = false,
    val lanSharingEnabled: Boolean = false,
    val contentBlockers: Set<ContentBlocker> = privacyPolicy.contentBlockers(),
)

sealed interface CustomizeSettingsSideEffect {
    data class CloseScreen(val didCompleteOnboarding: Boolean) : CustomizeSettingsSideEffect

    sealed interface ShowToast : CustomizeSettingsSideEffect {
        data object FailedToApplySettings : ShowToast
    }
}

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class CustomizeSettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val wireguardConstraintsRepository: WireguardConstraintsRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val _uiSideEffect = Channel<CustomizeSettingsSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private val _uiState = MutableStateFlow(CustomizeSettingsUiState())
    val uiState = _uiState.asStateFlow()

    fun onPrivacyPolicySelected(policy: PrivacyPolicy) {
        _uiState.update {
            it.copy(
                privacyPolicy = policy,
                contentBlockers = policy.contentBlockers(),
                showDaitaPage = policy == PrivacyPolicy.BetterPrivacyLowerPerf,
                daitaEnabled = policy == PrivacyPolicy.BetterPrivacyLowerPerf && it.daitaEnabled,
            )
        }
    }

    fun onSelectMultihopMode(mode: MultihopMode) {
        _uiState.update { it.copy(multihopMode = mode) }
    }

    fun onDaitaEnabledChange(enabled: Boolean) {
        _uiState.update { it.copy(daitaEnabled = enabled) }
    }

    fun onLanSharingEnabledChange(enabled: Boolean) {
        _uiState.update { it.copy(lanSharingEnabled = enabled) }
    }

    fun onUpdateContentBlocker(blocker: ContentBlocker) {
        _uiState.update {
            val updated = it.contentBlockers.toggle(blocker)
            it.copy(contentBlockers = updated)
        }
    }

    fun onEditSettingResult(result: OnboardingEditSettingNavResult) {
        _uiState.update {
            it.copy(
                contentBlockers = result.contentBlockers,
                daitaEnabled = result.daitaEnabled,
                multihopMode = result.multihopMode,
                lanSharingEnabled = result.lanSharingEnabled,
            )
        }
    }

    fun onApplySettings() = viewModelScope.launch {
        val state = uiState.value

        either {
            wireguardConstraintsRepository.setMultihop(state.multihopMode).bind()
            settingsRepository.setDaitaEnabled(state.daitaEnabled).bind()
            settingsRepository.setLocalNetworkSharing(state.lanSharingEnabled).bind()
            settingsRepository
                .updateContentBlockers {
                    state.contentBlockers.toDnsOptions()
                }
                .bind()
        }
            .onLeft { err ->
                // If this happens we could technically be in a state where some settings where
                // saved successfully, while some other failed. We don't think it is worth adding
                // logic for rollbacks or similar.
                Logger.e("Failed to apply onboarding settings: $err")
                _uiSideEffect.send(CustomizeSettingsSideEffect.ShowToast.FailedToApplySettings)
            }
            .onRight {
                preferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.COMPLETED)
                _uiSideEffect.send(
                    CustomizeSettingsSideEffect.CloseScreen(didCompleteOnboarding = true),
                )
            }
    }

    fun onSkipOnboarding() = viewModelScope.launch {
        preferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.COMPLETED)
        _uiSideEffect.send(CustomizeSettingsSideEffect.CloseScreen(didCompleteOnboarding = false))
    }
}

enum class PrivacyPolicy {
    GoodPrivacyGoodPerf,
    BetterPrivacyLowerPerf,
}

@Parcelize
enum class ContentBlocker(@StringRes val titleRes: Int, val infoType: OnboardingInfoType) :
    Parcelable {
    Ads(R.string.block_ads_title, OnboardingInfoType.Ads),
    Trackers(R.string.block_trackers_title, OnboardingInfoType.Trackers),
    Malware(R.string.block_malware_title, OnboardingInfoType.Malware),
    Gambling(R.string.block_gambling_title, OnboardingInfoType.Gambling),
    AdultContent(R.string.block_adult_content_title, OnboardingInfoType.AdultContent),
    SocialMedia(R.string.block_social_media_title, OnboardingInfoType.SocialMedia),
}

internal fun Set<ContentBlocker>.toDnsOptions(): DefaultDnsOptions =
    DefaultDnsOptions(
        blockAds = contains(ContentBlocker.Ads),
        blockTrackers = contains(ContentBlocker.Trackers),
        blockMalware = contains(ContentBlocker.Malware),
        blockAdultContent = contains(ContentBlocker.AdultContent),
        blockGambling = contains(ContentBlocker.Gambling),
        blockSocialMedia = contains(ContentBlocker.SocialMedia),
    )

internal fun PrivacyPolicy.contentBlockers(): Set<ContentBlocker> =
    when (this) {
        PrivacyPolicy.GoodPrivacyGoodPerf ->
            setOf(
                ContentBlocker.Ads,
                ContentBlocker.Trackers,
                ContentBlocker.Malware,
            )
        PrivacyPolicy.BetterPrivacyLowerPerf -> ContentBlocker.entries.toSet()
    }
