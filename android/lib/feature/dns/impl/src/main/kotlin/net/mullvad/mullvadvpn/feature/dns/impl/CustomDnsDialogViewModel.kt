package net.mullvad.mullvadvpn.feature.dns.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.dns.api.CustomDnsNavKey
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.common.util.customDnsAddresses
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.Settings
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.usecase.DeleteCustomDnsUseCase
import org.apache.commons.validator.routines.InetAddressValidator

sealed interface CustomDnsDialogSideEffect {
    data class Complete(val isDnsListEmpty: Boolean) : CustomDnsDialogSideEffect

    data object Error : CustomDnsDialogSideEffect
}

data class CustomDnsDialogViewState(
    val input: String,
    val validationError: ValidationError?,
    val isAllowLanEnabled: Boolean,
    val isIpv6Enabled: Boolean,
    val index: Int?,
) {
    val isNewEntry = index == null
    val isIpv6: Boolean = input.isIpv6()
    val isLocal: Boolean = input.isLocalAddress()

    fun isValid() = validationError == null

    private fun String.isLocalAddress(): Boolean =
        isValid() && InetAddress.getByName(this).isLocalAddress()

    private fun String.isIpv6(): Boolean = isValid() && InetAddress.getByName(this) is Inet6Address

    private fun InetAddress.isLocalAddress(): Boolean = isLinkLocalAddress || isSiteLocalAddress
}

sealed interface ValidationError {
    sealed interface InvalidAddress : ValidationError {
        data object Blank : InvalidAddress

        data object InvalidIp : InvalidAddress
    }

    data object DuplicateAddress : ValidationError
}

@AssistedInject
class CustomDnsDialogViewModel(
    @Assisted navArgs: CustomDnsNavKey,
    private val repository: SettingsRepository,
    private val inetAddressValidator: InetAddressValidator,
    private val deleteCustomDnsUseCase: DeleteCustomDnsUseCase,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val settings = MutableStateFlow<Settings?>(null)
    private val currentIndex = MutableStateFlow(navArgs.index)
    private val _ipAddressInput = MutableStateFlow(navArgs.initialValue ?: EMPTY_STRING)

    val uiState: StateFlow<CustomDnsDialogViewState> =
        combine(_ipAddressInput, currentIndex, settings.filterNotNull()) {
                input,
                currentIndex,
                settings ->
                CustomDnsDialogViewState(
                    input = input,
                    validationError =
                        input
                            .validateDnsEntry(currentIndex, settings.customDnsAddresses())
                            .leftOrNull(),
                    isAllowLanEnabled = settings.allowLan,
                    isIpv6Enabled = settings.tunnelOptions.enableIpv6,
                    index = currentIndex,
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                CustomDnsDialogViewState(
                    input = _ipAddressInput.value,
                    validationError = null,
                    isAllowLanEnabled = false,
                    isIpv6Enabled = false,
                    index = null,
                ),
            )

    private val _uiSideEffect = Channel<CustomDnsDialogSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    init {
        viewModelScope.launch { settings.emit(repository.settingsUpdates.filterNotNull().first()) }
    }

    private fun String.validateDnsEntry(
        index: Int?,
        dnsList: List<InetAddress>,
    ): Either<ValidationError, InetAddress> = either {
        ensure(isNotBlank()) { ValidationError.InvalidAddress.Blank }
        ensure(isValidIp()) { ValidationError.InvalidAddress.InvalidIp }
        val inetAddress = InetAddress.getByName(this@validateDnsEntry)
        ensure(!inetAddress.isDuplicateDnsEntry(index, dnsList)) {
            ValidationError.DuplicateAddress
        }
        inetAddress
    }

    fun onDnsInputChange(ipAddress: String) {
        _ipAddressInput.value = ipAddress
    }

    fun onSaveDnsClick() =
        viewModelScope.launch(dispatcher) {
            if (!uiState.value.isValid()) return@launch

            val address = InetAddress.getByName(uiState.value.input)

            val index = uiState.value.index
            val result =
                if (index != null) {
                    repository.setCustomDns(index = index, address = address)
                } else {
                    repository.addCustomDns(address = address)
                }

            result.fold(
                { _uiSideEffect.send(CustomDnsDialogSideEffect.Error) },
                { _uiSideEffect.send(CustomDnsDialogSideEffect.Complete(false)) },
            )
        }

    fun onRemoveDnsClick(index: Int) =
        viewModelScope.launch(dispatcher) {
            deleteCustomDnsUseCase
                .invoke(index)
                .fold(
                    { _uiSideEffect.send(CustomDnsDialogSideEffect.Error) },
                    { _uiSideEffect.send(CustomDnsDialogSideEffect.Complete(it == 0)) },
                )
        }

    private fun String.isValidIp(): Boolean {
        return inetAddressValidator.isValid(this)
    }

    private fun InetAddress.isDuplicateDnsEntry(
        currentIndex: Int? = null,
        dnsList: List<InetAddress>,
    ): Boolean =
        dnsList.withIndex().any { [index, entry] ->
            if (index == currentIndex) {
                // Ignore current index, it may be the same
                false
            } else {
                entry == this
            }
        }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(CustomDnsDialogViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): CustomDnsDialogViewModel {
            return create(requireNotNull(extras[CustomDnsNavKey]))
        }

        fun create(
            navArgs: CustomDnsNavKey,
        ): CustomDnsDialogViewModel
    }

    companion object {
        private const val EMPTY_STRING = ""
        val CustomDnsNavKey = object : CreationExtras.Key<CustomDnsNavKey> {}
    }
}
