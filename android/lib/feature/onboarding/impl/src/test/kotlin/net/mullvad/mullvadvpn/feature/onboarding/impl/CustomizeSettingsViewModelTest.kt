package net.mullvad.mullvadvpn.feature.onboarding.impl

import app.cash.turbine.test
import arrow.core.Either
import arrow.core.right
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.ContentBlocker
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsSideEffect
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsUiState
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.CustomizeSettingsViewModel
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.PrivacyPolicy
import net.mullvad.mullvadvpn.feature.onboarding.impl.part2.navigation.OnboardingEditSettingNavResult
import net.mullvad.mullvadvpn.lib.common.test.TestCoroutineRule
import net.mullvad.mullvadvpn.lib.model.DefaultDnsOptions
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.model.SetWireguardConstraintsError
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import net.mullvad.mullvadvpn.lib.repository.WireguardConstraintsRepository
import net.mullvad.mullvadvpn.lib.userpreferences.OnboardingCheckpoint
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
    fun `when better privacy policy is selected should show daita page and select all blockers`() =
        runTest {
            // Arrange
            val viewModel = createViewModel()

            // Act
            viewModel.onPrivacyPolicySelected(PrivacyPolicy.BetterPrivacyLowerPerf)

            // Assert
            assertEquals(
                CustomizeSettingsUiState(
                    privacyPolicy = PrivacyPolicy.BetterPrivacyLowerPerf,
                    showDaitaPage = true,
                    contentBlockers = ContentBlocker.entries.toSet(),
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `when good privacy policy is selected should hide daita page, disable daita and select default blockers`() =
        runTest {
            // Arrange
            val viewModel = createViewModel()
            viewModel.onPrivacyPolicySelected(PrivacyPolicy.BetterPrivacyLowerPerf)
            viewModel.onDaitaEnabledChange(true)

            // Act
            viewModel.onPrivacyPolicySelected(PrivacyPolicy.GoodPrivacyGoodPerf)

            // Assert
            assertEquals(
                CustomizeSettingsUiState(
                    privacyPolicy = PrivacyPolicy.GoodPrivacyGoodPerf,
                    showDaitaPage = false,
                    daitaEnabled = false,
                    contentBlockers =
                        setOf(
                            ContentBlocker.Ads,
                            ContentBlocker.Trackers,
                            ContentBlocker.Malware,
                        ),
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `when multihop mode is selected should update the ui state`() = runTest {
        // Arrange
        val viewModel = createViewModel()

        // Act
        viewModel.onSelectMultihopMode(MultihopMode.WHEN_NEEDED)

        // Assert
        assertEquals(
            CustomizeSettingsUiState(multihopMode = MultihopMode.WHEN_NEEDED),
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
    fun `when local network sharing is enabled should update the ui state`() = runTest {
        // Arrange
        val viewModel = createViewModel()

        // Act
        viewModel.onLanSharingEnabledChange(true)

        // Assert
        assertEquals(
            CustomizeSettingsUiState(lanSharingEnabled = true),
            viewModel.uiState.value,
        )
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
    fun `when a deselected content blocker is clicked should add it to the ui state`() = runTest {
        // Arrange (ads, trackers and malware are selected by default)
        val viewModel = createViewModel()

        // Act
        viewModel.onUpdateContentBlocker(ContentBlocker.Gambling)

        // Assert
        assertEquals(
            CustomizeSettingsUiState(
                contentBlockers =
                    setOf(
                        ContentBlocker.Ads,
                        ContentBlocker.Trackers,
                        ContentBlocker.Malware,
                        ContentBlocker.Gambling,
                    ),
            ),
            viewModel.uiState.value,
        )
    }

    @Test
    fun `when an edit setting result is received should update the ui state`() = runTest {
        // Arrange
        val viewModel = createViewModel()
        val result =
            OnboardingEditSettingNavResult(
                contentBlockers = setOf(ContentBlocker.SocialMedia),
                daitaEnabled = true,
                lanSharingEnabled = true,
                multihopMode = MultihopMode.WHEN_NEEDED,
            )

        // Act
        viewModel.onEditSettingResult(result)

        // Assert
        assertEquals(
            CustomizeSettingsUiState(
                contentBlockers = setOf(ContentBlocker.SocialMedia),
                daitaEnabled = true,
                lanSharingEnabled = true,
                multihopMode = MultihopMode.WHEN_NEEDED,
            ),
            viewModel.uiState.value,
        )
    }

    @Test
    fun `when applying settings successfully should apply all settings, complete onboarding and close screen`() =
        runTest {
            // Arrange
            val viewModel = createViewModel()
            viewModel.onPrivacyPolicySelected(PrivacyPolicy.BetterPrivacyLowerPerf)
            viewModel.onSelectMultihopMode(MultihopMode.WHEN_NEEDED)
            viewModel.onDaitaEnabledChange(true)
            viewModel.onLanSharingEnabledChange(true)
            viewModel.onUpdateContentBlocker(ContentBlocker.Ads)
            coEvery { mockWireguardConstraintsRepository.setMultihop(any()) } returns Unit.right()
            coEvery { mockSettingsRepository.setDaitaEnabled(any()) } returns Unit.right()
            coEvery { mockSettingsRepository.setLocalNetworkSharing(any()) } returns Unit.right()
            val updateSlot = slot<(DefaultDnsOptions) -> DefaultDnsOptions>()
            coEvery { mockSettingsRepository.updateContentBlockers(capture(updateSlot)) } returns
                Unit.right()

            // Act, Assert
            viewModel.uiSideEffect.test {
                viewModel.onApplySettings()

                assertEquals(
                    CustomizeSettingsSideEffect.CloseScreen(didCompleteOnboarding = true),
                    awaitItem(),
                )
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            coVerify { mockWireguardConstraintsRepository.setMultihop(MultihopMode.WHEN_NEEDED) }
            coVerify { mockSettingsRepository.setDaitaEnabled(true) }
            coVerify { mockSettingsRepository.setLocalNetworkSharing(true) }
            coVerify {
                mockPreferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.COMPLETED)
            }
            assertEquals(
                DefaultDnsOptions(
                    blockTrackers = true,
                    blockMalware = true,
                    blockAdultContent = true,
                    blockGambling = true,
                    blockSocialMedia = true,
                ),
                updateSlot.captured(DefaultDnsOptions()),
            )
        }

    @Test
    fun `when applying settings fails should show a toast and not complete onboarding`() = runTest {
        // Arrange
        val viewModel = createViewModel()
        coEvery { mockWireguardConstraintsRepository.setMultihop(any()) } returns
            Either.Left(SetWireguardConstraintsError.Unknown(IllegalStateException()))

        // Act, Assert
        viewModel.uiSideEffect.test {
            viewModel.onApplySettings()

            assertEquals(
                CustomizeSettingsSideEffect.ShowToast.FailedToApplySettings,
                awaitItem(),
            )
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 0) { mockSettingsRepository.setDaitaEnabled(any()) }
        coVerify(exactly = 0) { mockSettingsRepository.setLocalNetworkSharing(any()) }
        coVerify(exactly = 0) { mockSettingsRepository.updateContentBlockers(any()) }
        coVerify(exactly = 0) { mockPreferencesRepository.setOnboardingCheckpoint(any()) }
    }

    @Test
    fun `when skipping onboarding should complete onboarding and close screen without completion`() =
        runTest {
            // Arrange
            val viewModel = createViewModel()

            // Act, Assert
            viewModel.uiSideEffect.test {
                viewModel.onSkipOnboarding()

                assertEquals(
                    CustomizeSettingsSideEffect.CloseScreen(didCompleteOnboarding = false),
                    awaitItem(),
                )
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            coVerify {
                mockPreferencesRepository.setOnboardingCheckpoint(OnboardingCheckpoint.COMPLETED)
            }
        }
}
