package net.mullvad.mullvadvpn.feature.apiaccess.impl.screen.save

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.apiaccess.api.SaveApiAccessMethodNavKey
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.ApiAccessMethod
import net.mullvad.mullvadvpn.lib.model.ApiAccessMethodId
import net.mullvad.mullvadvpn.lib.model.ApiAccessMethodName
import net.mullvad.mullvadvpn.lib.model.NewAccessMethodSetting
import net.mullvad.mullvadvpn.lib.repository.ApiAccessRepository

@AssistedInject
class SaveApiAccessMethodViewModel(
    @Assisted navArgs: SaveApiAccessMethodNavKey,
    private val apiAccessRepository: ApiAccessRepository,
) : ViewModel() {
    private val apiAccessMethodId: ApiAccessMethodId? = navArgs.id
    private val apiAccessMethodName: ApiAccessMethodName = navArgs.name
    private val customProxy: ApiAccessMethod.CustomProxy = navArgs.customProxy

    private val _uiSideEffect = Channel<SaveApiAccessMethodSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()
    private val _uiState = MutableStateFlow(SaveApiAccessMethodUiState())
    val uiState: StateFlow<SaveApiAccessMethodUiState> = _uiState

    init {
        viewModelScope.launch {
            apiAccessRepository
                .testCustomApiAccessMethod(customProxy)
                .fold(
                    {
                        _uiState.update { state ->
                            state.copy(testingState = TestApiAccessMethodState.Result.Failure)
                        }
                    },
                    {
                        _uiState.update { state ->
                            state.copy(testingState = TestApiAccessMethodState.Result.Successful)
                        }
                        save()
                    },
                )
        }
    }

    fun save() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            if (apiAccessMethodId != null) {
                updateAccessMethod(
                    id = apiAccessMethodId,
                    name = apiAccessMethodName,
                    apiAccessMethod = customProxy,
                )
            } else {
                addNewAccessMethod(
                    NewAccessMethodSetting(
                        name = apiAccessMethodName,
                        enabled = true,
                        apiAccessMethod = customProxy,
                    ),
                )
            }
        }
    }

    private suspend fun addNewAccessMethod(newAccessMethodSetting: NewAccessMethodSetting) {
        apiAccessRepository
            .addApiAccessMethod(newAccessMethodSetting)
            .fold(
                { _uiSideEffect.send(SaveApiAccessMethodSideEffect.CouldNotSaveApiAccessMethod) },
                { _uiSideEffect.send(SaveApiAccessMethodSideEffect.SuccessfullyCreatedApiMethod) },
            )
    }

    private suspend fun updateAccessMethod(
        id: ApiAccessMethodId,
        name: ApiAccessMethodName,
        apiAccessMethod: ApiAccessMethod.CustomProxy,
    ) {
        apiAccessRepository
            .updateApiAccessMethod(
                apiAccessMethodId = id,
                apiAccessMethodName = name,
                apiAccessMethod = apiAccessMethod,
            )
            .fold(
                { _uiSideEffect.send(SaveApiAccessMethodSideEffect.CouldNotSaveApiAccessMethod) },
                { _uiSideEffect.send(SaveApiAccessMethodSideEffect.SuccessfullyCreatedApiMethod) },
            )
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(SaveApiAccessMethodViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): SaveApiAccessMethodViewModel {
            return create(requireNotNull(extras[SaveApiAccessMethodNavKey]))
        }

        fun create(
            navArgs: SaveApiAccessMethodNavKey,
        ): SaveApiAccessMethodViewModel
    }

    companion object {
        val SaveApiAccessMethodNavKey = object : CreationExtras.Key<SaveApiAccessMethodNavKey> {}
    }
}

sealed interface SaveApiAccessMethodSideEffect {
    data object SuccessfullyCreatedApiMethod : SaveApiAccessMethodSideEffect

    data object CouldNotSaveApiAccessMethod : SaveApiAccessMethodSideEffect
}
