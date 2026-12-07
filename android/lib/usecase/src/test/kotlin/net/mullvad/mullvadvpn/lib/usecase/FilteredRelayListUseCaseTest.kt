package net.mullvad.mullvadvpn.lib.usecase

import app.cash.turbine.test
import arrow.core.right
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import net.mullvad.mullvadvpn.data.activeRelays
import net.mullvad.mullvadvpn.data.countries
import net.mullvad.mullvadvpn.data.inActiveRelays
import net.mullvad.mullvadvpn.lib.grpc.ManagementService
import net.mullvad.mullvadvpn.lib.model.DiscardedRelay
import net.mullvad.mullvadvpn.lib.model.IncompatibleConstraints
import net.mullvad.mullvadvpn.lib.model.Ownership
import net.mullvad.mullvadvpn.lib.model.RelayListType
import net.mullvad.mullvadvpn.lib.model.RelayPartitions
import net.mullvad.mullvadvpn.lib.model.Settings
import net.mullvad.mullvadvpn.lib.repository.RelayListRepository
import net.mullvad.mullvadvpn.lib.repository.SettingsRepository
import org.junit.jupiter.api.Test

class FilteredRelayListUseCaseTest {

    private val mockRelayListRepository: RelayListRepository = mockk()
    private val mockSettingsRepository: SettingsRepository = mockk()
    private val mockManagementService: ManagementService = mockk()

    private val filteredRelayListUseCase =
        FilteredRelayListUseCase(
            relayListRepository = mockRelayListRepository,
            settingsRepository = mockSettingsRepository,
            managementService = mockManagementService,
        )

    @Test
    fun `when no relays are filtered out filteredRelays and allRelays should be the same`() =
        runTest {
            // Arrange
            val mockSettings = mockk<Settings>(relaxed = true)
            val mockRelayList = countries
            val partitionRelays =
                RelayPartitions(
                    matches =
                        activeRelays.associate {
                            it.name to false
                        },
                    discards =
                        inActiveRelays.map {
                            DiscardedRelay(
                                hostname = it.name,
                                why =
                                    IncompatibleConstraints(
                                        inactive = true,
                                        location = false,
                                        providers = false,
                                        ownership = false,
                                        ipVersion = false,
                                        daita = false,
                                        obfuscation = false,
                                        port = false,
                                        conflictWithOtherHop = false,
                                    ),
                            )
                        },
                )
            every { mockSettingsRepository.settingsUpdates } returns MutableStateFlow(mockSettings)
            every { mockRelayListRepository.relayList } returns MutableStateFlow(mockRelayList)
            coEvery { mockManagementService.partitionRelays(any()) } returns partitionRelays.right()

            // Act
            val result = filteredRelayListUseCase(relayListType = RelayListType.Single)

            // Assert
            result.test {
                val item = awaitItem()
                val expectedSize = activeRelays.size + inActiveRelays.size
                assertEquals(
                    expectedSize,
                    item.relayListMetaData.filteredRelays,
                )
                assertEquals(
                    expectedSize,
                    item.relayListMetaData.allRelays,
                )
            }
        }

    @Test
    fun `when relays are filtered out filtered relays should be correct`() = runTest {
        // Arrange
        val mockSettings = mockk<Settings>(relaxed = true)
        val mockRelayList = countries
        val [owned, rented] = activeRelays.partition { it.ownership == Ownership.MullvadOwned }
        val partitionRelays =
            RelayPartitions(
                matches =
                    owned.associate {
                        it.name to false
                    },
                discards =
                    rented.map {
                        DiscardedRelay(
                            hostname = it.name,
                            why =
                                IncompatibleConstraints(
                                    inactive = false,
                                    location = false,
                                    providers = false,
                                    ownership = true,
                                    ipVersion = false,
                                    daita = false,
                                    obfuscation = false,
                                    port = false,
                                    conflictWithOtherHop = false,
                                ),
                        )
                    } +
                        inActiveRelays.map {
                            DiscardedRelay(
                                hostname = it.name,
                                why =
                                    IncompatibleConstraints(
                                        inactive = true,
                                        location = false,
                                        providers = false,
                                        ownership = false,
                                        ipVersion = false,
                                        daita = false,
                                        obfuscation = false,
                                        port = false,
                                        conflictWithOtherHop = false,
                                    ),
                            )
                        },
            )
        every { mockSettingsRepository.settingsUpdates } returns MutableStateFlow(mockSettings)
        every { mockRelayListRepository.relayList } returns MutableStateFlow(mockRelayList)
        coEvery { mockManagementService.partitionRelays(any()) } returns partitionRelays.right()

        // Act
        val result = filteredRelayListUseCase(relayListType = RelayListType.Single)

        // Assert
        result.test {
            val item = awaitItem()
            val expectedAllSize = activeRelays.size + inActiveRelays.size
            val expectedFilteredSize = owned.size + inActiveRelays.size
            assertEquals(
                expectedFilteredSize,
                item.relayListMetaData.filteredRelays,
            )
            assertEquals(
                expectedAllSize,
                item.relayListMetaData.allRelays,
            )
        }
    }
}
