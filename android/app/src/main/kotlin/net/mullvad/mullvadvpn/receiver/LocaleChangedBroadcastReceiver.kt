package net.mullvad.mullvadvpn.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.android.BroadcastReceiverKey
import net.mullvad.mullvadvpn.lib.repository.LocaleRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

@BroadcastReceiverKey
@ContributesIntoMap(AppScope::class, binding<BroadcastReceiver>())
class LocaleChangedBroadcastReceiver(
    private val localeRepository: LocaleRepository,
) : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == Intent.ACTION_LOCALE_CHANGED) {
            localeRepository.refreshLocale()
        }
    }
}
