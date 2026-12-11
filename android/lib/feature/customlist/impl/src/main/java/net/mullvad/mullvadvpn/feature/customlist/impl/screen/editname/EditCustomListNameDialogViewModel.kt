package net.mullvad.mullvadvpn.feature.customlist.impl.screen.editname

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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.customlist.api.EditCustomListNameNavKey
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.CustomListName
import net.mullvad.mullvadvpn.lib.model.communication.CustomListAction
import net.mullvad.mullvadvpn.lib.model.communication.CustomListActionResultData
import net.mullvad.mullvadvpn.lib.usecase.customlists.CustomListActionUseCase
import net.mullvad.mullvadvpn.lib.usecase.customlists.RenameError

@AssistedInject
class EditCustomListNameDialogViewModel(
    @Assisted private val navArgs: EditCustomListNameNavKey,
    private val customListActionUseCase: CustomListActionUseCase,
) : ViewModel() {

    private val inputName = MutableStateFlow(navArgs.initialName.value)

    private val _uiSideEffect =
        Channel<EditCustomListNameDialogSideEffect>(1, BufferOverflow.DROP_OLDEST)
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private val _error = MutableStateFlow<RenameError?>(null)

    val uiState =
        combine(inputName, _error) { name, error -> EditCustomListNameUiState(name = name, error) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                EditCustomListNameUiState(name = navArgs.initialName.value),
            )

    fun updateCustomListName(name: String) {
        viewModelScope.launch {
            customListActionUseCase(
                    CustomListAction.Rename(
                        id = navArgs.customListId,
                        name = navArgs.initialName,
                        newName = CustomListName.fromString(name),
                    ),
                )
                .fold(
                    { _error.emit(it) },
                    {
                        _uiSideEffect.send(
                            EditCustomListNameDialogSideEffect.ReturnWithResult(
                                CustomListActionResultData.Success.Renamed(
                                    newName = it.name,
                                    undo = it.undo,
                                ),
                            ),
                        )
                    },
                )
        }
    }

    fun onNameChanged(name: String) {
        inputName.value = name
        viewModelScope.launch { _error.emit(null) }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(EditCustomListNameDialogViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): EditCustomListNameDialogViewModel {
            return create(requireNotNull(extras[EditCustomListNameNavKey]))
        }

        fun create(
            navArgs: EditCustomListNameNavKey,
        ): EditCustomListNameDialogViewModel
    }

    companion object {
        val EditCustomListNameNavKey = object : CreationExtras.Key<EditCustomListNameNavKey> {}
    }
}

sealed interface EditCustomListNameDialogSideEffect {
    data class ReturnWithResult(val result: CustomListActionResultData.Success.Renamed) :
        EditCustomListNameDialogSideEffect
}
