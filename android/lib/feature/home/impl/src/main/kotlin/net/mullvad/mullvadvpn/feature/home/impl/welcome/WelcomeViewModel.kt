package net.mullvad.mullvadvpn.feature.home.impl.welcome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.AccountNumber
import net.mullvad.mullvadvpn.lib.model.DisconnectReason
import net.mullvad.mullvadvpn.lib.model.WebsiteAuthToken
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository

@AssistedInject
class WelcomeViewModel(
    private val connectionProxy: ConnectionProxy,
    deviceRepository: DeviceRepository,
    @Assisted showPasswordManager: Boolean,
) : ViewModel() {
    private val _uiSideEffect = Channel<UiSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    val uiState =
        combine(
                connectionProxy.tunnelState,
                deviceRepository.deviceState.filterNotNull(),
            ) { tunnelState, deviceState ->
                Lc.Content(
                    WelcomeUiState(
                        tunnelState = tunnelState,
                        accountNumber = deviceState.accountNumber(),
                        deviceName = deviceState.displayName(),
                    ),
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                Lc.Loading(Unit),
            )

    init {
        if (showPasswordManager) {
            viewModelScope.launch {
                val accountNumber = uiState.mapNotNull { it.contentOrNull()?.accountNumber }.first()
                _uiSideEffect.send(UiSideEffect.StoreCredentialsRequest(accountNumber))
            }
        }
    }

    fun onDisconnectClick() {
        viewModelScope.launch {
            connectionProxy.disconnect(DisconnectReason.USER_INITIATED_WELCOME).onLeft {
                _uiSideEffect.send(UiSideEffect.GenericError)
            }
        }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(WelcomeViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): WelcomeViewModel {
            return create(requireNotNull(extras[ShowPasswordManagerKey]))
        }

        fun create(
            showPasswordManager: Boolean,
        ): WelcomeViewModel
    }

    companion object {
        val ShowPasswordManagerKey = object : CreationExtras.Key<Boolean> {}
    }
}

sealed interface UiSideEffect {
    data class OpenAccountView(val token: WebsiteAuthToken?) : UiSideEffect

    data class StoreCredentialsRequest(val accountNumber: AccountNumber) : UiSideEffect

    data object GenericError : UiSideEffect
}
