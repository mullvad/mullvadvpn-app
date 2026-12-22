package net.mullvad.mullvadvpn.lib.repository

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.lib.di.IoDispatcher
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.RelayOverride

@Inject
@SingleIn(UiScope::class)
class RelayOverridesRepository(
    private val managementService: ManagementService,
    @IoDispatcher dispatcher: CoroutineDispatcher,
) {
    suspend fun clearAllOverrides() = managementService.clearAllRelayOverrides()

    suspend fun applySettingsPatch(json: String) = managementService.applySettingsPatch(json)

    val relayOverrides: StateFlow<List<RelayOverride>?> =
        managementService.settings
            .map { it.relayOverrides }
            .stateIn(CoroutineScope(dispatcher), SharingStarted.Eagerly, null)
}
