package net.mullvad.mullvadvpn.feature.onboarding.impl.part1

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.feature.onboarding.api.GoodToKnowStep
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

data class GoodToKnowUiState(val page: GoodToKnowOnboardingPage)

@AssistedInject
class GoodToKnowOnboardingViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
    @Assisted step: GoodToKnowStep,
) : ViewModel() {

    init {
        if (step == GoodToKnowStep.GoodToKnow1) {
            viewModelScope.launch {
                userPreferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.GOOD_TO_KNOW)
            }
        }
    }

    val uiState: StateFlow<GoodToKnowUiState> =
        MutableStateFlow(GoodToKnowUiState(page = GoodToKnowOnboardingPage.forStep(step)))

    fun complete() = viewModelScope.launch {
        userPreferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.PART_1_COMPLETED)
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(GoodToKnowOnboardingViewModel::class)
    @ContributesIntoMap(UiScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): GoodToKnowOnboardingViewModel {
            return create(requireNotNull(extras[StepKey]))
        }

        fun create(
            step: GoodToKnowStep,
        ): GoodToKnowOnboardingViewModel
    }

    companion object {
        val StepKey = object : CreationExtras.Key<GoodToKnowStep> {}
    }
}
