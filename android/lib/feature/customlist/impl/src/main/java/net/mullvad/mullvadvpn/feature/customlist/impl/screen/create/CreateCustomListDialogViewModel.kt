package net.mullvad.mullvadvpn.feature.customlist.impl.screen.create

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.CustomListId
import net.mullvad.mullvadvpn.lib.model.CustomListName
import net.mullvad.mullvadvpn.lib.model.GeoLocationId
import net.mullvad.mullvadvpn.lib.model.communication.CustomListAction
import net.mullvad.mullvadvpn.lib.model.communication.CustomListActionResultData
import net.mullvad.mullvadvpn.lib.usecase.customlists.CreateWithLocationsError
import net.mullvad.mullvadvpn.lib.usecase.customlists.CustomListActionUseCase

@AssistedInject
class CreateCustomListDialogViewModel(
    @Assisted private val locationCode: GeoLocationId?,
    private val customListActionUseCase: CustomListActionUseCase,
) : ViewModel() {

    private val _uiSideEffect =
        Channel<CreateCustomListDialogSideEffect>(1, BufferOverflow.DROP_OLDEST)
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private val _error = MutableStateFlow<CreateWithLocationsError?>(null)

    val uiState =
        _error
            .map { CreateCustomListUiState(it) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                CreateCustomListUiState(),
            )

    fun createCustomList(name: String) {
        viewModelScope.launch {
            customListActionUseCase(
                    CustomListAction.Create(
                        CustomListName.fromString(name),
                        listOfNotNull(locationCode),
                    ),
                )
                .fold(
                    { _error.emit(it) },
                    {
                        if (it.locationNames.isEmpty()) {
                            _uiSideEffect.send(
                                CreateCustomListDialogSideEffect
                                    .NavigateToCustomListLocationsScreen(it.id),
                            )
                        } else {
                            _uiSideEffect.send(
                                CreateCustomListDialogSideEffect.ReturnWithResult(
                                    CustomListActionResultData.Success.CreatedWithLocations(
                                        customListName = it.name,
                                        locationNames = it.locationNames,
                                        undo = it.undo,
                                    ),
                                ),
                            )
                        }
                    },
                )
        }
    }

    fun clearError() {
        viewModelScope.launch { _error.emit(null) }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(CreateCustomListDialogViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): CreateCustomListDialogViewModel {
            return create(extras[LocationCodeKey])
        }

        fun create(locationCode: GeoLocationId?): CreateCustomListDialogViewModel
    }

    companion object {
        val LocationCodeKey = object : CreationExtras.Key<GeoLocationId?> {}
    }
}

sealed interface CreateCustomListDialogSideEffect {

    data class NavigateToCustomListLocationsScreen(val customListId: CustomListId) :
        CreateCustomListDialogSideEffect

    data class ReturnWithResult(
        val result: CustomListActionResultData.Success.CreatedWithLocations,
    ) : CreateCustomListDialogSideEffect
}
