package net.mullvad.mullvadvpn.feature.home.impl.connect.notificationbanner

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import net.mullvad.mullvadvpn.lib.di.ApplicationScope
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.InAppNotification
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.InAppNotificationUseCase

@Inject
@SingleIn(UiScope::class)
class InAppNotificationController(
    inAppNotificationUseCases: Set<InAppNotificationUseCase>,
    @ApplicationScope scope: CoroutineScope,
) {

    val notifications =
        combine(inAppNotificationUseCases.map { it.invoke() }) {
                notifications: Array<InAppNotification?> ->
                notifications.filterNotNull()
            }
            .map {
                it.sortedWith(
                    compareBy(
                        { notification -> -notification.priority },
                        { notification -> notification.statusLevel.ordinal },
                    ),
                )
            }
            .stateIn(
                scope,
                SharingStarted.WhileSubscribed(replayExpiration = Duration.ZERO),
                emptyList(),
            )
}
