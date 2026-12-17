package net.mullvad.mullvadvpn.feature.onboarding.impl.part1

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class NotificationsOnboardingViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    init {
        viewModelScope.launch {
            userPreferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.NOTIFICATIONS)
        }
    }

    fun onNotificationStepDismissed() = viewModelScope.launch {
        userPreferencesRepository.setNotificationPermissionAsked()
    }
}
