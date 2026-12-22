package net.mullvad.mullvadvpn.lib.repository

import arrow.core.Either
import co.touchlab.kermit.Logger
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.OptionalBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.AccountNumber
import net.mullvad.mullvadvpn.lib.model.DeleteDeviceError
import net.mullvad.mullvadvpn.lib.model.Device
import net.mullvad.mullvadvpn.lib.model.DeviceId
import net.mullvad.mullvadvpn.lib.model.DeviceState
import net.mullvad.mullvadvpn.lib.model.GetDeviceListError

@Inject
@SingleIn(AppScope::class)
class DeviceRepository(
    private val managementService: ManagementService,
    @OptionalBinding ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val deviceState: StateFlow<DeviceState?> =
        managementService.deviceState.stateIn(
            CoroutineScope(ioDispatcher),
            SharingStarted.Eagerly,
            null,
        )

    suspend fun removeDevice(
        accountNumber: AccountNumber,
        deviceId: DeviceId,
    ): Either<DeleteDeviceError, Unit> = managementService.removeDevice(accountNumber, deviceId)

    suspend fun deviceList(accountNumber: AccountNumber): Either<GetDeviceListError, List<Device>> =
        managementService.getDeviceList(accountNumber)

    suspend fun updateDevice() {
        Logger.i("Update device")
        managementService.updateDevice()
    }
}
