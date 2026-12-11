package net.mullvad.mullvadvpn.lib.usecase

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.Ownership
import net.mullvad.mullvadvpn.lib.model.ProviderId
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository

@Inject
@SingleIn(UiScope::class)
class ProviderToOwnershipsUseCase(private val relayListRepository: RelayListRepository) {
    operator fun invoke(): Flow<Map<ProviderId, Set<Ownership>>> =
        relayListRepository.relayList.map { relayList ->
            relayList
                .flatMap(RelayItem.Location.Country::cities)
                .flatMap(RelayItem.Location.City::relays)
                .groupBy({ it.provider }, { it.ownership })
                .mapValues { (_, ownerships) -> ownerships.toSet() }
        }
}
