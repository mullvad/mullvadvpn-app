package net.mullvad.mullvadvpn.feature.onboarding.impl

import app.cash.turbine.test
import arrow.core.Either
import arrow.core.right
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.ContentBlocker
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsSideEffect
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsUiState
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsViewModel
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.PrivacyPolicy
import net.mullvad.mullvadvpn.lib.common.test.TestCoroutineRule
import net.mullvad.mullvadvpn.lib.model.DefaultDnsOptions
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.model.SetWireguardConstraintsError
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.repository.WireguardConstraintsRepository
import net.mullvad.mullvadvpn.lib.userpreferences.UserPreferencesRepository
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(TestCoroutineRule::class)
class CustomizeSettingsViewModelTest {

    private val mockSettingsRepository: SettingsRepository = mockk(relaxed = true)
    private val mockWireguardConstraintsRepository: WireguardConstraintsRepository =
        mockk(relaxed = true)
    private val mockPreferencesRepository: UserPreferencesRepository = mockk(relaxed = true)

    private fun createViewModel() =
        CustomizeSettingsViewModel(
            settingsRepository = mockSettingsRepository,
            wireguardConstraintsRepository = mockWireguardConstraintsRepository,
            preferencesRepository = mockPreferencesRepository,
        )

    @Test
    fun `ui state should have the default values`() = runTest {
        // Arrange
        val viewModel = createViewModel()

        // Act, Assert
        assertEquals(CustomizeSettingsUiState(), viewModel.uiState.value)
    }

    @Test
    fun `when privacy policy is selected should update the ui state`() = runTest {
        // Arrange
        val viewModel = createViewModel()

        // Act
        viewModel.onPrivacyPolicySelected(PrivacyPolicy.BetterPrivacyLowerPerf)

        // Assert
        assertEquals(
            PrivacyPolicy.BetterPrivacyLowerPerf,
            viewModel.uiState.value.privacyPolicy,
        )
    }

    @Test
    fun `when multihop mode is selected should update the ui state`() = runTest {
        // Arrange
        val viewModel = createViewModel()

        // Act
        viewModel.onSelectMultihopMode(MultihopMode.ALWAYS)

        // Assert
        assertEquals(
            CustomizeSettingsUiState(multihopMode = MultihopMode.ALWAYS),
            viewModel.uiState.value,
        )
    }

    @Test
    fun `when daita is enabled should update the ui state`() = runTest {
        // Arrange
        val viewModel = createViewModel()

        // Act
        viewModel.onDaitaEnabledChange(true)

        // Assert
        assertEquals(CustomizeSettingsUiState(daitaEnabled = true), viewModel.uiState.value)
    }

    @Test
    fun `when a selected content blocker is clicked should remove it from the ui state`() =
        runTest {
            // Arrange (ads, trackers and malware are selected by default)
            val viewModel = createViewModel()

            // Act
            viewModel.onUpdateContentBlocker(ContentBlocker.Ads)

            // Assert
            assertEquals(
                CustomizeSettingsUiState(
                    contentBlockers = setOf(ContentBlocker.Trackers, ContentBlocker.Malware),
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `when content blocker is selected twice should add it back to the ui state`() = runTest {
        // Arrange (ads, trackers and malware are selected by default)
        val viewModel = createViewModel()
        viewModel.onUpdateContentBlocker(ContentBlocker.Ads)

        // Act
        viewModel.onUpdateContentBlocker(ContentBlocker.Ads)

        // Assert
        assertEquals(CustomizeSettingsUiState(), viewModel.uiState.value)
    }

    @Test
    fun `when applying settings successfully should apply all selected settings and close the screen`() =
        runTest {
            // Arrange
            val viewModel = createViewModel()
            viewModel.onPrivacyPolicySelected(PrivacyPolicy.GoodPrivacyGoodPerf)
            viewModel.onSelectMultihopMode(MultihopMode.ALWAYS)
            viewModel.onDaitaEnabledChange(true)
            viewModel.onUpdateContentBlocker(ContentBlocker.Ads)
            viewModel.onUpdateContentBlocker(ContentBlocker.Gambling)
            coEvery { mockWireguardConstraintsRepository.setMultihop(any()) } returns Unit.right()
            coEvery { mockSettingsRepository.setDaitaEnabled(any()) } returns Unit.right()
            coEvery { mockSettingsRepository.setLocalNetworkSharing(any()) } returns Unit.right()
            val updateSlot = slot<(DefaultDnsOptions) -> DefaultDnsOptions>()
            coEvery { mockSettingsRepository.updateContentBlockers(capture(updateSlot)) } returns
                Unit.right()

            // Act, Assert
            viewModel.uiSideEffect.test {
                viewModel.onApplySettings()

                assertIs<CustomizeSettingsSideEffect.CloseScreen>(awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            coVerify { mockWireguardConstraintsRepository.setMultihop(MultihopMode.ALWAYS) }
            coVerify { mockSettingsRepository.setDaitaEnabled(true) }
            assertEquals(
                DefaultDnsOptions(
                    blockTrackers = true,
                    blockMalware = true,
                    blockGambling = true,
                ),
                updateSlot.captured(DefaultDnsOptions()),
            )
        }

    @Test
    fun `when applying settings fails should show a failed to apply settings toast`() = runTest {
        // Arrange
        val viewModel = createViewModel()
        coEvery { mockWireguardConstraintsRepository.setMultihop(any()) } returns
            Either.Left(SetWireguardConstraintsError.Unknown(IllegalStateException()))
        coEvery { mockSettingsRepository.setDaitaEnabled(any()) } returns Unit.right()
        coEvery { mockSettingsRepository.updateContentBlockers(any()) } returns Unit.right()

        // Act, Assert
        viewModel.uiSideEffect.test {
            viewModel.onApplySettings()

            assertIs<CustomizeSettingsSideEffect.ShowToast.FailedToApplySettings>(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 0) { mockSettingsRepository.setDaitaEnabled(any()) }
        coVerify(exactly = 0) { mockSettingsRepository.updateContentBlockers(any()) }
    }
}
