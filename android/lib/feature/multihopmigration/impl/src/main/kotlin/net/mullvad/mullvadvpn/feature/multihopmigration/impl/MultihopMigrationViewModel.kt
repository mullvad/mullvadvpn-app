package net.mullvad.mullvadvpn.feature.multihopmigration.impl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.common.constant.VIEW_MODEL_STOP_TIMEOUT
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.Constraint
import net.mullvad.mullvadvpn.lib.model.MultihopMigrationData
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.model.RelayItemId
import net.mullvad.mullvadvpn.lib.model.Scenario
import net.mullvad.mullvadvpn.lib.model.WireguardConstraints
import net.mullvad.mullvadvpn.lib.repository.WireguardConstraintsRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@AssistedInject
class MultihopMigrationViewModel(
    @Assisted multihopMigrationData: MultihopMigrationData,
    private val wireguardConstraintsRepository: WireguardConstraintsRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {
    private val _uiSideEffect = Channel<MultihopMigrationScreenSideEffect>()
    val uiSideEffect = _uiSideEffect.receiveAsFlow()

    private val pages = generatePages(multihopMigrationData)
    private val currentPage = MutableStateFlow(0)

    val uiState: StateFlow<MultihopMigrationUiState> =
        combine(
                flowOf(pages),
                currentPage,
                wireguardConstraintsRepository.wireguardConstraints.filterNotNull(),
                ::createState,
            )
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(VIEW_MODEL_STOP_TIMEOUT),
                MultihopMigrationUiState(
                    multihopMigrationPages = emptyList(),
                    currentPageIndex = 0,
                    entryLocation = null,
                    multihopMode = null,
                ),
            )

    init {
        viewModelScope.launch { userPreferencesRepository.setHasSeenMultihopMigrationGuide() }
    }

    private fun createState(
        pages: List<MultihopMigrationPage>,
        page: Int,
        wireguardConstraints: WireguardConstraints,
    ): MultihopMigrationUiState =
        MultihopMigrationUiState(
            multihopMigrationPages = pages,
            currentPageIndex = page,
            entryLocation = wireguardConstraints.entryLocation,
            multihopMode = wireguardConstraints.multihop,
        )

    @Suppress("CyclomaticComplexMethod")
    private fun generatePages(
        multihopMigrationData: MultihopMigrationData,
    ): List<MultihopMigrationPage> = buildList {
        // Scenarios to page conversion is based on the scenario flow chart.
        when (multihopMigrationData.splitFilterMigration.scenario) {
            null -> error("Scenario should not be null")
            Scenario.ONE_A -> error("Scenario A should not show the guide")
            Scenario.ONE_B -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.OFF_TO_NEVER))
                add(MultihopMigrationPage.SeparateFilters)
                add(MultihopMigrationPage.SuggestedAction)
            }
            Scenario.TWO -> {
                add(
                    MultihopMigrationPage.NewMultihopMode(
                        MultihopMigrationState.OFF_TO_WHEN_NEEDED,
                    ),
                )
            }
            Scenario.THREE_A -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.OFF_TO_NEVER))
                add(MultihopMigrationPage.SeparateFilters)
                add(MultihopMigrationPage.SuggestedAction)
            }
            Scenario.THREE_B -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.OFF_TO_ALWAYS))
                add(MultihopMigrationPage.SeparateFilters)
                add(MultihopMigrationPage.SuggestedMultihopEntry)
            }
            Scenario.FOUR_A -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.OFF_TO_NEVER))
                add(MultihopMigrationPage.DirectOnlyRemoved)
            }
            Scenario.FOUR_B -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.OFF_TO_NEVER))
                add(MultihopMigrationPage.DirectOnlyRemoved)
                add(MultihopMigrationPage.SeparateFilters)
            }
            Scenario.FIVE_A -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.ON_TO_ALWAYS))
            }
            Scenario.FIVE_B -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.ON_TO_ALWAYS))
                add(MultihopMigrationPage.SeparateFilters)
            }
            Scenario.SIX_A -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.ON_TO_ALWAYS))
                add(MultihopMigrationPage.EntrySetToAutomatic)
            }
            Scenario.SIX_B -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.ON_TO_ALWAYS))
                add(MultihopMigrationPage.SeparateFilters)
                add(MultihopMigrationPage.SuggestedMultihopEntry)
            }
            Scenario.SEVEN_A -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.ON_TO_ALWAYS))
                add(MultihopMigrationPage.DirectOnlyRemoved)
            }
            Scenario.SEVEN_B -> {
                add(MultihopMigrationPage.NewMultihopMode(MultihopMigrationState.ON_TO_ALWAYS))
                add(MultihopMigrationPage.DirectOnlyRemoved)
                add(MultihopMigrationPage.SeparateFilters)
                add(MultihopMigrationPage.SuggestedMultihopEntry)
            }
        }

        // If the user is blocked we always want to show the suggested action page, so we will add
        // that page if needed.
        if (multihopMigrationData.userBlocked && !contains(MultihopMigrationPage.SuggestedAction)) {
            add(MultihopMigrationPage.SuggestedAction)
        }
    }

    fun nextPage() {
        if (currentPage.value < pages.size - 1) {
            currentPage.value += 1
        }
    }

    fun previousPage() {
        if (currentPage.value > 0) {
            currentPage.value -= 1
        }
    }

    fun setPage(page: Int) {
        if (page in pages.indices) {
            currentPage.value = page
        }
    }

    fun setEntryLocation(entry: Constraint<RelayItemId>) = viewModelScope.launch {
        wireguardConstraintsRepository.setEntryLocation(entry).onLeft {
            _uiSideEffect.send(MultihopMigrationScreenSideEffect.GenericError)
        }
    }

    fun setMultihopMode(multihopMode: MultihopMode) = viewModelScope.launch {
        wireguardConstraintsRepository.setMultihop(multihopMode)
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(MultihopMigrationViewModel::class)
    @ContributesIntoMap(UiScope::class)
    @Suppress("UnsafeCallOnNullableType")
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): MultihopMigrationViewModel {
            return create(requireNotNull(extras[MultihopMigrationDataKey]))
        }

        fun create(multihopMigrationData: MultihopMigrationData): MultihopMigrationViewModel
    }

    companion object {
        val MultihopMigrationDataKey = object : CreationExtras.Key<MultihopMigrationData> {}
    }
}
