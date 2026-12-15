package net.mullvad.mullvadvpn.lib.model

import java.time.Duration

enum class StatusLevel {
    Error,
    Warning,
    Info,
    None,
}

sealed interface InAppNotification {
    val statusLevel: StatusLevel
    val priority: Long

    data class MultihopMigrationBlocked(val splitFilterMigration: SplitFilterMigration) :
        InAppNotification {
        override val statusLevel = StatusLevel.Error
        override val priority: Long = 1009
    }

    data class TunnelStateError(val error: ErrorState) : InAppNotification {
        override val statusLevel =
            if (error.cause is ErrorStateCause.IsOffline) {
                StatusLevel.Warning
            } else {
                StatusLevel.Error
            }
        override val priority: Long = 1008
    }

    data object Android16UpgradeWarning : InAppNotification {
        override val statusLevel = StatusLevel.Warning
        override val priority: Long = 1007
    }

    data object TunnelStateBlocked : InAppNotification {
        override val statusLevel = StatusLevel.None
        override val priority: Long = 1006
    }

    data class UnsupportedVersion(val versionInfo: VersionInfo) : InAppNotification {
        override val statusLevel = StatusLevel.Error
        override val priority: Long = 1005
    }

    data class MultihopMigration(val splitFilterMigration: SplitFilterMigration) :
        InAppNotification {
        override val statusLevel = StatusLevel.Warning
        override val priority: Long = 1004
    }

    data class AccountExpiry(val expiry: Duration) : InAppNotification {
        override val statusLevel = StatusLevel.Warning
        override val priority: Long = 1003
    }

    data object OnboardingAllSet : InAppNotification {
        override val statusLevel = StatusLevel.Info
        override val priority: Long = 1002
    }

    data class NewDevice(val deviceName: String) : InAppNotification {
        override val statusLevel = StatusLevel.Info
        override val priority: Long = 1001
    }

    data object NewVersionChangelog : InAppNotification {
        override val statusLevel = StatusLevel.Info
        override val priority: Long = 1000
    }
}
