package net.mullvad.mullvadvpn.feature.onboarding.impl.part1

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

class NotificationsOnboardingViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    init {
        viewModelScope.launch(ioDispatcher) {
            userPreferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.NOTIFICATIONS)
        }
    }

    fun onNotificationStepDismissed() =
        viewModelScope.launch(ioDispatcher) {
            userPreferencesRepository.setNotificationPermissionAsked()
        }
}
