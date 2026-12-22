package net.mullvad.mullvadvpn.lib.repository

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.OptionalBinding
import dev.zacsweers.metro.SingleIn
import kotlin.text.split
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.lib.common.util.trimAll
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.BuildVersion
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

private const val NEWLINE_CHAR = '\n'
private const val BULLET_POINT_CHAR = '-'

@Inject
@SingleIn(UiScope::class)
class ChangelogRepository(
    private val dataProvider: ChangelogDataProvider,
    private val userPreferencesRepository: UserPreferencesRepository,
    buildVersion: BuildVersion,
    @OptionalBinding dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val hasUnreadChangelog: StateFlow<Boolean> =
        userPreferencesRepository
            .lastShownChangelogVersionCode()
            .map { lastShownChangelogVersionCode ->
                getLastVersionChanges().isNotEmpty() &&
                    buildVersion.code > lastShownChangelogVersionCode
            }
            .stateIn(
                CoroutineScope(dispatcher),
                started = SharingStarted.Eagerly,
                initialValue = false,
            )

    suspend fun setDismissNewChangelogNotification() {
        userPreferencesRepository.setHasDisplayedChangelogNotification()
    }

    fun getLastVersionChanges(): List<String> =
        // Prepend with a new line char so each entry consists of NEWLINE_CHAR + BULLET_POINT_CHAR
        (NEWLINE_CHAR + dataProvider.getChangelog())
            .split(NEWLINE_CHAR.toString() + BULLET_POINT_CHAR)
            .trimAll()
            .filter { it.isNotEmpty() }
}
