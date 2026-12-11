package net.mullvad.mullvadvpn.lib.repository

import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.mullvad.mullvadvpn.lib.di.BOOT_COMPLETED_RECEIVER_COMPONENT_NAME
import net.mullvad.mullvadvpn.lib.di.UiScope

@Inject
@SingleIn(UiScope::class)
class AutoStartAndConnectOnBootRepository(
    private val packageManager: PackageManager,
    @Named(BOOT_COMPLETED_RECEIVER_COMPONENT_NAME)
    private val bootCompletedComponentName: ComponentName,
) {
    private val _autoStartAndConnectOnBoot = MutableStateFlow(isAutoStartAndConnectOnBoot())
    val autoStartAndConnectOnBoot: StateFlow<Boolean> = _autoStartAndConnectOnBoot

    fun setAutoStartAndConnectOnBoot(enabled: Boolean) {
        packageManager.setComponentEnabledSetting(
            bootCompletedComponentName,
            if (enabled) {
                COMPONENT_ENABLED_STATE_ENABLED
            } else {
                COMPONENT_ENABLED_STATE_DISABLED
            },
            DONT_KILL_APP,
        )

        _autoStartAndConnectOnBoot.value = isAutoStartAndConnectOnBoot()
    }

    private fun isAutoStartAndConnectOnBoot(): Boolean =
        when (packageManager.getComponentEnabledSetting(bootCompletedComponentName)) {
            COMPONENT_ENABLED_STATE_DEFAULT -> BOOT_COMPLETED_DEFAULT_STATE
            COMPONENT_ENABLED_STATE_ENABLED -> true
            COMPONENT_ENABLED_STATE_DISABLED -> false
            COMPONENT_ENABLED_STATE_DISABLED_USER,
            COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED ->
                error("Enabled setting only applicable for application")
            else -> error("Unknown component enabled setting")
        }

    companion object {
        private const val BOOT_COMPLETED_DEFAULT_STATE = false
    }
}
