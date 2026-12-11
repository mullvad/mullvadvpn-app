package net.mullvad.mullvadvpn.feature.autoconnect.impl

import androidx.lifecycle.ViewModel
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.mullvad.mullvadvpn.lib.di.IS_PLAY_BUILD
import net.mullvad.mullvadvpn.lib.di.UiScope

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class AutoConnectAndLockdownModeViewModel(@Named(IS_PLAY_BUILD) isPlayBuild: Boolean) :
    ViewModel() {
    val uiState: StateFlow<AutoConnectAndLockdownModeUiState> =
        MutableStateFlow(AutoConnectAndLockdownModeUiState(isPlayBuild))
}
