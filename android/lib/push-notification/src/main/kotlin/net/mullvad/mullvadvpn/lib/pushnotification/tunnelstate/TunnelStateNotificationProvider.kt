package net.mullvad.mullvadvpn.lib.pushnotification.tunnelstate

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import net.mullvad.mullvadvpn.lib.common.util.prepareVpnSafe
import net.mullvad.mullvadvpn.lib.model.ActionAfterDisconnect
import net.mullvad.mullvadvpn.lib.model.DeviceState
import net.mullvad.mullvadvpn.lib.model.ErrorStateCause
import net.mullvad.mullvadvpn.lib.model.Notification
import net.mullvad.mullvadvpn.lib.model.NotificationAction
import net.mullvad.mullvadvpn.lib.model.NotificationChannelId
import net.mullvad.mullvadvpn.lib.model.NotificationId
import net.mullvad.mullvadvpn.lib.model.NotificationTunnelState
import net.mullvad.mullvadvpn.lib.model.NotificationUpdate
import net.mullvad.mullvadvpn.lib.model.PrepareError
import net.mullvad.mullvadvpn.lib.model.TunnelState
import net.mullvad.mullvadvpn.lib.pushnotification.NotificationProvider
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

class TunnelStateNotificationProvider(
    val context: Context,
    val connectivityManager: ConnectivityManager,
    val connectionProxy: ConnectionProxy,
    val deviceRepository: DeviceRepository,
    val preferences: UserPreferencesRepository,
    val channelId: NotificationChannelId,
    val scope: CoroutineScope,
) : NotificationProvider<Notification.Tunnel> {
    val notificationId = NotificationId(2)

    override fun notifications(): Flow<NotificationUpdate<Notification.Tunnel>> =
        combine(
            connectionProxy.tunnelState,
            deviceRepository.deviceState,
            preferences.preferencesFlow(),
        ) { tunnelState, deviceState, prefs ->
            if (deviceState is DeviceState.LoggedOut && tunnelState is TunnelState.Disconnected) {
                return@combine NotificationUpdate.Cancel(notificationId)
            }

            // If a VPN is active we should not call prepare as it would end that connection
            val vpnActive =
                with(connectivityManager) {
                    getNetworkCapabilities(activeNetwork)
                        ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ?: true
                }
            println("VPN_ACTIVE = $vpnActive")
            connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
            val notificationTunnelState =
                tunnelState.toNotificationTunnelState(
                    prepareError = if (!vpnActive) context.prepareVpnSafe().leftOrNull() else null,
                    showLocation = prefs.showLocationInSystemNotification,
                )

            return@combine NotificationUpdate.Notify(
                notificationId,
                Notification.Tunnel(
                    channelId = channelId,
                    state = notificationTunnelState,
                    actions = notificationTunnelState.toActions(),
                    ongoing = notificationTunnelState is NotificationTunnelState.Connected,
                ),
            )
        }

    private fun TunnelState.toNotificationTunnelState(
        prepareError: PrepareError?,
        showLocation: Boolean,
    ) =
        when (this) {
            is TunnelState.Disconnected -> NotificationTunnelState.Disconnected(prepareError)
            is TunnelState.Connecting ->
                NotificationTunnelState.Connecting(if (showLocation) location else null)
            is TunnelState.Disconnecting ->
                when (actionAfterDisconnect) {
                    ActionAfterDisconnect.Reconnect -> NotificationTunnelState.Connecting(null)
                    ActionAfterDisconnect.Block -> NotificationTunnelState.Blocking
                    ActionAfterDisconnect.Nothing -> NotificationTunnelState.Disconnecting
                }
            is TunnelState.Connected ->
                NotificationTunnelState.Connected(if (showLocation) location else null)
            is TunnelState.Error -> toNotificationTunnelState()
        }

    private fun TunnelState.Error.toNotificationTunnelState(): NotificationTunnelState.Error {
        val cause = errorState.cause
        return when {
            cause is ErrorStateCause.IsOffline && errorState.isBlocking ->
                NotificationTunnelState.Error.DeviceOffline
            cause is ErrorStateCause.InvalidDnsServers -> NotificationTunnelState.Error.Blocked
            cause is ErrorStateCause.OtherLegacyAlwaysOnApp ->
                NotificationTunnelState.Error.LegacyLockdown
            cause is ErrorStateCause.NotPrepared ->
                NotificationTunnelState.Error.VpnPermissionDenied
            cause is ErrorStateCause.OtherAlwaysOnApp ->
                NotificationTunnelState.Error.AlwaysOnVpn(cause.appName)
            errorState.isBlocking -> NotificationTunnelState.Error.Blocked
            else -> NotificationTunnelState.Error.Critical
        }
    }

    private fun NotificationTunnelState.toActions(): List<NotificationAction.Tunnel> =
        when (this) {
            is NotificationTunnelState.Disconnected -> {
                when (prepareError) {
                    is PrepareError.OtherAlwaysOnApp,
                    is PrepareError.OtherLegacyAlwaysOnVpn,
                    null -> listOf(NotificationAction.Tunnel.Connect)
                    is PrepareError.NotPrepared ->
                        listOf(NotificationAction.Tunnel.RequestVpnProfile)
                }
            }
            NotificationTunnelState.Disconnecting -> listOf(NotificationAction.Tunnel.Connect)
            NotificationTunnelState.Error.Blocked,
            NotificationTunnelState.Blocking,
            NotificationTunnelState.Error.DeviceOffline,
            is NotificationTunnelState.Connected ->
                listOf(NotificationAction.Tunnel.Reconnect, NotificationAction.Tunnel.Disconnect)
            is NotificationTunnelState.Connecting -> listOf(NotificationAction.Tunnel.Cancel)
            is NotificationTunnelState.Error.Critical,
            NotificationTunnelState.Error.VpnPermissionDenied,
            is NotificationTunnelState.Error.AlwaysOnVpn,
            NotificationTunnelState.Error.LegacyLockdown ->
                listOf(NotificationAction.Tunnel.Dismiss)
        }
}
