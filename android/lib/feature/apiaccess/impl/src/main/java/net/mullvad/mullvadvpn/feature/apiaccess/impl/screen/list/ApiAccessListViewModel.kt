package net.mullvad.mullvadvpn.feature.apiaccess.impl.screen.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.repository.ApiAccessRepository

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class ApiAccessListViewModel(apiAccessRepository: ApiAccessRepository) : ViewModel() {

    val uiState =
        combine(apiAccessRepository.accessMethods, apiAccessRepository.currentAccessMethod) {
                apiAccessMethods,
                currentAccessMethod ->
                ApiAccessListUiState(
                    currentApiAccessMethodSetting = currentAccessMethod,
                    apiAccessMethodSettings = apiAccessMethods.orEmpty(),
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                ApiAccessListUiState(),
            )
}
