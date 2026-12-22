package net.mullvad.mullvadvpn.feature.splittunneling.impl.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.OptionalBinding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.splittunneling.impl.applist.AppData
import net.mullvad.mullvadvpn.feature.splittunneling.impl.applist.SplitTunnelingUseCase
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.model.search
import net.mullvad.mullvadvpn.lib.repository.SplitTunnelingRepository

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class SearchSplitTunnelingViewModel(
    splitTunnelingUseCase: SplitTunnelingUseCase,
    private val splitTunnelingRepository: SplitTunnelingRepository,
    @OptionalBinding private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _searchTerm = MutableStateFlow(EMPTY_SEARCH_TERM)

    val uiState: StateFlow<Lc<Unit, SearchSplitTunnelingUiState>> =
        combine(splitTunnelingUseCase(), _searchTerm) { splitApps, searchTerm ->
                Lc.Content(
                    SearchSplitTunnelingUiState(
                        searchTerm = searchTerm,
                        excludedApps = splitApps.excludedApps.search(searchTerm),
                        includedApps = splitApps.includedApps.search(searchTerm),
                    ),
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                Lc.Loading(Unit),
            )

    private fun List<AppData>.search(searchTerm: String): List<SearchAppItem> =
        if (searchTerm.isEmpty()) {
            map { SearchAppItem.Default(appName = it.name, packageName = it.packageName) }
        } else {
            mapNotNull { appData ->
                appData.name.search(searchTerm)?.let {
                    SearchAppItem.Match(
                        match = it,
                        packageName = appData.packageName,
                    )
                }
            }
                .sortedByDescending { it.match }
        }

    fun onSearchInputChanged(searchTerm: String) {
        viewModelScope.launch { _searchTerm.emit(searchTerm) }
    }

    fun onIncludeAppClick(packageName: PackageName) {
        viewModelScope.launch(ioDispatcher) { splitTunnelingRepository.includeApp(packageName) }
    }

    fun onExcludeAppClick(packageName: PackageName) {
        viewModelScope.launch(ioDispatcher) { splitTunnelingRepository.excludeApp(packageName) }
    }

    companion object {
        private const val EMPTY_SEARCH_TERM = ""
    }
}
