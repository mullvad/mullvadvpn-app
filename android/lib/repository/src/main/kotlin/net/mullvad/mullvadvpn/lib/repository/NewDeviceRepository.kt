package net.mullvad.mullvadvpn.lib.repository

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import net.mullvad.mullvadvpn.lib.di.UiScope

@Inject
@SingleIn(UiScope::class)
class NewDeviceRepository {
    private val _mutableShowNewDeviceNotification = MutableStateFlow(false)

    val isNewDevice: StateFlow<Boolean> = _mutableShowNewDeviceNotification

    fun newDeviceCreated() {
        _mutableShowNewDeviceNotification.value = true
    }

    fun clearNewDeviceCreatedNotification() {
        _mutableShowNewDeviceNotification.value = false
    }
}
