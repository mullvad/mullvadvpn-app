package net.mullvad.mullvadvpn.di

import android.app.Activity
import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.serviceconnection.ServiceConnectionManager

@Suppress("AbstractClassCanBeInterface") abstract class ActivityScope private constructor()

@GraphExtension(ActivityScope::class)
interface MainGraph {
    val serviceConnectionManager: ServiceConnectionManager

    @ContributesTo(AppScope::class)
    @GraphExtension.Factory
    fun interface Factory {
        fun create(@Provides activity: Activity): MainGraph
    }

    @Provides fun provideContext(activity: Activity): Context = activity

    @Provides
    @SingleIn(ActivityScope::class)
    fun provideServiceConnectionManager(context: Context): ServiceConnectionManager =
        ServiceConnectionManager(context = context.applicationContext)
}
