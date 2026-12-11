package net.mullvad.mullvadvpn.di

import android.app.Activity
import android.app.Application
import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.serviceconnection.ServiceConnectionManager

abstract class ActivityScope private constructor()

@DependencyGraph(ActivityScope::class)
interface MainGraph {
    val serviceConnectionManager: ServiceConnectionManager

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides activity: Activity): MainGraph
    }

    @Provides
    fun provideContext(activity: Activity): Context = activity

    @Provides
    @SingleIn(ActivityScope::class)
    fun provideServiceConnectionManager(context: Context): ServiceConnectionManager =
        ServiceConnectionManager(context = context)


}
