package net.mullvad.mullvadvpn.feature.vpnsettings.impl.mtu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.Mtu
import net.mullvad.mullvadvpn.lib.model.ParseMtuError
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository

@AssistedInject
class MtuDialogViewModel(
    @Assisted private val initialMtu: Mtu?,
    private val repository: SettingsRepository,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _mtuInput = MutableStateFlow(initialMtu?.value?.toString().orEmpty())
    private val _inputError = MutableStateFlow<ParseMtuError?>(null)

    val uiState: StateFlow<MtuDialogUiState> =
        combine(_mtuInput, _inputError, ::createState)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                createState(_mtuInput.value, _inputError.value),
            )

    private val _uiSideEffect = Channel<MtuDialogSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private fun createState(mtuInput: String, parseMtuError: ParseMtuError?) =
        MtuDialogUiState(
            mtuInput = mtuInput,
            inputError = parseMtuError,
            showResetToDefault = initialMtu != null,
        )

    fun onInputChanged(value: String) {
        _mtuInput.value = value
        _inputError.value = null
    }

    fun onSaveClick(mtuValue: String) =
        viewModelScope.launch(dispatcher) {
            val mtu =
                Mtu.fromString(mtuValue)
                    .fold(
                        {
                            _inputError.value = it
                            return@launch
                        },
                        { it },
                    )
            repository
                .setWireguardMtu(mtu)
                .fold(
                    { _uiSideEffect.send(MtuDialogSideEffect.Error) },
                    { _uiSideEffect.send(MtuDialogSideEffect.Complete) },
                )
        }

    fun onRestoreClick() =
        viewModelScope.launch(dispatcher) {
            repository
                .resetWireguardMtu()
                .fold(
                    { _uiSideEffect.send(MtuDialogSideEffect.Error) },
                    { _uiSideEffect.send(MtuDialogSideEffect.Complete) },
                )
        }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(MtuDialogViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): MtuDialogViewModel {
            return create(extras[InitialMtuKey])
        }

        fun create(initialMtu: Mtu?): MtuDialogViewModel
    }

    companion object {
        val InitialMtuKey = object : CreationExtras.Key<Mtu?> {}
    }
}

sealed interface MtuDialogSideEffect {
    data object Complete : MtuDialogSideEffect

    data object Error : MtuDialogSideEffect
}

data class MtuDialogUiState(
    val mtuInput: String,
    val inputError: ParseMtuError?,
    val showResetToDefault: Boolean,
)
