package net.mullvad.mullvadvpn.di

import android.app.Application
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import java.io.File
import net.mullvad.mullvadvpn.app.service.DaemonConfig
import net.mullvad.mullvadvpn.app.service.migration.MigrateSplitTunneling
import net.mullvad.mullvadvpn.lib.common.constant.CACHE_DIR_NAMED_ARGUMENT
import net.mullvad.mullvadvpn.lib.common.constant.FILES_DIR_NAMED_ARGUMENT
import net.mullvad.mullvadvpn.lib.common.constant.GRPC_SOCKET_FILE_NAMED_ARGUMENT
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointFromIntentHolder
import net.mullvad.mullvadvpn.lib.endpoint.ApiEndpointOverride
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.pushnotification.NotificationChannelFactory
import net.mullvad.mullvadvpn.lib.pushnotification.NotificationManager
import net.mullvad.mullvadvpn.lib.pushnotification.tunnelstate.TunnelStateNotificationProvider
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy

@GraphExtension
interface VpnServiceGraph {
    val managementService: ManagementService
    val connectionProxy: ConnectionProxy
    val apiEndpointFromIntentHolder: ApiEndpointFromIntentHolder
    val notificationChannelFactory: NotificationChannelFactory
    val notificationManager: NotificationManager
    val tunnelStateNotificationProvider: TunnelStateNotificationProvider
    val migrateSplitTunneling: MigrateSplitTunneling
    val daemonConfig: DaemonConfig

    @ContributesTo(AppScope::class)
    @GraphExtension.Factory
    interface Factory {
        fun createVpnServiceGraph(): VpnServiceGraph
    }

    @Provides
    @Named(FILES_DIR_NAMED_ARGUMENT)
    fun provideFilesDir(application: Application): File = application.filesDir

    @Provides
    @Named(CACHE_DIR_NAMED_ARGUMENT)
    fun provideCacheDir(application: Application): File = application.cacheDir

    @Provides
    @SingleIn(AppScope::class)
    fun provideMigrateSplitTunneling(application: Application): MigrateSplitTunneling =
        MigrateSplitTunneling(application)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDaemonConfig(
        @Named(GRPC_SOCKET_FILE_NAMED_ARGUMENT) rpcSocket: File,
        @Named(FILES_DIR_NAMED_ARGUMENT) filesDir: File,
        @Named(CACHE_DIR_NAMED_ARGUMENT) cacheDir: File,
        apiEndpointOverride: ApiEndpointOverride?,
    ): DaemonConfig =
        DaemonConfig(
            rpcSocket = rpcSocket,
            filesDir = filesDir,
            cacheDir = cacheDir,
            apiEndpointOverride = apiEndpointOverride,
        )
}
