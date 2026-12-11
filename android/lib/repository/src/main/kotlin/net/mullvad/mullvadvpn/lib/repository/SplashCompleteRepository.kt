package net.mullvad.mullvadvpn.lib.repository

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import net.mullvad.mullvadvpn.lib.di.UiScope

@Inject
@SingleIn(UiScope::class)
class SplashCompleteRepository {
    private var splashComplete = false

    fun isSplashComplete() = splashComplete

    fun onSplashCompleted() {
        splashComplete = true
    }
}
