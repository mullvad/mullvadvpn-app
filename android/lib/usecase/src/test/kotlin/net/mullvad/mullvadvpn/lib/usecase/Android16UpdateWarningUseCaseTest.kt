package net.mullvad.mullvadvpn.lib.usecase

import app.cash.turbine.test
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertIs
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.InAppNotification
import net.mullvad.mullvadvpn.lib.model.TunnelState
import net.mullvad.mullvadvpn.lib.usecase.inappnotification.Android16UpdateWarningUseCase
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertNull

class Android16UpdateWarningUseCaseTest {

    private val mockUserPreferencesRepository = mockk<UserPreferencesRepository>(relaxed = true)
    private val mockManagementService = mockk<ManagementService>()

    @BeforeEach fun setup() {}

    @Test
    fun `when android version is not 16 should return null`() = runTest {
        val useCase = createUseCase(sdkInt = 37)

        useCase().test {
            assertNull(awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `when show warning is true and connecting for a long time should return in app notification`() =
        runTest {
            val useCase = createUseCase(sdkInt = 36)

            every { mockUserPreferencesRepository.showAndroid16ConnectWarning() } returns
                flowOf(true)
            every { mockManagementService.tunnelState } returns
                flowOf(mockk<TunnelState.Connecting>())

            useCase().test {
                assertNull(awaitItem())
                val result = awaitItem()
                assertIs<InAppNotification.Android16UpgradeWarning>(result)
                awaitComplete()
            }
        }

    @Test
    fun `when show warning is false and connecting should return null`() = runTest {
        val useCase = createUseCase(sdkInt = 36)

        every { mockUserPreferencesRepository.showAndroid16ConnectWarning() } returns flowOf(false)
        every { mockManagementService.tunnelState } returns flowOf(mockk<TunnelState.Connecting>())

        useCase().test {
            assertNull(awaitItem())
            awaitComplete()
        }
    }

    @Test
    fun `when connected should set show warning to false`() = runTest {
        val useCase = createUseCase(sdkInt = 36)

        every { mockUserPreferencesRepository.showAndroid16ConnectWarning() } returns flowOf(true)
        every { mockManagementService.tunnelState } returns flowOf(mockk<TunnelState.Connected>())

        useCase().test {
            assertNull(awaitItem())
            awaitComplete()
            coVerify { mockUserPreferencesRepository.setShowAndroid16ConnectWarning(false) }
        }
    }

    private fun createUseCase(sdkInt: Int) =
        Android16UpdateWarningUseCase(
            userPreferencesRepository = mockUserPreferencesRepository,
            managementService = mockManagementService,
            sdkInt = sdkInt,
        )
}
