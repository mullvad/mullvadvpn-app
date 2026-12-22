package net.mullvad.mullvadvpn.di

import android.app.Application
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import java.io.File
import net.mullvad.mullvadvpn.app.service.DaemonConfig
import net.mullvad.mullvadvpn.app.service.migration.MigrateSplitTunneling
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

    @Qualifier annotation class FilesDir

    @Provides @FilesDir fun provideFilesDir(application: Application): File = application.filesDir

    @Qualifier annotation class CacheDir

    @CacheDir @Provides fun provideCacheDir(application: Application): File = application.cacheDir

    @Provides
    fun provideMigrateSplitTunneling(application: Application): MigrateSplitTunneling =
        MigrateSplitTunneling(application)

    @Provides
    fun provideDaemonConfig(
        @AppGraph.GrpcSocketFile rpcSocket: File,
        @FilesDir filesDir: File,
        @CacheDir cacheDir: File,
        apiEndpointOverride: ApiEndpointOverride?,
    ): DaemonConfig =
        DaemonConfig(
            rpcSocket = rpcSocket,
            filesDir = filesDir,
            cacheDir = cacheDir,
            apiEndpointOverride = apiEndpointOverride,
        )
}
