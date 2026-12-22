package net.mullvad.mullvadvpn.feature.autoconnect.impl

import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.mullvad.mullvadvpn.lib.di.IsPlayBuild
import net.mullvad.mullvadvpn.lib.di.UiScope

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class AutoConnectAndLockdownModeViewModel(@IsPlayBuild isPlayBuild: Boolean) : ViewModel() {
    val uiState: StateFlow<AutoConnectAndLockdownModeUiState> =
        MutableStateFlow(AutoConnectAndLockdownModeUiState(isPlayBuild))
}
