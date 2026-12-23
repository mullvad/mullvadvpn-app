package net.mullvad.mullvadvpn.lib.model

sealed class TunnelState {
    data class Disconnected(val location: GeoIpLocation? = null) : TunnelState()

    data class Connecting(
        val endpoint: TunnelEndpoint?,
        val obfuscationMultiplexer: List<ObfuscationEndpoint>,
        val location: GeoIpLocation?,
        val featureIndicators: List<FeatureIndicator>,
    ) : TunnelState()

    data class Connected(
        val endpoint: TunnelEndpoint,
        val selectedObfuscationEndpoint: ObfuscationEndpoint,
        val location: GeoIpLocation?,
        val featureIndicators: List<FeatureIndicator>,
    ) : TunnelState()

    data class Disconnecting(val actionAfterDisconnect: ActionAfterDisconnect) : TunnelState()

    data class Error(val errorState: ErrorState) : TunnelState()

    fun featureIndicators(): List<FeatureIndicator>? =
        when (this) {
            is Connected -> featureIndicators
            is Connecting -> featureIndicators.adjustForAntiCensorship()
            else -> null
        }

    fun location(): GeoIpLocation? =
        when (this) {
            is Connected -> location
            is Connecting -> location
            is Disconnecting -> null
            is Disconnected -> location
            is Error -> null
        }

    fun isConnectingOrDisconnecting(): Boolean =
        when (this) {
            is Connecting,
            is Disconnecting -> true
            else -> false
        }

    fun isConnectingOrConnected(): Boolean =
        when (this) {
            is Connected,
            is Connecting -> true
            is Disconnecting -> actionAfterDisconnect == ActionAfterDisconnect.Reconnect
            else -> false
        }

    fun isSecured(): Boolean =
        when (this) {
            is Connected,
            is Connecting,
            is Disconnecting -> true
            is Disconnected -> false
            is Error -> this.errorState.isBlocking
        }

    fun isBlocked(): Boolean =
        when (this) {
            is Connected,
            is Disconnected -> false
            is Connecting,
            is Disconnecting -> true
            is Error -> this.errorState.isBlocking
        }

    /// True if we are currently performing a "magic" multihop due to the "when needed"
    /// setting being active and it being necessary.
    fun isWhenNeededMultihopInEffect(): Boolean =
        featureIndicators()?.contains(FeatureIndicator.MULTIHOP_AUTO) == true

    private fun List<FeatureIndicator>.adjustForAntiCensorship(): List<FeatureIndicator> =
        this.map {
                if (it in ANTI_CENSORSHIP_FEATURE_INDICATORS) {
                    FeatureIndicator.ANTI_CENSORSHIP
                } else {
                    it
                }
            }
            .distinct()
}
