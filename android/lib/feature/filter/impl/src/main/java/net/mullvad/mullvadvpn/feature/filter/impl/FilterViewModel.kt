package net.mullvad.mullvadvpn.feature.filter.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlin.collections.plus
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.Constraint
import net.mullvad.mullvadvpn.lib.model.Ownership
import net.mullvad.mullvadvpn.lib.model.ProviderId
import net.mullvad.mullvadvpn.lib.model.Providers
import net.mullvad.mullvadvpn.lib.model.RelayHopType
import net.mullvad.mullvadvpn.lib.repository.RelayListFilterRepository
import net.mullvad.mullvadvpn.lib.usecase.ProviderToOwnershipsUseCase

@AssistedInject
class FilterViewModel(
    @Assisted private val filterTarget: RelayHopType,
    providerToOwnershipsUseCase: ProviderToOwnershipsUseCase,
    private val relayListFilterRepository: RelayListFilterRepository,
) : ViewModel() {
    private val _uiSideEffect = Channel<FilterScreenSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private val selectedOwnership = MutableStateFlow<Constraint<Ownership>>(Constraint.Any)
    private val selectedProviders = MutableStateFlow<Constraint<Providers>>(Constraint.Any)

    init {
        viewModelScope.launch {
            selectedProviders.value =
                relayListFilterRepository.selectedProviders(filterTarget).first()

            selectedOwnership.value =
                relayListFilterRepository.selectedOwnership(filterTarget).first()
        }
    }

    val uiState: StateFlow<FilterUiState> =
        combine(providerToOwnershipsUseCase(), selectedOwnership, selectedProviders, ::createState)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                FilterUiState(filterTarget = filterTarget),
            )

    private fun createState(
        providerToOwnerships: Map<ProviderId, Set<Ownership>>,
        selectedOwnership: Constraint<Ownership>,
        selectedProviders: Constraint<Providers>,
    ): FilterUiState =
        FilterUiState(
            filterTarget = filterTarget,
            providerToOwnerships = providerToOwnerships,
            selectedOwnership = selectedOwnership,
            selectedProviders = selectedProviders,
        )

    fun setSelectedOwnership(ownership: Constraint<Ownership>) {
        selectedOwnership.value = ownership
    }

    fun setSelectedProvider(checked: Boolean, provider: ProviderId) {
        selectedProviders.update {
            if (checked) {
                it.check(provider, uiState.value.allProviders)
            } else {
                it.uncheck(provider, uiState.value.allProviders)
            }
        }
    }

    private fun Constraint<Providers>.check(
        provider: ProviderId,
        allProviders: Providers,
    ): Constraint<Providers> {
        return when (this) {
            is Constraint.Any -> Constraint.Any
            is Constraint.Only -> {
                val newProviderList = value + provider
                if (allProviders.size == newProviderList.size) {
                    Constraint.Any
                } else {
                    Constraint.Only(newProviderList)
                }
            }
        }
    }

    private fun Constraint<Providers>.uncheck(
        provider: ProviderId,
        allProviders: Providers,
    ): Constraint<Providers> {
        return when (this) {
            is Constraint.Any -> Constraint.Only(allProviders - provider)
            is Constraint.Only -> Constraint.Only(value - provider)
        }
    }

    fun setAllProviders(isChecked: Boolean) {
        viewModelScope.launch {
            selectedProviders.value =
                if (isChecked) {
                    Constraint.Any
                } else {
                    Constraint.Only(emptySet())
                }
        }
    }

    fun onApplyButtonClicked() {
        val newSelectedOwnership = selectedOwnership.value
        val newSelectedProviders = selectedProviders.value

        viewModelScope.launch {
            relayListFilterRepository.updateSelectedOwnershipAndProviderFilter(
                ownership = newSelectedOwnership,
                providers = newSelectedProviders,
                filterTarget = filterTarget,
            )
            _uiSideEffect.send(FilterScreenSideEffect.CloseScreen)
        }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(FilterViewModel::class)
    @ContributesIntoMap(UiScope::class)
    @Suppress("UnsafeCallOnNullableType")
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): FilterViewModel {
            return create(requireNotNull(extras[RelayHopTypeKey]))
        }

        fun create(
            filterTarget: RelayHopType,
        ): FilterViewModel
    }

    companion object {
        val RelayHopTypeKey = object : CreationExtras.Key<RelayHopType> {}
    }
}
