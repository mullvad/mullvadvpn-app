package net.mullvad.mullvadvpn.lib.usecase

import android.content.Context
import android.content.Intent
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.di.UiScope

@Suppress("QueryPermissionsNeeded")
@Inject
@SingleIn(UiScope::class)
class SystemVpnSettingsAvailableUseCase(val context: Context) {
    operator fun invoke(): Boolean =
        Intent("android.net.vpn.SETTINGS").resolveActivity(context.packageManager) != null
}
