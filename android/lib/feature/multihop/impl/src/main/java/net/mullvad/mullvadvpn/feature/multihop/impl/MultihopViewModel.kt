package net.mullvad.mullvadvpn.feature.multihop.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.repository.WireguardConstraintsRepository
import net.mullvad.mullvadvpn.lib.usecase.MultihopInEffectStatus
import net.mullvad.mullvadvpn.lib.usecase.MultihopInEffectUseCase

@AssistedInject
class MultihopViewModel(
    @Assisted private val isModal: Boolean,
    private val wireguardConstraintsRepository: WireguardConstraintsRepository,
    multihopInEffectUseCase: MultihopInEffectUseCase,
) : ViewModel() {

    val uiState: StateFlow<Lc<Boolean, MultihopUiState>> =
        combine(
                wireguardConstraintsRepository.wireguardConstraints.filterNotNull(),
                multihopInEffectUseCase(),
            ) { wireguardConstraints, multihopInEffect ->
                Lc.Content(
                    MultihopUiState(
                        mode = wireguardConstraints.multihop,
                        showExtraWhenNeededInfo =
                            multihopInEffect == MultihopInEffectStatus.WhenNeededInEffect,
                        isModal = isModal,
                    ),
                )
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                Lc.Loading(isModal),
            )

    fun setMultihopMode(mode: MultihopMode) {
        viewModelScope.launch { wireguardConstraintsRepository.setMultihop(mode) }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(MultihopViewModel::class)
    @ContributesIntoMap(UiScope::class)
    @Suppress("UnsafeCallOnNullableType")
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): MultihopViewModel {
            return create(requireNotNull(extras[IsModalKey]))
        }

        fun create(
            isModal: Boolean,
        ): MultihopViewModel
    }

    companion object {
        val IsModalKey = object : CreationExtras.Key<Boolean> {}
    }
}

data class MultihopUiState(
    val mode: MultihopMode,
    val showExtraWhenNeededInfo: Boolean,
    val isModal: Boolean = false,
)
