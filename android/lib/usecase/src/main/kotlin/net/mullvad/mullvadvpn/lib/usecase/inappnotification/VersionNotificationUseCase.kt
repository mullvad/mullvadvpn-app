package net.mullvad.mullvadvpn.lib.usecase.inappnotification

import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import net.mullvad.mullvadvpn.lib.di.EnableInAppVersionNotification
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.InAppNotification
import net.mullvad.mullvadvpn.lib.model.VersionInfo
import net.mullvad.mullvadvpn.lib.repository.AppVersionInfoRepository

@Inject
@SingleIn(UiScope::class)
@ContributesIntoSet(UiScope::class)
class VersionNotificationUseCase(
    private val appVersionInfoRepository: AppVersionInfoRepository,
    @EnableInAppVersionNotification private val isVersionInfoNotificationEnabled: Boolean,
) : InAppNotificationUseCase {

    override operator fun invoke() =
        appVersionInfoRepository.versionInfo
            .map { versionInfo -> unsupportedVersionNotification(versionInfo) }
            .distinctUntilChanged()

    private fun unsupportedVersionNotification(versionInfo: VersionInfo): InAppNotification? {
        if (!isVersionInfoNotificationEnabled) {
            return null
        }

        return if (!versionInfo.isSupported) {
            InAppNotification.UnsupportedVersion(versionInfo)
        } else null
    }
}
