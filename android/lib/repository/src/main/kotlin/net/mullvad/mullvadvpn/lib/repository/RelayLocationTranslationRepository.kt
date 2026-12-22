package net.mullvad.mullvadvpn.lib.repository

import android.content.Context
import android.content.res.XmlResourceParser
import co.touchlab.kermit.Logger
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.OptionalBinding
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import kotlin.collections.set
import kotlin.collections.toMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

data class LocationTranslations(
    val target: Locale,
    val translations: Map<String, String>,
) {
    fun lookup(key: String): String = translations.getOrDefault(key, key)
}

@Inject
@SingleIn(AppScope::class)
class RelayLocationTranslationRepository(
    val context: Context,
    localeRepository: LocaleRepository,
    @OptionalBinding externalScope: CoroutineScope = MainScope(),
    @OptionalBinding val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val translations: StateFlow<LocationTranslations> =
        localeRepository.currentLocale
            .filterNotNull()
            .map { loadTranslations(it) }
            .stateIn(
                externalScope,
                SharingStarted.Eagerly,
                LocationTranslations(
                    Locale.Builder().setLanguage(DEFAULT_LANGUAGE).build(),
                    emptyMap(),
                ),
            )

    private suspend fun loadTranslations(locale: Locale): LocationTranslations =
        withContext(dispatcher) {
            Logger.d("Updating translations based on $locale")
            LocationTranslations(
                target = locale,
                translations =
                    if (locale.language == DEFAULT_LANGUAGE) {
                        emptyMap()
                    } else {
                        // Load current translations
                        val xml = context.resources.getXml(R.xml.relay_locations)
                        xml.loadRelayTranslation()
                    },
            )
        }

    private fun XmlResourceParser.loadRelayTranslation(): Map<String, String> {
        val translation = mutableMapOf<String, String>()
        while (this.eventType != XmlResourceParser.END_DOCUMENT) {
            if (this.eventType == XmlResourceParser.START_TAG && this.name == "string") {
                val key = this.getAttributeValue(null, "name")
                val value = this.nextText()
                translation[key] = value
            }
            this.next()
        }
        return translation.toMap()
    }

    companion object {
        private const val DEFAULT_LANGUAGE = "en"
    }
}
