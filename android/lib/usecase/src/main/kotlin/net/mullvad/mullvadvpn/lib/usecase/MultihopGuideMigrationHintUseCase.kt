package net.mullvad.mullvadvpn.lib.usecase

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.Scenario
import net.mullvad.mullvadvpn.lib.repository.MultihopMigrationRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@Inject
@SingleIn(UiScope::class)
class MultihopGuideMigrationHintUseCase(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val migrationRepository: MultihopMigrationRepository,
) {
    operator fun invoke(): Flow<Boolean> =
        combine(
            userPreferencesRepository.hasSeenMultihopMigrationGuide(),
            migrationRepository.multihopMigrationState,
        ) { hasSeenGuide, migrationState ->
            migrationState != null &&
                migrationState.scenario != null &&
                migrationState.scenario != Scenario.ONE_A &&
                !hasSeenGuide
        }
}
