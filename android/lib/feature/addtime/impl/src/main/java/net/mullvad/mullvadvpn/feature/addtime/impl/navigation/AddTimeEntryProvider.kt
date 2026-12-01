package net.mullvad.mullvadvpn.feature.addtime.impl.navigation

import androidx.navigation3.runtime.EntryProviderScope
import net.mullvad.mullvadvpn.core.NavKey2
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.core.scene.SingleOverlaySceneStrategy
import net.mullvad.mullvadvpn.feature.addtime.api.AddTimeNavKey
import net.mullvad.mullvadvpn.feature.addtime.impl.AddTimeBottomSheet

fun EntryProviderScope<NavKey2>.addTimeEntry(navigator: Navigator) {
    entry<AddTimeNavKey>(metadata = SingleOverlaySceneStrategy.overlay()) {
        AddTimeBottomSheet(navigator = navigator)
    }
}
