package net.mullvad.mullvadvpn.lib.usecase.inappnotification

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import net.mullvad.mullvadvpn.lib.model.InAppNotification
import net.mullvad.mullvadvpn.lib.repository.OnboardingCompleteRepository

class OnboardingAllSetNotificationUseCase(
    private val onboardingCompleteRepository: OnboardingCompleteRepository,
) : InAppNotificationUseCase {

    override operator fun invoke() =
        onboardingCompleteRepository.showAllSetNotification
            .map { if (it) InAppNotification.OnboardingAllSet else null }
            .distinctUntilChanged()
}
