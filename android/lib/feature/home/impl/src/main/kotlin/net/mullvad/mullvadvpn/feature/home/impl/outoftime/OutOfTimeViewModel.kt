package net.mullvad.mullvadvpn.feature.home.impl.outoftime

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Named
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.common.util.ACCOUNT_EXPIRY_POLL_INTERVAL
import net.mullvad.mullvadvpn.lib.common.util.launchOnStart
import net.mullvad.mullvadvpn.lib.di.IS_PLAY_BUILD
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.DeviceState
import net.mullvad.mullvadvpn.lib.model.DisconnectReason
import net.mullvad.mullvadvpn.lib.model.WebsiteAuthToken
import net.mullvad.mullvadvpn.lib.payment.util.isSuccess
import net.mullvad.mullvadvpn.lib.payment.util.status
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.repository.PaymentLogic
import net.mullvad.mullvadvpn.lib.repository.PlayPaymentLogic.Companion.VERIFICATION_POLL_INTERVAL
import net.mullvad.mullvadvpn.lib.usecase.OutOfTimeUseCase

@Suppress("LongParameterList")
@AssistedInject
class OutOfTimeViewModel(
    private val accountRepository: AccountRepository,
    private val deviceRepository: DeviceRepository,
    private val paymentUseCase: PaymentLogic,
    private val outOfTimeUseCase: OutOfTimeUseCase,
    private val connectionProxy: ConnectionProxy,
    @Assisted activityLifecycle: Lifecycle,
    @Named(IS_PLAY_BUILD) isPlayBuild: Boolean,
) : ViewModel() {

    private val _uiSideEffect = Channel<UiSideEffect>()
    val uiSideEffect =
        merge(_uiSideEffect.receiveAsFlow(), notOutOfTimeEffect(), revokedDeviceEffect())

    val uiState: StateFlow<Lc<Unit, OutOfTimeUiState>> =
        combine(
                connectionProxy.tunnelState,
                deviceRepository.deviceState.filterNotNull(),
                paymentUseCase.paymentAvailability,
            ) { tunnelState, deviceState, paymentAvailability ->
                Lc.Content(
                    OutOfTimeUiState(
                        tunnelState = tunnelState,
                        deviceName = deviceState.displayName(),
                        showSitePayment = !isPlayBuild,
                        paymentStatus = paymentAvailability?.status(),
                    ),
                )
            }
            .launchOnStart { deviceRepository.updateDevice() }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                Lc.Loading(Unit),
            )

    init {
        viewModelScope.launch {
            activityLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { pollAccountExpiry() }
        }
        viewModelScope.launch {
            activityLifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                pollPurchaseVerification()
            }
        }
    }

    fun onSitePaymentClick() {
        viewModelScope.launch {
            val wwwAuthToken = accountRepository.getWebsiteAuthToken()
            _uiSideEffect.send(UiSideEffect.OpenAccountView(wwwAuthToken))
        }
    }

    fun onDisconnectClick() {
        viewModelScope.launch {
            connectionProxy.disconnect(DisconnectReason.USER_INITIATED_OUT_OF_TIME).onLeft {
                _uiSideEffect.send(UiSideEffect.GenericError)
            }
        }
    }

    private suspend fun updateAccountExpiry() {
        accountRepository.fetchAccountData()
    }

    private fun notOutOfTimeEffect() =
        outOfTimeUseCase.isOutOfTime
            .filter { it == false }
            .map {
                paymentUseCase.resetPurchaseResult()
                UiSideEffect.OpenConnectScreen
            }

    private fun revokedDeviceEffect() =
        deviceRepository.deviceState.filterIsInstance<DeviceState.Revoked>().map {
            UiSideEffect.DeviceRevoked
        }

    private suspend fun pollAccountExpiry() {
        while (true) {
            updateAccountExpiry()
            delay(ACCOUNT_EXPIRY_POLL_INTERVAL)
        }
    }

    private suspend fun pollPurchaseVerification() {
        while (true) {
            // We do not want to retry verification if it fails, since we are already polling
            // for it.
            if (paymentUseCase.verifyPurchases(maxAttempts = 0).isSuccess()) {
                updateAccountExpiry()
            }
            delay(VERIFICATION_POLL_INTERVAL)
        }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(OutOfTimeViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): OutOfTimeViewModel {
            return create(requireNotNull(extras[LifecycleKey]))
        }

        fun create(activityLifecycle: Lifecycle): OutOfTimeViewModel
    }

    companion object {
        val LifecycleKey = object : CreationExtras.Key<Lifecycle> {}
    }
}

sealed interface UiSideEffect {
    data class OpenAccountView(val token: WebsiteAuthToken?) : UiSideEffect

    data object OpenConnectScreen : UiSideEffect

    data object DeviceRevoked : UiSideEffect

    data object GenericError : UiSideEffect
}
