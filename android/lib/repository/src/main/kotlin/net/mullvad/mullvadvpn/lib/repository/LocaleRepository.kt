package net.mullvad.mullvadvpn.lib.repository

import android.content.res.Resources
import co.touchlab.kermit.Logger
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import kotlin.also
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Inject
@SingleIn(AppScope::class)
class LocaleRepository(val resources: Resources) {
    private val _currentLocale = MutableStateFlow(getLocale())
    val currentLocale: StateFlow<Locale?> = _currentLocale

    private fun getLocale(): Locale? = resources.configuration.locales.get(0)

    fun refreshLocale() {
        _currentLocale.value = getLocale().also { Logger.d("New locale: $it") }
    }
}
