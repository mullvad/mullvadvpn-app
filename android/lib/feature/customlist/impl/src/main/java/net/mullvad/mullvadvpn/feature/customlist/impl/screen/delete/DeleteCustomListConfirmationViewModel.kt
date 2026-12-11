package net.mullvad.mullvadvpn.feature.customlist.impl.screen.delete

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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.customlist.api.DeleteCustomListNavKey
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.CustomListId
import net.mullvad.mullvadvpn.lib.model.CustomListName
import net.mullvad.mullvadvpn.lib.model.communication.CustomListAction
import net.mullvad.mullvadvpn.lib.model.communication.CustomListActionResultData
import net.mullvad.mullvadvpn.lib.usecase.customlists.CustomListActionUseCase
import net.mullvad.mullvadvpn.lib.usecase.customlists.DeleteWithUndoError

@AssistedInject
class DeleteCustomListConfirmationViewModel(
    @Assisted navArgs: DeleteCustomListNavKey,
    private val customListActionUseCase: CustomListActionUseCase,
) : ViewModel() {
    private val name: CustomListName = navArgs.name
    private val customListId: CustomListId = navArgs.customListId

    private val _uiSideEffect = Channel<DeleteCustomListConfirmationSideEffect>(Channel.BUFFERED)
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private val _error = MutableStateFlow<DeleteWithUndoError?>(null)

    val uiState =
        _error
            .map { DeleteCustomListUiState(name, it) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                DeleteCustomListUiState(name, null),
            )

    fun deleteCustomList() {
        viewModelScope.launch {
            _error.emit(null)
            customListActionUseCase(CustomListAction.Delete(customListId))
                .fold(
                    { _error.tryEmit(it) },
                    {
                        _uiSideEffect.send(
                            DeleteCustomListConfirmationSideEffect.ReturnWithResult(
                                CustomListActionResultData.Success.Deleted(
                                    customListName = it.name,
                                    undo = it.undo,
                                ),
                            ),
                        )
                    },
                )
        }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(DeleteCustomListConfirmationViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): DeleteCustomListConfirmationViewModel {
            return create(requireNotNull(extras[DeleteCustomListNavKey]))
        }

        fun create(
            navArgs: DeleteCustomListNavKey,
        ): DeleteCustomListConfirmationViewModel
    }

    companion object {
        val DeleteCustomListNavKey = object : CreationExtras.Key<DeleteCustomListNavKey> {}
    }
}

sealed interface DeleteCustomListConfirmationSideEffect {
    data class ReturnWithResult(val result: CustomListActionResultData.Success.Deleted) :
        DeleteCustomListConfirmationSideEffect
}
