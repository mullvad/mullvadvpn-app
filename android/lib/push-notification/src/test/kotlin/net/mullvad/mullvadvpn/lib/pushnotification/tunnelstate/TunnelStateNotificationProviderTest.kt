package net.mullvad.mullvadvpn.lib.pushnotification.tunnelstate

import app.cash.turbine.test
import io.mockk.every
import io.mockk.mockk
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.mullvad.mullvadvpn.lib.model.AccountNumber
import net.mullvad.mullvadvpn.lib.model.Device
import net.mullvad.mullvadvpn.lib.model.DeviceId
import net.mullvad.mullvadvpn.lib.model.DeviceState
import net.mullvad.mullvadvpn.lib.model.GeoIpLocation
import net.mullvad.mullvadvpn.lib.model.Notification
import net.mullvad.mullvadvpn.lib.model.NotificationChannelId
import net.mullvad.mullvadvpn.lib.model.NotificationTunnelState
import net.mullvad.mullvadvpn.lib.model.NotificationUpdate
import net.mullvad.mullvadvpn.lib.model.PrepareError
import net.mullvad.mullvadvpn.lib.model.TunnelState
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferences
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertInstanceOf

private val FIXED_CREATION_DATE = ZonedDateTime.parse("2024-05-27T00:00:00Z")

class TunnelStateNotificationProviderTest {
    private lateinit var connectionProxy: ConnectionProxy
    private lateinit var deviceRepository: DeviceRepository
    private lateinit var userPreferencesRepository: UserPreferencesRepository

    private lateinit var tunnelStateFlow: MutableStateFlow<TunnelState>
    private lateinit var deviceStateFlow: MutableStateFlow<DeviceState>
    private lateinit var preferencesFlow: MutableStateFlow<UserPreferences>

    private val testChannelId = NotificationChannelId("test_channel")

    private lateinit var provider: TunnelStateNotificationProvider

    private val testAccountNumber = AccountNumber("1234567890123456")
    private val testDeviceId1 = DeviceId.fromString("12345678-1234-5678-1234-567812345678")

