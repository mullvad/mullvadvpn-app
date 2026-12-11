package net.mullvad.mullvadvpn.lib.repository

import android.content.Context
import arrow.core.Either
import arrow.core.raise.either
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.combine
import net.mullvad.mullvadvpn.lib.common.util.prepareVpnSafe
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.ConnectError
import net.mullvad.mullvadvpn.lib.model.DisconnectReason
import net.mullvad.mullvadvpn.lib.model.GeoIpLocation
import net.mullvad.mullvadvpn.lib.model.TunnelState

@Inject
@SingleIn(AppScope::class)
class ConnectionProxy(
    private val context: Context,
    private val managementService: ManagementService,
    translationRepository: RelayLocationTranslationRepository,
) {
    val tunnelState =
        combine(managementService.tunnelState, translationRepository.translations) {
            tunnelState,
            locationTranslations ->
            tunnelState.translateLocations(locationTranslations)
        }

    private fun TunnelState.translateLocations(
        locationTranslations: LocationTranslations,
    ): TunnelState {
        val translations = locationTranslations.translations
        return when (this) {
            is TunnelState.Connecting -> copy(location = location?.translate(translations))
            is TunnelState.Disconnected -> copy(location = location?.translate(translations))
            is TunnelState.Connected -> copy(location = location?.translate(translations))
            is TunnelState.Disconnecting,
            is TunnelState.Error -> this
        }
    }

    private fun GeoIpLocation.translate(translations: Map<String, String>): GeoIpLocation =
        copy(
            city = translations[city] ?: city,
            country = translations[country] ?: country,
            entryCity = translations[entryCity] ?: entryCity,
            entryCountry = translations[entryCountry] ?: entryCountry,
        )

    suspend fun connect(): Either<ConnectError, Boolean> = either {
        context.prepareVpnSafe().mapLeft(ConnectError::NotPrepared).bind()
        managementService.connect().bind()
    }

    suspend fun connectWithoutPermissionCheck(): Either<ConnectError, Boolean> =
        managementService.connect()

    suspend fun disconnect(disconnectReason: DisconnectReason) =
        managementService.disconnect(disconnectReason)

    suspend fun reconnect() = managementService.reconnect()
}
