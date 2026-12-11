package net.mullvad.mullvadvpn.lib.repository

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.mullvad.mullvadvpn.lib.di.UiScope

@Inject
@SingleIn(UiScope::class)
class OnboardingCompleteRepository {

    private val _showAllSetNotification = MutableStateFlow(false)
    val showAllSetNotification = _showAllSetNotification.asStateFlow()

    fun showOnboardingAllSetNotification() {
        _showAllSetNotification.value = true
    }

    fun dismissOnboardingAllSetNotification() {
        _showAllSetNotification.value = false
    }
}