    private val testDevice =
        Device(
            id = testDeviceId1,
            name = "Device 1",
            creationDate = FIXED_CREATION_DATE.minusSeconds(100),
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    @BeforeEach
    fun setup() {
        // Initialize mocks and default behaviors
        connectionProxy = mockk()
        deviceRepository = mockk()
        userPreferencesRepository = mockk()
        val userPreferences = mockk<UserPreferences>()
        every { userPreferences.showLocationInSystemNotification } returns false

        // Setup controllable StateFlows
        tunnelStateFlow = MutableStateFlow(TunnelState.Disconnected(null))
        deviceStateFlow = MutableStateFlow(DeviceState.LoggedIn(testAccountNumber, testDevice))
        preferencesFlow = MutableStateFlow(userPreferences)

        // Link flows to repository mocks
        every { connectionProxy.tunnelState } returns tunnelStateFlow
        every { deviceRepository.deviceState } returns deviceStateFlow
        every { userPreferencesRepository.preferencesFlow() } returns preferencesFlow

        // Initialize the class under test
        provider =
            TunnelStateNotificationProvider(
                connectionProxy = connectionProxy,
                deviceRepository = deviceRepository,
                preferences = userPreferencesRepository,
                channelId = testChannelId,
                scope = CoroutineScope(UnconfinedTestDispatcher()),
            )
    }

    @Test
    fun `should emit cancel notification when device state is logged out and tunnel state is disconnected`() =
        runTest {
            provider.notifications.test {
                val initialItem = awaitItem()
                assertInstanceOf<NotificationUpdate.Notify<Notification.Tunnel>>(initialItem)
                assertInstanceOf<NotificationTunnelState.Disconnected>(initialItem.value.state)

                // When device state changes to LoggedOut
                deviceStateFlow.value = DeviceState.LoggedOut

                // Then a Cancel notification update is emitted
                val cancelItem = awaitItem()
                assertInstanceOf<NotificationUpdate.Cancel>(cancelItem)
            }
        }

    @Test
    fun `should emit connected notification when tunnel state is connected`() = runTest {
        provider.notifications.test {
            awaitItem() // Skip initial emission

            // When tunnel state becomes Connected
            tunnelStateFlow.value = TunnelState.Connected(mockk(), mockk(), emptyList())

            // Then a Connected notification update is emitted
            val update = awaitItem()
            assertInstanceOf<NotificationUpdate.Notify<Notification.Tunnel>>(update)
            assertInstanceOf<NotificationTunnelState.Connected>(update.value.state)
        }
    }

    @Test
    fun `should re-emit current notification if the show location in notification preference is changed`() =
        runTest {
            val location =
                GeoIpLocation(
                    country = "USA",
                    latitude = 40.7128,
                    longitude = -74.0060,
                    ipv4 = null,
                    ipv6 = null,
                    city = null,
                    entryCountry = null,
                    entryCity = null,
                    location = null,
                    entryLocation = null,
                )

            provider.notifications.test {
                awaitItem() // Skip initial

                // When tunnel state becomes Connected
                tunnelStateFlow.value =
                    TunnelState.Connected(mockk(), location = location, emptyList())

                // Then a Connected notification update is emitted
                val update = awaitItem()
                assertInstanceOf<NotificationUpdate.Notify<Notification.Tunnel>>(update)
                val connected1 =
                    assertInstanceOf<NotificationTunnelState.Connected>(update.value.state)
                // but the location is null because showLocationInSystemNotification is false
                assertEquals(
                    null,
                    connected1.location,
                )

                // When show location in notification preference is changed to true
                preferencesFlow.value =
                    mockk<UserPreferences>().also {
                        every { it.showLocationInSystemNotification } returns true
                    }

                // Then the notification should be re-emitted
                val update2 = awaitItem()
                assertInstanceOf<NotificationUpdate.Notify<Notification.Tunnel>>(update2)
                val connected2 =
                    assertInstanceOf<NotificationTunnelState.Connected>(update2.value.state)
                // And the location is now present in the notification
                assertEquals(
                    location,
                    connected2.location,
                )
            }
        }

    @Test
    fun `should show disconnected with prepare error when connect was skipped due to missing VPN permission`() =
        runTest {
            val prepareError = PrepareError.NotPrepared(mockk())

            provider.notifications.test {
                awaitItem() // Skip initial emission

                // When a connect attempt is skipped because VPN permission is not granted
                provider.onPrepareError(prepareError)

                // Then the notification should show disconnected with the prepare error
                val update = awaitItem()
                assertInstanceOf<NotificationUpdate.Notify<Notification.Tunnel>>(update)
                val disconnected =
                    assertInstanceOf<NotificationTunnelState.Disconnected>(update.value.state)
                assertEquals(prepareError, disconnected.prepareError)
            }
        }

    @Test
    fun `should clear prepare error override when tunnel state changes`() = runTest {
        val prepareError = PrepareError.OtherAlwaysOnApp("OtherVPN")

        provider.notifications.test {
            awaitItem() // Skip initial emission

            provider.onPrepareError(prepareError)
            val update = awaitItem()
            val disconnected =
                assertInstanceOf<NotificationTunnelState.Disconnected>(
                    (update as NotificationUpdate.Notify<Notification.Tunnel>).value.state,
                )
            assertEquals(prepareError, disconnected.prepareError)

            // When the daemon reports that the tunnel is connecting
            tunnelStateFlow.value = TunnelState.Connecting(null, null, emptyList())

            // Then the notification should follow the tunnel state
            val connectingUpdate = awaitItem()
            assertInstanceOf<NotificationTunnelState.Connecting>(
                (connectingUpdate as NotificationUpdate.Notify<Notification.Tunnel>).value.state,
            )

            // And when disconnected again, the prepare error should not reappear
            tunnelStateFlow.value = TunnelState.Disconnected(null)
            val disconnectedUpdate = awaitItem()
            val disconnectedAgain =
                assertInstanceOf<NotificationTunnelState.Disconnected>(
                    (disconnectedUpdate as NotificationUpdate.Notify<Notification.Tunnel>)
                        .value
                        .state,
                )
            assertEquals(null, disconnectedAgain.prepareError)
        }
    }

    @Test
    fun `should show disconnected with prepare error when connect was skipped due to legacy lockdown`() =
        runTest {
            provider.notifications.test {
                awaitItem() // Skip initial emission

                // When a connect attempt is skipped because a legacy VPN is in lockdown mode
                provider.onPrepareError(PrepareError.OtherLegacyAlwaysOnVpn)

                // Then a disconnected notification update is emitted with the prepare error
                val update = awaitItem()
                assertInstanceOf<NotificationUpdate.Notify<Notification.Tunnel>>(update)
                val disconnected =
                    assertInstanceOf<NotificationTunnelState.Disconnected>(update.value.state)
                assertEquals(PrepareError.OtherLegacyAlwaysOnVpn, disconnected.prepareError)
            }
        }
}
