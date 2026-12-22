package net.mullvad.mullvadvpn.lib.usecase

import arrow.core.raise.either
import arrow.core.raise.ensure
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.di.UiScope
import net.mullvad.mullvadvpn.lib.model.SetDnsOptionsError
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository

@Inject
@SingleIn(UiScope::class)
class DeleteCustomDnsUseCase(private val settingsRepository: SettingsRepository) {
    suspend operator fun invoke(index: Int) =
        either<SetDnsOptionsError, Int> {
            val sizePriorToDeletion =
                settingsRepository.settingsUpdates.value
                    ?.tunnelOptions
                    ?.dnsOptions
                    ?.customOptions
                    ?.addresses
                    ?.size ?: 0
            ensure(sizePriorToDeletion > 0) {
                SetDnsOptionsError.Unknown(IllegalStateException("No custom DNS entries"))
            }
            settingsRepository.deleteCustomDns(index).bind()
            sizePriorToDeletion - 1
        }
}
