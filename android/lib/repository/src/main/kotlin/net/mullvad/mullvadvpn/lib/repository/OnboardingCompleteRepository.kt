package net.mullvad.mullvadvpn.lib.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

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
