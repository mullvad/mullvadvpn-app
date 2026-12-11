package net.mullvad.mullvadvpn.feature.customlist.impl.screen.editlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.CustomListId
import net.mullvad.mullvadvpn.lib.repository.CustomListsRepository

@AssistedInject
class EditCustomListViewModel(
    @Assisted customListId: CustomListId,
    customListsRepository: CustomListsRepository,
) : ViewModel() {

    val uiState =
        customListsRepository.customLists
            .map { customLists ->
                customLists
                    ?.find { it.id == customListId }
                    ?.let {
                        EditCustomListUiState.Content(
                            id = it.id,
                            name = it.name,
                            locations = it.locations,
                        )
                    } ?: EditCustomListUiState.NotFound
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                EditCustomListUiState.Loading,
            )

    @AssistedFactory
    @ViewModelAssistedFactoryKey(EditCustomListViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): EditCustomListViewModel {
            return create(requireNotNull(extras[CustomListIdKey]))
        }

        fun create(customListId: CustomListId): EditCustomListViewModel
    }

    companion object {
        val CustomListIdKey = object : CreationExtras.Key<CustomListId> {}
    }
}
