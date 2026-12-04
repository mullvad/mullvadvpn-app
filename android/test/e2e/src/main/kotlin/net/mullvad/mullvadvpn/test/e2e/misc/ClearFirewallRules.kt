package net.mullvad.mullvadvpn.test.e2e.misc

import kotlinx.coroutines.runBlocking
import net.mullvad.mullvadvpn.test.e2e.router.firewall.FirewallClient
import org.junit.jupiter.api.extension.AfterTestExecutionCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.ExtensionContext

class ClearFirewallRulesAfterTest : BeforeEachCallback, AfterTestExecutionCallback {
    val firewallClient = FirewallClient()

    override fun beforeEach(context: ExtensionContext?) {
        runBlocking { firewallClient.removeAllRules() }
    }

    override fun afterTestExecution(context: ExtensionContext?) {
        runBlocking { firewallClient.removeAllRules() }
    }
}
