package net.mullvad.mullvadvpn.di

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

@Inject
@SingleIn(AppScope::class)
// Used to keep UiScope living beyond the activity lifespan
class UiGraphHolder(uiGraphFactory: UiGraph.Factory) {
    val uiGraph: UiGraph = uiGraphFactory.createUiGraph()
}
