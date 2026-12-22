package net.mullvad.mullvadvpn.feature.splittunneling.impl.applist

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.OptionalBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.repository.SplitTunnelingRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@Inject
@SingleIn(UiScope::class)
class SplitTunnelingUseCase(
    private val splitTunnelingRepository: SplitTunnelingRepository,
    private val applicationsProvider: ApplicationsProvider,
    private val preferencesRepository: UserPreferencesRepository,
    @OptionalBinding private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    operator fun invoke(): Flow<SplitApps> =
        combine(
                flow { emit(applicationsProvider.apps()) },
                splitTunnelingRepository.excludedApps,
                splitTunnelingRepository.splitTunnelingEnabled,
                preferencesRepository.showSystemAppsSplitTunneling(),
            ) { allApps, exclusionSet, splitTunnelingEnabled, showSystemApps ->
                val exclusions = if (splitTunnelingEnabled) exclusionSet else emptySet()
                SplitApps(
                    allApps =
                        if (showSystemApps) allApps
                        else allApps.filter { !it.isSystemApp || it.packageName in exclusions },
                    exclusionSet = exclusions,
                )
            }
            .flowOn(ioDispatcher)
}

data class SplitApps(
    private val allApps: List<AppData>,
    private val exclusionSet: Set<PackageName>,
) {
    val includedApps: List<AppData>
    val excludedApps: List<AppData>

    init {
        allApps
            .partition { appData -> exclusionSet.contains(appData.packageName) }
            .also { (exclusions, inclusions) ->
                includedApps = inclusions
                excludedApps = exclusions
            }
    }
}
