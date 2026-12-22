package net.mullvad.mullvadvpn.lib.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.common.util.isEntryBlocked
import net.mullvad.mullvadvpn.lib.common.util.relaylist.isTheSameAs
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository

@Inject
@SingleIn(UiScope::class)
class SelectAndEnableMultihopUseCase(
    private val relayListRepository: RelayListRepository,
    private val settingsRepository: SettingsRepository,
) {
    suspend operator fun invoke(
        entry: RelayItem?,
        exit: RelayItem,
    ): Either<SelectRelayItemError, Unit> = either {
        ensureNotNull(entry) { SelectRelayItemError.GenericError }
        ensure(entry.active) { SelectRelayItemError.RelayInactive(entry) }
        ensure(exit.active) { SelectRelayItemError.RelayInactive(exit) }
        val settings =
            ensureNotNull(settingsRepository.settingsUpdates.value) {
                SelectRelayItemError.GenericError
            }
        // If the entry selection is selected automatically by the app and not the user we should
        // not consider if the entry and exit are the same
        if (!settings.isEntryBlocked()) {
            ensure(!entry.isTheSameAs(exit)) { SelectRelayItemError.EntryAndExitSame }
        }
        relayListRepository
            .updateSelectedRelayLocationMultihop(
                multihopMode = MultihopMode.ALWAYS,
                entry = entry.id,
                exit = exit.id,
            )
            .mapLeft { SelectRelayItemError.GenericError }
            .bind()
    }
}
