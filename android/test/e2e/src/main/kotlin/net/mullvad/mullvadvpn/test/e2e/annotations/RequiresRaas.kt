package net.mullvad.mullvadvpn.test.e2e.annotations

import net.mullvad.mullvadvpn.test.e2e.misc.ClearFirewallRulesAfterTest
import net.mullvad.mullvadvpn.test.e2e.misc.LocalNetworkPermission
import org.junit.jupiter.api.extension.ExtendWith

/** Annotation for tests making use of Raas such as the firewall or packet capture APIs. */
@Retention(AnnotationRetention.RUNTIME)
@ExtendWith(
    ShouldRunWhenHaveAccessToLocalAPI::class,
    LocalNetworkPermission::class,
    ClearFirewallRulesAfterTest::class,
)
annotation class RequiresRaas
