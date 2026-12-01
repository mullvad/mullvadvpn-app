package net.mullvad.mullvadvpn.feature.home.api

import kotlinx.parcelize.Parcelize
import net.mullvad.mullvadvpn.core.NavKey2

@Parcelize data class WelcomeNavKey(val showPasswordManager: Boolean) : NavKey2
