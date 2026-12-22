package net.mullvad.mullvadvpn.lib.repository

import arrow.optics.Every
import arrow.optics.copy
import arrow.optics.dsl.every
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.OptionalBinding
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.lib.common.util.relaylist.findByGeoLocationId
import net.mullvad.mullvadvpn.lib.common.util.relaylist.sortedByName
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.Constraint
import net.mullvad.mullvadvpn.lib.model.GeoLocationId
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.model.PortRange
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.model.RelayItemId
import net.mullvad.mullvadvpn.lib.model.WireguardEndpointData
import net.mullvad.mullvadvpn.lib.model.cities
import net.mullvad.mullvadvpn.lib.model.cityName
import net.mullvad.mullvadvpn.lib.model.countryName
import net.mullvad.mullvadvpn.lib.model.name
import net.mullvad.mullvadvpn.lib.model.relays

@Inject
@SingleIn(UiScope::class)
class RelayListRepository(
    private val managementService: ManagementService,
    private val languageRepository: LanguageRepository,
    translationRepository: RelayLocationTranslationRepository,
    @OptionalBinding ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val relayList: StateFlow<List<RelayItem.Location.Country>> =
        combine(managementService.relayCountries, translationRepository.translations) {
                countries,
                translations ->
                countries.translateRelays(translations).sortLocations(translations.target)
            }
            .stateIn(CoroutineScope(ioDispatcher), SharingStarted.WhileSubscribed(), emptyList())

    private fun List<RelayItem.Location.Country>.translateRelays(
        translations: LocationTranslations,
    ): List<RelayItem.Location.Country> {
        if (translations.translations.isEmpty()) {
            return this
        }

        return Every.list<RelayItem.Location.Country>().modify(this) { country ->
            country.copy {
                RelayItem.Location.Country.name set translations.lookup(country.name)

                val cityTraversal = RelayItem.Location.Country.cities.every(Every.list())

                cityTraversal.name transform { translations.lookup(it) }
                cityTraversal.countryName transform { translations.lookup(it) }

                val relayTraversal = cityTraversal.relays.every(Every.list())

                relayTraversal.cityName transform { translations.lookup(it) }
                relayTraversal.countryName transform { translations.lookup(it) }
            }
        }
    }

    private fun List<RelayItem.Location.Country>.sortLocations(
        locale: Locale,
    ): List<RelayItem.Location.Country> =
        sortedByName(languageRepository.getSupportedLocaleOrEnglish(locale)).map { country ->
            country.copy {
                RelayItem.Location.Country.cities set
                    country.cities.sortedByName(
                        languageRepository.getSupportedLocaleOrEnglish(locale),
                    )
            }
        }

    val wireguardEndpointData: StateFlow<WireguardEndpointData> =
        managementService.wireguardEndpointData.stateIn(
            CoroutineScope(ioDispatcher),
            SharingStarted.WhileSubscribed(),
            defaultWireguardEndpointData(),
        )

    val selectedLocation: StateFlow<Constraint<RelayItemId>> =
        managementService.settings
            .map { it.relaySettings.relayConstraints.location }
            .stateIn(CoroutineScope(ioDispatcher), SharingStarted.WhileSubscribed(), Constraint.Any)

    val portRanges: Flow<List<PortRange>> =
        wireguardEndpointData.map { it.portRanges }.distinctUntilChanged()

    val shadowsocksPortRanges: Flow<List<PortRange>> =
        wireguardEndpointData.map { it.shadowsocksPortRanges }.distinctUntilChanged()

    suspend fun updateSelectedRelayLocation(value: RelayItemId) =
        managementService.setRelayLocation(value)

    suspend fun updateSelectedRelayLocationMultihop(
        multihopMode: MultihopMode,
        entry: RelayItemId,
        exit: RelayItemId,
    ) = managementService.setRelayLocationMultihop(multihopMode, entry, exit)

    suspend fun updateExitRelayLocationMultihop(multihopMode: MultihopMode, exit: RelayItemId) =
        managementService.setRelayLocationMultihop(
            multihopMode = multihopMode,
            entry = null,
            exit = exit,
        )

    suspend fun refreshRelayList() = managementService.updateRelayLocations()

    fun find(geoLocationId: GeoLocationId): RelayItem.Location? =
        relayList.value.findByGeoLocationId(geoLocationId)

    private fun defaultWireguardEndpointData() = WireguardEndpointData(emptyList(), emptyList())
}
