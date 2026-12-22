package net.mullvad.mullvadvpn.lib.usecase.inappnotification

import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.InAppNotification
import net.mullvad.mullvadvpn.lib.repository.ChangelogRepository

@Inject
@SingleIn(UiScope::class)
@ContributesIntoSet(UiScope::class)
class NewChangelogNotificationUseCase(private val changelogRepository: ChangelogRepository) :
    InAppNotificationUseCase {
    override operator fun invoke() =
        changelogRepository.hasUnreadChangelog
            .map { if (it) InAppNotification.NewVersionChangelog else null }
            .distinctUntilChanged()
}
