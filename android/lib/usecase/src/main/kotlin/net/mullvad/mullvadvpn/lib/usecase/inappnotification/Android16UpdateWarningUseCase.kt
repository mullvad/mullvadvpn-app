package net.mullvad.mullvadvpn.lib.usecase.inappnotification

import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import net.mullvad.mullvadvpn.lib.di.SdkInt
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.ActionAfterDisconnect
import net.mullvad.mullvadvpn.lib.model.InAppNotification
import net.mullvad.mullvadvpn.lib.model.TunnelState
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository

@Inject
@SingleIn(AppScope::class)
@ContributesIntoSet(UiScope::class)
class Android16UpdateWarningUseCase(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val managementService: ManagementService,
    @SdkInt private val sdkInt: Int,
) : InAppNotificationUseCase {
    @OptIn(ExperimentalCoroutinesApi::class)
    override operator fun invoke(): Flow<InAppNotification?> =
        if (sdkInt != Build.VERSION_CODES.BAKLAVA) {
            flowOf(null)
        } else {
            combine(
                    userPreferencesRepository.showAndroid16ConnectWarning().distinctUntilChanged(),
                    managementService.tunnelState.map { it.toTunState() }.distinctUntilChanged(),
                ) { showWarning, tunState ->
                    showWarning to tunState
                }
                .transformLatest { [showWarning, tunState] ->
                    when {
                        showWarning && tunState == SimpleTunState.Connecting -> {
                            emit(null)
                            delay(SHOW_WARNING_DELAY)
                            emit(InAppNotification.Android16UpgradeWarning)
                        }
                        showWarning && tunState == SimpleTunState.Connected -> {
                            // User is connected, we know this warning is not relevant so we remove
                            // it
                            // and don't show the warning again.
                            userPreferencesRepository.setShowAndroid16ConnectWarning(false)
                            emit(null)
                        }
                        else -> emit(null)
                    }
                }
        }

    private fun TunnelState.toTunState(): SimpleTunState =
        when (this) {
            is TunnelState.Connecting -> SimpleTunState.Connecting
            is TunnelState.Disconnecting if
                actionAfterDisconnect == ActionAfterDisconnect.Reconnect
             -> SimpleTunState.Connecting
            is TunnelState.Connected -> SimpleTunState.Connected
            else -> SimpleTunState.Other
        }

    private enum class SimpleTunState {
        Connecting,
        Connected,
        Other,
    }

    companion object {
        private val SHOW_WARNING_DELAY = 2.seconds
    }
}
