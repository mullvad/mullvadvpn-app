package net.mullvad.mullvadvpn.lib.usecase

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import net.mullvad.mullvadvpn.lib.common.util.relaylist.withDescendants
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.ConnectionPath
import net.mullvad.mullvadvpn.lib.model.LatLong
import net.mullvad.mullvadvpn.lib.model.Latitude
import net.mullvad.mullvadvpn.lib.model.Longitude
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.model.TunnelState
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository

@Inject
@SingleIn(UiScope::class)
class ConnectionPathUseCase(
    val lastKnownDisconnectedLocation: LastKnownLocationUseCase,
    val connectionProxy: ConnectionProxy,
    val relayListRepository: RelayListRepository,
) {
    operator fun invoke(): Flow<ConnectionPath> =
        combine(
            lastKnownDisconnectedLocation.lastKnownDisconnectedLocation.map {
                it?.let { location ->
                    LatLong(
                        Latitude.fromFloat(location.latitude.toFloat()),
                        Longitude.fromFloat(location.longitude.toFloat()),
                    )
                }
            },
            connectionProxy.tunnelState,
            relayListRepository.relayList,
        ) { offlineLocation, tunnelState, relayList ->
            val (entryHostname, exitHostname) =
                when (tunnelState) {
                    is TunnelState.Connected ->
                        tunnelState.location?.entryLocation?.code to
                            tunnelState.location?.location?.code
                    is TunnelState.Connecting,
                    is TunnelState.Disconnected,
                    is TunnelState.Disconnecting,
                    is TunnelState.Error -> null to null
                }

            val entryRelay = entryHostname?.let { relayList.findRelay(it) }
            val exitRelay = exitHostname?.let { relayList.findRelay(it) }

            ConnectionPath(offlineLocation, entryRelay?.latLong, exitRelay?.latLong)
        }

    private fun List<RelayItem.Location.Country>.findRelay(
        hostname: String,
    ): RelayItem.Location.Relay? =
        withDescendants().filterIsInstance<RelayItem.Location.Relay>().firstOrNull {
            it.id.code == hostname
        }
}
