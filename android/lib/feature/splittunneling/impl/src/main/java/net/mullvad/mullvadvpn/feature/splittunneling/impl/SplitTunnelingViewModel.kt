package net.mullvad.mullvadvpn.feature.splittunneling.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.OptionalBinding
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.splittunneling.impl.applist.SplitTunnelingUseCase
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.repository.SplitTunnelingRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@AssistedInject
class SplitTunnelingViewModel(
    @Assisted isModal: Boolean,
    private val splitTunnelingRepository: SplitTunnelingRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    splitTunnelingUseCase: SplitTunnelingUseCase,
    @OptionalBinding private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    val uiState: StateFlow<Lc<Loading, SplitTunnelingUiState>> =
        combine(
                splitTunnelingUseCase(),
                splitTunnelingRepository.splitTunnelingEnabled,
                userPreferencesRepository.showSystemAppsSplitTunneling(),
            ) { splitApps, enabled, showSystemApps ->
                Lc.Content(
                    SplitTunnelingUiState(
                        enabled = enabled,
                        excludedApps =
                            splitApps.excludedApps.map {
                                AppItem(appName = it.name, packageName = it.packageName)
                            },
                        includedApps =
                            splitApps.includedApps.map {
                                AppItem(appName = it.name, packageName = it.packageName)
                            },
                        showSystemApps = showSystemApps,
                        isModal = isModal,
                    ),
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                Lc.Loading(Loading(isModal = isModal)),
            )

    fun onEnableSplitTunneling(isEnabled: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            splitTunnelingRepository.enableSplitTunneling(isEnabled)
        }
    }

    fun onIncludeAppClick(packageName: PackageName) {
        viewModelScope.launch(ioDispatcher) { splitTunnelingRepository.includeApp(packageName) }
    }

    fun onExcludeAppClick(packageName: PackageName) {
        viewModelScope.launch(ioDispatcher) { splitTunnelingRepository.excludeApp(packageName) }
    }

    fun onShowSystemAppsClick(show: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            userPreferencesRepository.setShowSystemAppsSplitTunneling(show)
        }
    }

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ManualViewModelAssistedFactory {
        fun create(isModal: Boolean): SplitTunnelingViewModel
    }
}
