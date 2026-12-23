package net.mullvad.mullvadvpn.feature.home.impl.connect

import androidx.lifecycle.viewModelScope
import app.cash.turbine.test
import arrow.core.right
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.unmockkAll
import kotlin.collections.emptyList
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.mullvad.mullvadvpn.feature.home.impl.connect.notificationbanner.InAppNotificationController
import net.mullvad.mullvadvpn.lib.common.test.TestCoroutineRule
import net.mullvad.mullvadvpn.lib.model.AccountData
import net.mullvad.mullvadvpn.lib.model.ConnectionPath
import net.mullvad.mullvadvpn.lib.model.DeviceState
import net.mullvad.mullvadvpn.lib.model.DisconnectReason
import net.mullvad.mullvadvpn.lib.model.ErrorState
import net.mullvad.mullvadvpn.lib.model.GeoIpLocation
import net.mullvad.mullvadvpn.lib.model.GeoLocationId
import net.mullvad.mullvadvpn.lib.model.InAppNotification
import net.mullvad.mullvadvpn.lib.model.TunnelEndpoint
import net.mullvad.mullvadvpn.lib.model.TunnelState
import net.mullvad.mullvadvpn.lib.model.WebsiteAuthToken
import net.mullvad.mullvadvpn.lib.repository.AccountRepository
import net.mullvad.mullvadvpn.lib.repository.ChangelogRepository
import net.mullvad.mullvadvpn.lib.repository.ConnectionProxy
import net.mullvad.mullvadvpn.lib.repository.DeviceRepository
import net.mullvad.mullvadvpn.lib.repository.OnboardingCompleteRepository
import net.mullvad.mullvadvpn.lib.repository.PaymentLogic
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.usecase.ConnectionPathUseCase
import net.mullvad.mullvadvpn.lib.usecase.LastKnownLocationUseCase
import net.mullvad.mullvadvpn.lib.usecase.MultihopGuideMigrationHintUseCase
import net.mullvad.mullvadvpn.lib.usecase.OutOfTimeUseCase
import net.mullvad.mullvadvpn.lib.usecase.SelectedLocationTitleUseCase
import net.mullvad.mullvadvpn.lib.usecase.SystemVpnSettingsAvailableUseCase
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(TestCoroutineRule::class)
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectViewModelTest {
    private lateinit var viewModel: ConnectViewModel

    private val accountExpiryState = MutableStateFlow<AccountData?>(null)
    private val device = MutableStateFlow<DeviceState?>(null)
    private val notifications = MutableStateFlow<List<InAppNotification>>(emptyList())

    // Service connections
    private val mockConnectionProxy: ConnectionProxy = mockk()
    private val mockLocation: GeoIpLocation = mockk(relaxed = true)

    // Account Repository
    private val mockAccountRepository: AccountRepository = mockk(relaxed = true)

    // Device Repository
    private val mockDeviceRepository: DeviceRepository = mockk()

    // Changelog Repository
    private val mockChangelogRepository: ChangelogRepository = mockk()

    // In App Notifications
    private val mockInAppNotificationController: InAppNotificationController = mockk()

    // Select location use case
    private val mockSelectedLocationTitleUseCase: SelectedLocationTitleUseCase = mockk()

    // Payment use case
    private val mockPaymentUseCase: PaymentLogic = mockk(relaxed = true)

    // Flows
    private val tunnelState = MutableStateFlow<TunnelState>(TunnelState.Disconnected())
    private val selectedRelayItemFlow = MutableStateFlow<String?>(null)
    private val lastKnownLocationFlow = MutableStateFlow<GeoIpLocation?>(null)

    // Out Of Time Use Case
    private val outOfTimeUseCase: OutOfTimeUseCase = mockk()
    private val outOfTimeViewFlow = MutableStateFlow(false)

    // Last known location
    private val mockLastKnownLocationUseCase: LastKnownLocationUseCase = mockk()

    // System VPN Settings
    private val mockSystemVpnSettingsUseCase: SystemVpnSettingsAvailableUseCase = mockk()

    private val mockRelayListRepository: RelayListRepository = mockk()
    private val mockConnectionPathUseCase: ConnectionPathUseCase = mockk()

    private val mockUserPreferencesRepository: UserPreferencesRepository = mockk()

    private val mockMultihopGuideMigrationHintUseCase: MultihopGuideMigrationHintUseCase = mockk()

    private val mockOnboardingCompleteRepository: OnboardingCompleteRepository = mockk()

    @BeforeEach
    fun setup() {
        every { mockAccountRepository.accountData } returns accountExpiryState

        every { mockDeviceRepository.deviceState } returns device

        coEvery { mockDeviceRepository.updateDevice() } just Runs

        every { mockInAppNotificationController.notifications } returns notifications

        every { mockConnectionProxy.tunnelState } returns tunnelState

        every { mockLastKnownLocationUseCase.lastKnownDisconnectedLocation } returns
            lastKnownLocationFlow

        every { mockConnectionPathUseCase() } returns flowOf(ConnectionPath())
        every { mockRelayListRepository.relayList } returns MutableStateFlow(listOf())

        every { mockLocation.country } returns "dummy country"

        every { mockSelectedLocationTitleUseCase() } returns selectedRelayItemFlow

        every { outOfTimeUseCase.isOutOfTime } returns outOfTimeViewFlow

        every { mockMultihopGuideMigrationHintUseCase() } returns flowOf(false)

        every { mockUserPreferencesRepository.notificationPermissionAsked() } returns flowOf(true)
        coEvery { mockUserPreferencesRepository.setNotificationPermissionAsked() } just Runs
        coEvery { mockUserPreferencesRepository.setOnboardingCheckpoint(any()) } just Runs
        // Onboarding part 2 should not be initiated by these tests
        every { mockUserPreferencesRepository.onboardingCheckpoint() } returns
            flowOf(OnboardingCheckpoint.COMPLETED)

        viewModel =
            ConnectViewModel(
                accountRepository = mockAccountRepository,
                deviceRepository = mockDeviceRepository,
                changelogRepository = mockChangelogRepository,
                inAppNotificationController = mockInAppNotificationController,
                newDeviceRepository = mockk(),
                userPreferencesRepository = mockUserPreferencesRepository,
                outOfTimeUseCase = outOfTimeUseCase,
                paymentUseCase = mockPaymentUseCase,
                selectedLocationTitleUseCase = mockSelectedLocationTitleUseCase,
                connectionProxy = mockConnectionProxy,
                lastKnownLocationUseCase = mockLastKnownLocationUseCase,
                systemVpnSettingsUseCase = mockSystemVpnSettingsUseCase,
                isPlayBuild = false,
                resolveAppListing = mockk(),
                relayListRepository = mockRelayListRepository,
                connectionPath = mockConnectionPathUseCase,
                multihopGuideMigrationHintUseCase = mockMultihopGuideMigrationHintUseCase,
                onboardingCompleteRepository = mockOnboardingCompleteRepository,
            )
    }

    @AfterEach
    fun teardown() {
        viewModel.viewModelScope.coroutineContext.cancel()
        unmockkAll()
    }

    @Test
    fun `uiState should emit initial state by default`() = runTest {
        viewModel.uiState.test { assertEquals(ConnectUiState.INITIAL, awaitItem()) }
    }

    @Test
    fun `given change in tunnel state uiState should emit new tunnel state`() = runTest {
        val tunnelStateTestItem =
            TunnelState.Connected(mockk(relaxed = true), mockk(), null, emptyList())

        viewModel.uiState.test {
            assertEquals(ConnectUiState.INITIAL, awaitItem())
            tunnelState.emit(tunnelStateTestItem)
            val result = awaitItem()
            assertEquals(tunnelStateTestItem, result.tunnelState)
        }
    }

    @Test
    fun `given change in tunnelState uiState should emit new tunnelState`() = runTest {
        // Arrange
        val tunnelEndpoint: TunnelEndpoint = mockk()
        val location: GeoIpLocation = mockk()
        val tunnelStateTestItem =
            TunnelState.Connected(tunnelEndpoint, mockk(), location, emptyList())
        every { location.ipv4?.hostAddress } returns "1.1.1.1"

        // Act, Assert
        viewModel.uiState.test {
            assertEquals(ConnectUiState.INITIAL, awaitItem())
            tunnelState.emit(tunnelStateTestItem)
            val result = awaitItem()
            assertEquals(tunnelStateTestItem, result.tunnelState)
        }
    }

    @Test
    fun `given RelayListUseCase returns new selectedRelayItem uiState should emit new selectedRelayItem`() =
        runTest {
            val selectedRelayItemTitle = "Item"
            viewModel.uiState.test {
                assertEquals(ConnectUiState.INITIAL, awaitItem())

                selectedRelayItemFlow.value = selectedRelayItemTitle
                assertEquals(selectedRelayItemTitle, awaitItem().selectedRelayItemTitle)
            }
        }

    @Test
    fun `given new location in tunnel state uiState should emit new location`() = runTest {
        val locationTestItem =
            GeoIpLocation(
                ipv4 = mockk(relaxed = true),
                ipv6 = mockk(relaxed = true),
                country = "Sweden",
                city = "Gothenburg",
                location =
                    GeoLocationId.Hostname(
                        city =
                            GeoLocationId.City(
                                country = GeoLocationId.Country("se"),
                                code = "got",
                            ),
                        code = "Host",
                    ),
                latitude = 57.7065,
                longitude = 11.967,
                entryCountry = "Sweden",
                entryCity = "Gothenburg",
                entryLocation =
                    GeoLocationId.Hostname(
                        city =
                            GeoLocationId.City(
                                country = GeoLocationId.Country("se"),
                                code = "got",
                            ),
                        code = "EntryHost",
                    ),
            )

        // Act, Assert
        viewModel.uiState.test {
            tunnelState.emit(TunnelState.Disconnected(null))

            // Start of with no location
            assertNull(awaitItem().internetLocation)

            // After updated we show latest
            tunnelState.emit(TunnelState.Disconnected(locationTestItem))
            assertEquals(locationTestItem, awaitItem().internetLocation)
        }
    }

    @Test
    fun `initial state should not include any location`() =
        // Arrange
        runTest {
            val locationTestItem = null

            // Act, Assert
            viewModel.uiState.test { assertEquals(locationTestItem, awaitItem().internetLocation) }
        }

    @Test
    fun `onDisconnectClick should invoke disconnect on ConnectionProxy`() = runTest {
        // Arrange
        val mockDisconnectReason = DisconnectReason.USER_INITIATED_DISCONNECT_BUTTON
        coEvery { mockConnectionProxy.disconnect(any()) } returns true.right()

        // Act
        viewModel.onDisconnectClick()

        // Assert
        coVerify { mockConnectionProxy.disconnect(mockDisconnectReason) }
    }

    @Test
    fun `onReconnectClick should invoke reconnect on ConnectionProxy`() = runTest {
        // Arrange
        coEvery { mockConnectionProxy.reconnect() } returns true.right()

        // Act
        viewModel.onReconnectClick()

        // Assert
        coVerify { mockConnectionProxy.reconnect() }
    }

    @Test
    fun `onConnectClick should invoke connect on ConnectionProxy`() = runTest {
        // Arrange
        coEvery { mockConnectionProxy.connect() } returns true.right()

        // Act
        viewModel.onConnectClick()

        // Assert
        coVerify { mockConnectionProxy.connect() }
    }

    @Test
    fun `onCancelClick should invoke disconnect on ConnectionProxy`() = runTest {
        // Arrange
        val mockDisconnectReason = DisconnectReason.USER_INITIATED_CANCEL_BUTTON
        coEvery { mockConnectionProxy.disconnect(any()) } returns true.right()

        // Act
        viewModel.onCancelClick()

        // Assert
        coVerify { mockConnectionProxy.disconnect(mockDisconnectReason) }
    }

    @Test
    fun `given InAppNotificationController returns TunnelStateError notification uiState should emit notification`() =
        runTest {
            // Arrange
            val mockErrorState: ErrorState = mockk()
            every { mockErrorState.cause } returns mockk()
            val expectedConnectNotificationState =
                InAppNotification.TunnelStateError(mockErrorState)

            // Act, Assert
            viewModel.uiState.test {
                assertEquals(ConnectUiState.INITIAL, awaitItem())
                notifications.value = listOf(expectedConnectNotificationState)
                assertEquals(expectedConnectNotificationState, awaitItem().inAppNotification)
            }
        }

    @Test
    fun `onShowAccountClick call should result in uiSideEffect emitting OpenAccountManagementPageInBrowser`() =
        runTest {
            // Arrange
            val mockToken = WebsiteAuthToken.fromString("154c4cc94810fddac78398662b7fa0c7")
            coEvery { mockAccountRepository.getWebsiteAuthToken() } returns mockToken

            // Act, Assert
            viewModel.uiSideEffect.test {
                viewModel.onManageAccountClick()
                val action = awaitItem()
                assertIs<ConnectViewModel.UiSideEffect.OpenAccountManagementPageInBrowser>(action)
                assertEquals(mockToken, action.token)
            }
        }

    @Test
    fun `given OutOfTimeUseCase returns true uiSideEffect should emit OutOfTime`() = runTest {
        // Arrange
        val deferred = async { viewModel.uiSideEffect.first() }

        // Act
        viewModel.uiState.test {
            awaitItem()
            outOfTimeViewFlow.value = true
        }

        // Assert
        assertIs<ConnectViewModel.UiSideEffect.OutOfTime>(deferred.await())
    }

    @Test
    fun `given tunnel state error should emit last known disconnected location as location`() =
        runTest {
            // Arrange
            val tunnel = TunnelState.Error(mockk(relaxed = true))
            val lastKnownLocation: GeoIpLocation = mockk(relaxed = true)

            // Act, Assert
            viewModel.uiState.test {
                assertEquals(ConnectUiState.INITIAL, awaitItem())
                lastKnownLocationFlow.emit(lastKnownLocation)
                tunnelState.emit(tunnel)
                awaitItem()
                val result = awaitItem()
                assertEquals(lastKnownLocation, result.internetLocation)
            }
        }

    @Test
    fun `given no vpn system setting available should return the correct permission denied`() =
        runTest {
            // Arrange
            val expectedSideEffect =
                ConnectViewModel.UiSideEffect.ConnectError.PermissionDenied(false)
            every { mockSystemVpnSettingsUseCase.invoke() } returns false

            // Act
            viewModel.createVpnProfileResult(hasVpnPermission = false)

            // Assert
            viewModel.uiSideEffect.test { assertEquals(expectedSideEffect, awaitItem()) }
        }

    @Test
    fun `given vpn system setting available should return the correct permission denied`() =
        runTest {
            // Arrange
            val expectedSideEffect =
                ConnectViewModel.UiSideEffect.ConnectError.PermissionDenied(true)
            every { mockSystemVpnSettingsUseCase.invoke() } returns true

            // Act
            viewModel.createVpnProfileResult(hasVpnPermission = false)

            // Assert
            viewModel.uiSideEffect.test { assertEquals(expectedSideEffect, awaitItem()) }
        }

    @Test
    fun `given connected and onboarding part 1 completed uiSideEffect should emit onboarding check after delay`() =
        runTest {
            // Arrange
            every { mockUserPreferencesRepository.onboardingCheckpoint() } returns
                flowOf(OnboardingCheckpoint.PART_1_COMPLETED)
            val expectedSideEffect = ConnectViewModel.UiSideEffect.CheckShouldStartOnboardingPart2
            val sideEffect = async { viewModel.uiSideEffect.first() }

            // Act
            viewModel.uiState.test {
                assertEquals(ConnectUiState.INITIAL, awaitItem())
                tunnelState.value =
                    TunnelState.Connected(mockk(relaxed = true), mockk(), null, emptyList())
                cancelAndIgnoreRemainingEvents()
            }
            advanceTimeBy(1.seconds)
            runCurrent()

            // Assert
            assertEquals(expectedSideEffect, sideEffect.await())
            coVerify(exactly = 0) { mockUserPreferencesRepository.setOnboardingCheckpoint(any()) }
        }

    @Test
    fun `given connected and onboarding already completed uiSideEffect should not emit onboarding check`() =
        runTest {
            // Arrange (onboarding checkpoint is COMPLETED by default)
            viewModel.uiSideEffect.test {
                viewModel.uiState.test {
                    assertEquals(ConnectUiState.INITIAL, awaitItem())
                    tunnelState.value =
                        TunnelState.Connected(mockk(relaxed = true), mockk(), null, emptyList())
                    cancelAndIgnoreRemainingEvents()
                }

                // Act
                advanceTimeBy(1.seconds)
                runCurrent()

                // Assert
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `given not connected and onboarding part 1 completed uiSideEffect should not emit onboarding check`() =
        runTest {
            // Arrange
            every { mockUserPreferencesRepository.onboardingCheckpoint() } returns
                flowOf(OnboardingCheckpoint.PART_1_COMPLETED)

            // Act, Assert
            viewModel.uiSideEffect.test {
                viewModel.uiState.test {
                    assertEquals(ConnectUiState.INITIAL, awaitItem())
                    cancelAndIgnoreRemainingEvents()
                }

                advanceTimeBy(1.seconds)
                runCurrent()

                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `when start onboarding part 2 is true should mark part 2 started and emit start onboarding`() =
        runTest {
            // Act, Assert
            viewModel.uiSideEffect.test {
                viewModel.setShouldStartOnboardingPart2(startOnboarding = true)

                assertIs<ConnectViewModel.UiSideEffect.StartOnboardingPart2>(awaitItem())
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            coVerify(exactly = 1) {
                mockUserPreferencesRepository.setOnboardingCheckpoint(
                    OnboardingCheckpoint.PART_2_STARTED,
                )
            }
            coVerify(exactly = 0) {
                mockUserPreferencesRepository.setOnboardingCheckpoint(
                    OnboardingCheckpoint.COMPLETED,
                )
            }
        }

    @Test
    fun `when start onboarding part 2 is false should complete onboarding without side effect`() =
        runTest {
            // Act, Assert
            viewModel.uiSideEffect.test {
                viewModel.setShouldStartOnboardingPart2(startOnboarding = false)

                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            coVerify(exactly = 1) {
                mockUserPreferencesRepository.setOnboardingCheckpoint(
                    OnboardingCheckpoint.COMPLETED,
                )
            }
            coVerify(exactly = 0) {
                mockUserPreferencesRepository.setOnboardingCheckpoint(
                    OnboardingCheckpoint.PART_2_STARTED,
                )
            }
        }
}
