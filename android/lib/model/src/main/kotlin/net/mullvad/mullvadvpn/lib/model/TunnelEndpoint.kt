package net.mullvad.mullvadvpn.lib.model

data class TunnelEndpoint(
    val entryEndpoint: Endpoint?,
    val endpoint: Endpoint,
    val quantumResistant: Boolean,
    val daita: Boolean,
)
