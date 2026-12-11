package net.mullvad.mullvadvpn.feature.location.impl.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.feature.location.impl.RelayListScrollConnection
import net.mullvad.mullvadvpn.feature.location.impl.connectedLocationIn
import net.mullvad.mullvadvpn.feature.location.impl.emptyLocationsRelayListItems
import net.mullvad.mullvadvpn.feature.location.impl.onToggleExpandSet
import net.mullvad.mullvadvpn.feature.location.impl.relayListItems
import net.mullvad.mullvadvpn.feature.location.impl.selectedByOtherEntryExitList
import net.mullvad.mullvadvpn.feature.location.impl.selectedByThisEntryExitList
import net.mullvad.mullvadvpn.feature.location.impl.withConnectedRelay
import net.mullvad.mullvadvpn.lib.common.Lce
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.common.util.combine
import net.mullvad.mullvadvpn.lib.common.util.ignoreEntrySelection
import net.mullvad.mullvadvpn.lib.common.util.isEntryAndBlocked
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.CustomListId
import net.mullvad.mullvadvpn.lib.model.GeoLocationId
import net.mullvad.mullvadvpn.lib.model.Recents
import net.mullvad.mullvadvpn.lib.model.RelayHopType
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.model.RelayItemId
import net.mullvad.mullvadvpn.lib.model.RelayListType
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.repository.WireguardConstraintsRepository
import net.mullvad.mullvadvpn.lib.ui.component.relaylist.RelayListItem
import net.mullvad.mullvadvpn.lib.usecase.FilteredRelayListUseCase
import net.mullvad.mullvadvpn.lib.usecase.RecentsUseCase
import net.mullvad.mullvadvpn.lib.usecase.SelectedLocationUseCase
import net.mullvad.mullvadvpn.lib.usecase.customlists.FilterCustomListsRelayItemUseCase

@Suppress("LongParameterList")
@AssistedInject
class SelectLocationListViewModel(
    @Assisted private val relayListType: RelayListType,
    private val filteredRelayListUseCase: FilteredRelayListUseCase,
    private val filteredCustomListRelayItemsUseCase: FilterCustomListsRelayItemUseCase,
    private val selectedLocationUseCase: SelectedLocationUseCase,
    private val wireguardConstraintsRepository: WireguardConstraintsRepository,
    private val relayListRepository: RelayListRepository,
    private val recentsUseCase: RecentsUseCase,
    private val settingsRepository: SettingsRepository,
    private val connectionProxy: ConnectionProxy,
    relayListScrollConnection: RelayListScrollConnection,
) : ViewModel() {
    private val _expandedItems: MutableStateFlow<Set<String>> =
        MutableStateFlow(initialExpand(initialSelection()))

    val uiState: StateFlow<Lce<Unit, SelectLocationListUiState, Unit>> =
        combine(relayListItems(), settingsRepository.settingsUpdates.filterNotNull()) {
                relayListItems,
                settings ->
                if (relayListType.isEntryAndBlocked(settings)) {
                    Lce.Error(Unit)
                } else {
                    Lce.Content(
                        SelectLocationListUiState(
                            relayListType = relayListType,
                            relayListItems = relayListItems,
                            recentsEnabled = settings.recents is Recents.Enabled,
                        ),
                    )
                }
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                Lce.Loading(Unit),
            )
    val uiSideEffect =
        relayListScrollConnection.scrollEvents
            .receiveAsFlow()
            .filter { it.first == relayListType }
            .map { ScrollSideEffect(it.second) }

    fun onToggleExpand(item: RelayItemId, parent: CustomListId? = null, expand: Boolean) {
        _expandedItems.onToggleExpandSet(item, parent, expand)
    }

    private fun relayListItems(): Flow<List<RelayListItem>> =
        combine(
            filteredRelayListUseCase(relayListType = relayListType),
            filteredCustomListRelayItemsUseCase(relayListType = relayListType),
            recentsUseCase(relayListType = relayListType),
            selectedLocationUseCase(),
            _expandedItems,
            connectionProxy.tunnelState,
        ) { filteredCountries, customLists, recents, selectedItem, expandedItems, tunnelState ->
            // If we have no locations we have an empty relay list, and we should show an error
            if (filteredCountries.countries.isEmpty()) {
                emptyLocationsRelayListItems(
                    relayListType = relayListType,
                    relayMetadata = filteredCountries.relayMetadata,
                    relayListMetaData = filteredCountries.relayListMetaData,
                    customLists = customLists,
                    selectedByThisEntryExitList =
                        selectedItem.selectedByThisEntryExitList(relayListType),
                    selectedByOtherEntryExitList =
                        selectedItem.selectedByOtherEntryExitList(relayListType, customLists),
                    expandedItems = expandedItems,
                )
            } else {
                val settings = settingsRepository.settingsUpdates.value
                relayListItems(
                    relayCountries = filteredCountries.countries,
                    relayListMetaData = filteredCountries.relayListMetaData,
                    relayMetadata =
                        filteredCountries.relayMetadata.withConnectedRelay(
                            connectedRelay =
                                tunnelState.location()?.connectedLocationIn(relayListType),
                        ),
                    relayListType = relayListType,
                    customLists = customLists,
                    recents = recents,
                    selectedItem = selectedItem,
                    selectedByThisEntryExitList =
                        selectedItem.selectedByThisEntryExitList(relayListType),
                    selectedByOtherEntryExitList =
                        if (ignoreEntrySelection(settings, relayListType)) {
                            null
                        } else {
                            selectedItem.selectedByOtherEntryExitList(relayListType, customLists)
                        },
                    expandedItems = expandedItems,
                )
            }
        }

    private fun initialExpand(item: RelayItemId?): Set<String> = buildSet {
        when (item) {
            is GeoLocationId.City -> {
                add(item.country.code)
            }
            is GeoLocationId.Hostname -> {
                add(item.country.code)
                add(item.city.code)
            }
            is CustomListId,
            is GeoLocationId.Country,
            null -> {
                /* No expands */
            }
        }
    }

    private fun initialSelection() =
        when (relayListType) {
            RelayListType.Single -> relayListRepository.selectedLocation.value
            is RelayListType.Multihop ->
                when (relayListType.hopType) {
                    RelayHopType.ENTRY ->
                        wireguardConstraintsRepository.wireguardConstraints.value?.entryLocation
                    RelayHopType.EXIT -> relayListRepository.selectedLocation.value
                }
        }?.getOrNull()

    @AssistedFactory
    @ViewModelAssistedFactoryKey(SelectLocationListViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): SelectLocationListViewModel {
            return create(requireNotNull(extras[RelayListTypeKey]))
        }

        fun create(
            relayListType: RelayListType,
        ): SelectLocationListViewModel
    }

    companion object {
        val RelayListTypeKey = object : CreationExtras.Key<RelayListType> {}
    }
}

data class ScrollSideEffect(val relayItem: RelayItem)
