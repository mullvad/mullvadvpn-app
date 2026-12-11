package net.mullvad.mullvadvpn.feature.home.impl.connect

import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.applisting.api.ResolveAppListingUseCase
import net.mullvad.mullvadvpn.feature.home.impl.connect.notificationbanner.InAppNotificationController
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.common.util.combine
import net.mullvad.mullvadvpn.lib.common.util.daysLeft
import net.mullvad.mullvadvpn.lib.common.util.launchOnStart
import net.mullvad.mullvadvpn.lib.common.util.withPrev
import net.mullvad.mullvadvpn.lib.di.IS_PLAY_BUILD
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.ActionAfterDisconnect
import net.mullvad.mullvadvpn.lib.model.ConnectError
import net.mullvad.mullvadvpn.lib.model.DeviceState
import net.mullvad.mullvadvpn.lib.model.DisconnectReason
import net.mullvad.mullvadvpn.lib.model.PrepareError
import net.mullvad.mullvadvpn.lib.model.TunnelState
import net.mullvad.mullvadvpn.lib.model.WebsiteAuthToken
import net.mullvad.mullvadvpn.lib.payment.model.VerificationResult
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.ChangelogRepository
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.repository.NewDeviceRepository
import net.mullvad.mullvadvpn.lib.repository.OnboardingCompleteRepository
import net.mullvad.mullvadvpn.lib.repository.PaymentLogic
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.usecase.ConnectionPathUseCase
import net.mullvad.mullvadvpn.lib.usecase.LastKnownLocationUseCase
import net.mullvad.mullvadvpn.lib.usecase.MultihopGuideMigrationHintUseCase
import net.mullvad.mullvadvpn.lib.usecase.OutOfTimeUseCase
import net.mullvad.mullvadvpn.lib.usecase.SelectedLocationTitleUseCase
import net.mullvad.mullvadvpn.lib.usecase.SystemVpnSettingsAvailableUseCase
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@Suppress("LongParameterList", "TooManyFunctions")
@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class, binding<ViewModel>())
class ConnectViewModel(
    private val accountRepository: AccountRepository,
    private val deviceRepository: DeviceRepository,
    relayListRepository: RelayListRepository,
    private val changelogRepository: ChangelogRepository,
    connectionPath: ConnectionPathUseCase,
    inAppNotificationController: InAppNotificationController,
    private val newDeviceRepository: NewDeviceRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    selectedLocationTitleUseCase: SelectedLocationTitleUseCase,
    private val outOfTimeUseCase: OutOfTimeUseCase,
    private val paymentUseCase: PaymentLogic,
    private val connectionProxy: ConnectionProxy,
    lastKnownLocationUseCase: LastKnownLocationUseCase,
    private val systemVpnSettingsUseCase: SystemVpnSettingsAvailableUseCase,
    @Named(IS_PLAY_BUILD) isPlayBuild: Boolean,
    private val resolveAppListing: ResolveAppListingUseCase,
    multihopGuideMigrationHintUseCase: MultihopGuideMigrationHintUseCase,
    private val onboardingCompleteRepository: OnboardingCompleteRepository,
) : ViewModel() {
    private val _uiSideEffect = Channel<UiSideEffect>()
    private var initiateOnboardingJob: Job? = null

    val uiSideEffect =
        merge(
            _uiSideEffect.receiveAsFlow(),
            outOfTimeEffect(),
            revokedDeviceEffect(),
            showNotificationPromptEffect(),
        )

    val uiState: StateFlow<ConnectUiState> =
        combine(
                connectionPath(),
                relayListRepository.relayList,
                selectedLocationTitleUseCase(),
                inAppNotificationController.notifications,
                connectionProxy.tunnelState.onEach(::checkInitiateOnboarding).withPrev(),
                lastKnownLocationUseCase.lastKnownDisconnectedLocation,
                accountRepository.accountData,
                deviceRepository.deviceState.map { it?.displayName() },
                multihopGuideMigrationHintUseCase(),
            ) {
                connectionPath,
                relayList,
                selectedRelayItemTitle,
                notifications,
                [tunnelState, prevTunnelState],
                lastKnownDisconnectedLocation,
                accountData,
                deviceName,
                showMigrationGuideNotificationDot ->
                ConnectUiState(
                    internetLocation =
                        when (tunnelState) {
                            is TunnelState.Disconnected ->
                                tunnelState.location ?: lastKnownDisconnectedLocation

                            is TunnelState.Connecting -> tunnelState.location
                            is TunnelState.Connected -> tunnelState.location
                            is TunnelState.Disconnecting ->
                                when (tunnelState.actionAfterDisconnect) {
                                    ActionAfterDisconnect.Nothing -> lastKnownDisconnectedLocation
                                    ActionAfterDisconnect.Block -> lastKnownDisconnectedLocation
                                    // Keep the previous connected location when reconnecting, after
                                    // this state we will reach Connecting with the new relay
                                    // location
                                    ActionAfterDisconnect.Reconnect -> prevTunnelState?.location()
                                }

                            is TunnelState.Error -> lastKnownDisconnectedLocation
                        },
                    selectedRelayItemTitle =
                        if (tunnelState is TunnelState.Disconnected) {
                            selectedRelayItemTitle
                        } else {
                            null
                        },
                    tunnelState = tunnelState,
                    hops = connectionPath,
                    locations = relayList.flatMap { it.cities }.map { it.latLong },
                    inAppNotification = notifications.firstOrNull(),
                    deviceName = deviceName,
                    daysLeftUntilExpiry = accountData?.expiryDate?.daysLeft(),
                    isPlayBuild = isPlayBuild,
                    showMigrationGuideNotificationDot = showMigrationGuideNotificationDot,
                )
            }
            .launchOnStart { accountRepository.fetchAccountData(ignoreLastSuccessful = false) }
            .launchOnStart { deviceRepository.updateDevice() }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                ConnectUiState.INITIAL,
            )

    init {
        viewModelScope.launch {
            if (paymentUseCase.verifyPurchases().getOrNull() is VerificationResult.Success) {
                accountRepository.fetchAccountData()
            }
        }
    }

    suspend fun checkInitiateOnboarding(tunnelState: TunnelState) {
        if (initiateOnboardingJob?.isActive == true) return

        if (
            tunnelState is TunnelState.Connected &&
                userPreferencesRepository.onboardingCheckpoint().first() ==
                    OnboardingCheckpoint.PART_1_COMPLETED
        ) {
            initiateOnboardingJob = viewModelScope.launch {
                delay(1.seconds)
                _uiSideEffect.send(UiSideEffect.CheckShouldStartOnboardingPart2)
            }
        }
    }

    fun setShouldStartOnboardingPart2(startOnboarding: Boolean) = viewModelScope.launch {
        if (startOnboarding) {
            userPreferencesRepository.setOnboardingCheckpoint(
                OnboardingCheckpoint.PART_2_STARTED,
            )
            _uiSideEffect.send(UiSideEffect.StartOnboardingPart2)
        } else {
            userPreferencesRepository.setOnboardingCheckpoint(
                OnboardingCheckpoint.COMPLETED,
            )
        }
    }

    fun onDisconnectClick() {
        viewModelScope.launch {
            connectionProxy.disconnect(DisconnectReason.USER_INITIATED_DISCONNECT_BUTTON).onLeft {
                _uiSideEffect.send(UiSideEffect.ConnectError.Generic)
            }
        }
    }

    fun onReconnectClick() {
        viewModelScope.launch {
            connectionProxy.reconnect().onLeft {
                _uiSideEffect.send(UiSideEffect.ConnectError.Generic)
            }
        }
    }

    fun onConnectClick() {
        viewModelScope.launch {
            connectionProxy.connect().onLeft { connectError ->
                when (connectError) {
                    is ConnectError.Unknown -> _uiSideEffect.send(UiSideEffect.ConnectError.Generic)
                    is ConnectError.NotPrepared ->
                        _uiSideEffect.send(UiSideEffect.NotPrepared(connectError.error))
                }
            }
        }
    }

    fun createVpnProfileResult(hasVpnPermission: Boolean) {
        viewModelScope.launch {
            if (hasVpnPermission) {
                connectionProxy.connect()
            } else {
                // Either the user denied the permission or another always-on-vpn is active (if
                // Android 11+ and run from Android Studio)
                // If we don't have vpn system settings available we assume that there is no other
                // always-on-vpn active.
                _uiSideEffect.send(
                    UiSideEffect.ConnectError.PermissionDenied(systemVpnSettingsUseCase()),
                )
            }
        }
    }

    fun onCancelClick() {
        viewModelScope.launch {
            connectionProxy.disconnect(DisconnectReason.USER_INITIATED_CANCEL_BUTTON).onLeft {
                _uiSideEffect.send(UiSideEffect.ConnectError.Generic)
            }
        }
    }

    fun onManageAccountClick() {
        viewModelScope.launch {
            val wwwAuthToken = accountRepository.getWebsiteAuthToken()
            _uiSideEffect.send(UiSideEffect.OpenAccountManagementPageInBrowser(wwwAuthToken))
        }
    }

    fun openAppListing() = viewModelScope.launch {
        val target = resolveAppListing()
        val sideEffect =
            UiSideEffect.OpenUri(
                uri = target.listingUri.toUri(),
                errorMessage = target.errorMessage,
            )
        _uiSideEffect.send(sideEffect)
    }

    fun dismissNewDeviceNotification() {
        newDeviceRepository.clearNewDeviceCreatedNotification()
    }

    fun dismissAndroid16UpgradeWarning() = viewModelScope.launch {
        userPreferencesRepository.setShowAndroid16ConnectWarning(false)
    }

    fun dismissNewChangelogNotification() = viewModelScope.launch {
        changelogRepository.setDismissNewChangelogNotification()
    }

    fun dismissMultihopMigrationWarning() = viewModelScope.launch {
        userPreferencesRepository.setHasDismissedMultihopMigrationGuideBanner()
    }

    fun showOnboardingCompleteNotification() {
        onboardingCompleteRepository.showOnboardingAllSetNotification()
    }

    fun dismissOnboardingCompleteNotification() {
        onboardingCompleteRepository.dismissOnboardingAllSetNotification()
    }

    fun onLearnMoreAboutPrivacyClick() = viewModelScope.launch {
        _uiSideEffect.send(
            UiSideEffect.OpenStringResourceUri(
                uri = R.string.learn_more_about_privacy_url,
                errorMessage = R.string.error_occurred,
            ),
        )
    }

    fun setHasShownNotificationPrompt() = viewModelScope.launch {
        userPreferencesRepository.setNotificationPermissionAsked()
    }

    private fun outOfTimeEffect() =
        outOfTimeUseCase.isOutOfTime.filter { it == true }.map { UiSideEffect.OutOfTime }

    private fun revokedDeviceEffect() =
        deviceRepository.deviceState.filterIsInstance<DeviceState.Revoked>().map {
            UiSideEffect.RevokedDevice
        }

    private fun showNotificationPromptEffect() =
        userPreferencesRepository
            .notificationPermissionAsked()
            .filter { !it }
            .map { UiSideEffect.ShowNotificationPermissionPrompt }

    sealed interface UiSideEffect {
        data class OpenAccountManagementPageInBrowser(val token: WebsiteAuthToken?) : UiSideEffect

        data object OutOfTime : UiSideEffect

        data class OpenUri(val uri: Uri, val errorMessage: String) : UiSideEffect

        data class OpenStringResourceUri(
            @StringRes val uri: Int,
            @StringRes val errorMessage: Int,
        ) : UiSideEffect

        data object RevokedDevice : UiSideEffect

        data class NotPrepared(val prepareError: PrepareError) : UiSideEffect

        sealed interface ConnectError : UiSideEffect {
            data object Generic : ConnectError

            data class PermissionDenied(val systemVpnSettingsAvailable: Boolean) : ConnectError
        }

        data object ShowNotificationPermissionPrompt : UiSideEffect

        data object CheckShouldStartOnboardingPart2 : UiSideEffect

        data object StartOnboardingPart2 : UiSideEffect
    }
}
