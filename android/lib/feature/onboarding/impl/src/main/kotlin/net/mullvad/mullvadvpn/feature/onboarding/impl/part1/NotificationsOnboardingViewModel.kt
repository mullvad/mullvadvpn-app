package net.mullvad.mullvadvpn.feature.onboarding.impl.part1

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.lib.di.IoDispatcher
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@Inject
@ViewModelKey
@ContributesIntoMap(UiScope::class)
class NotificationsOnboardingViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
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
