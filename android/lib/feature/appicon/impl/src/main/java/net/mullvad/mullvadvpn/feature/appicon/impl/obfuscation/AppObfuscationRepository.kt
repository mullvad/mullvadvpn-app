package net.mullvad.mullvadvpn.feature.appicon.impl.obfuscation

import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.ui.resource.R

@Inject
@SingleIn(UiScope::class)
class AppObfuscationRepository(
    private val packageManager: PackageManager,
    private val self: PackageName,
) {
    private val _currentAppObfuscation = MutableStateFlow(getObfuscation())
    val currentAppObfuscation: StateFlow<AppObfuscation> = _currentAppObfuscation

    val availableObfuscations: StateFlow<List<AppObfuscation>> =
        MutableStateFlow(AppObfuscation.entries)

    fun setAppObfuscation(appObfuscation: AppObfuscation) {
        AppObfuscation.entries.forEach {
            packageManager.setComponentEnabledSetting(
                it.toComponentName(),
                COMPONENT_ENABLED_STATE_DISABLED,
                DONT_KILL_APP,
            )
        }
        packageManager.setComponentEnabledSetting(
            appObfuscation.toComponentName(),
            COMPONENT_ENABLED_STATE_ENABLED,
            DONT_KILL_APP,
        )

        _currentAppObfuscation.value = appObfuscation
    }

    private fun getObfuscation(): AppObfuscation =
        AppObfuscation.entries.first { packageManager.isComponentEnabled(it.toComponentName()) }

    private fun PackageManager.isComponentEnabled(componentName: ComponentName): Boolean =
        when (this.getComponentEnabledSetting(componentName)) {
            COMPONENT_ENABLED_STATE_DEFAULT ->
                componentName == AppObfuscation.DEFAULT.toComponentName()
            COMPONENT_ENABLED_STATE_ENABLED -> true
            COMPONENT_ENABLED_STATE_DISABLED -> false
            COMPONENT_ENABLED_STATE_DISABLED_USER,
            COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED ->
                error("Enabled setting only applicable for application")
            else -> error("Unknown component enabled setting")
        }

    private fun AppObfuscation.toComponentName() = ComponentName(self.value, className)
}

/**
 * The [className] values must match the `android:name` attribute of the corresponding
 * `<activity-alias>` in the manifest. These use the original package name
 * (`net.mullvad.mullvadvpn.feature.appearance.impl.obfuscation`) to preserve the user's icon
 * selection across app upgrades — changing them would reset everyone's chosen icon.
 */
enum class AppObfuscation(
    val className: String,
    val iconId: Int,
    val bannerId: Int,
    val labelId: Int,
) {
    DEFAULT(
        "$ACTIVITY_ALIAS_PACKAGE.MainActivityAltDefault",
        R.mipmap.ic_launcher,
        R.mipmap.ic_banner,
        R.string.app_name,
    ),
    GAME(
        "$ACTIVITY_ALIAS_PACKAGE.MainActivityAltGame",
        R.mipmap.ic_launcher_game,
        R.mipmap.ic_banner_game,
        R.string.app_name_game,
    ),
    NINJA(
        "$ACTIVITY_ALIAS_PACKAGE.MainActivityAltNinja",
        R.mipmap.ic_launcher_ninja,
        R.mipmap.ic_banner_ninja,
        R.string.app_name_ninja,
    ),
    WEATHER(
        "$ACTIVITY_ALIAS_PACKAGE.MainActivityAltWeather",
        R.mipmap.ic_launcher_weather,
        R.mipmap.ic_banner_weather,
        R.string.app_name_weather,
    ),
    NOTES(
        "$ACTIVITY_ALIAS_PACKAGE.MainActivityAltNotes",
        R.mipmap.ic_launcher_notes,
        R.mipmap.ic_banner_notes,
        R.string.app_name_notes,
    ),
    BROWSER(
        "$ACTIVITY_ALIAS_PACKAGE.MainActivityAltBrowser",
        R.mipmap.ic_launcher_browser,
        R.mipmap.ic_banner_browser,
        R.string.app_name_browser,
    ),
}

private const val ACTIVITY_ALIAS_PACKAGE =
    "net.mullvad.mullvadvpn.feature.appearance.impl.obfuscation"
