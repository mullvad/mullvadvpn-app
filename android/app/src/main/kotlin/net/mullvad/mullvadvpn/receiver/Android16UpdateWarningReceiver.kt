package net.mullvad.mullvadvpn.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.android.BroadcastReceiverKey
import kotlin.getValue
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository
import net.mullvad.mullvadvpn.receiver.util.goAsync
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

@BroadcastReceiverKey
@ContributesIntoMap(AppScope::class, binding<BroadcastReceiver>())
class Android16UpdateWarningReceiver(
    private val userPreferencesRepository: UserPreferencesRepository,
) : BroadcastReceiver() {


    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            // Check that we run Android 16 (Baklava)
            goAsync {
                userPreferencesRepository.setShowAndroid16ConnectWarning(
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.BAKLAVA,
                )
            }
        }
    }
}
