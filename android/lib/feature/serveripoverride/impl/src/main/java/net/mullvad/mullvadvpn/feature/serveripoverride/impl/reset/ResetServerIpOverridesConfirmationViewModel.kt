package net.mullvad.mullvadvpn.feature.serveripoverride.impl.reset

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.ClearAllOverridesError
import net.mullvad.mullvadvpn.lib.repository.RelayOverridesRepository

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class ResetServerIpOverridesConfirmationViewModel(
    private val relayOverridesRepository: RelayOverridesRepository,
) : ViewModel() {
    private val _uiSideEffect = Channel<ResetServerIpOverridesConfirmationUiSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    fun clearAllOverrides() = viewModelScope.launch {
        relayOverridesRepository
            .clearAllOverrides()
            .fold(
                {
                    _uiSideEffect.send(
                        ResetServerIpOverridesConfirmationUiSideEffect.OverridesError(it),
                    )
                },
                {
                    _uiSideEffect.send(
                        ResetServerIpOverridesConfirmationUiSideEffect.OverridesCleared,
                    )
                },
            )
    }
}

sealed interface ResetServerIpOverridesConfirmationUiSideEffect {
    data object OverridesCleared : ResetServerIpOverridesConfirmationUiSideEffect

    data class OverridesError(val error: ClearAllOverridesError) :
        ResetServerIpOverridesConfirmationUiSideEffect
}
