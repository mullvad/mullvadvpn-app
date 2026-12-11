package net.mullvad.mullvadvpn.feature.location.impl

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.CreationExtras
import de.mannodermaus.junit5.compose.ComposeContext
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlin.reflect.KClass
import kotlinx.coroutines.flow.MutableStateFlow
import net.mullvad.mullvadvpn.feature.location.api.LocationBottomSheetState
import net.mullvad.mullvadvpn.feature.location.impl.bottomsheet.LocationBottomSheetUiState
import net.mullvad.mullvadvpn.feature.location.impl.bottomsheet.LocationBottomSheetViewModel
import net.mullvad.mullvadvpn.feature.location.impl.bottomsheet.SetAsState
import net.mullvad.mullvadvpn.feature.location.impl.data.DUMMY_RELAY_COUNTRIES
import net.mullvad.mullvadvpn.feature.location.impl.data.DUMMY_RELAY_ITEM_CUSTOM_LISTS
import net.mullvad.mullvadvpn.feature.location.impl.data.createSimpleRelayListItemList
import net.mullvad.mullvadvpn.feature.location.impl.list.SelectLocationList
import net.mullvad.mullvadvpn.feature.location.impl.list.SelectLocationListUiState
import net.mullvad.mullvadvpn.feature.location.impl.list.SelectLocationListViewModel
import net.mullvad.mullvadvpn.feature.location.impl.util.onNodeTextAndAncestorTag
import net.mullvad.mullvadvpn.feature.location.impl.util.performLongClick
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.Lce
import net.mullvad.mullvadvpn.lib.model.HopSelection
import net.mullvad.mullvadvpn.lib.model.MultihopMode
import net.mullvad.mullvadvpn.lib.model.RelayHopType
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.model.RelayListType
import net.mullvad.mullvadvpn.lib.ui.component.relaylist.RelayListItem
import net.mullvad.mullvadvpn.lib.ui.designsystem.Hierarchy
import net.mullvad.mullvadvpn.lib.ui.designsystem.Position
import net.mullvad.mullvadvpn.lib.ui.tag.GEOLOCATION_ITEM_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.RECENT_CELL_TEST_TAG
import net.mullvad.mullvadvpn.lib.usecase.FilterChip
import net.mullvad.mullvadvpn.screen.test.ComposeContext
import net.mullvad.mullvadvpn.screen.test.createEdgeToEdgeComposeExtension
import net.mullvad.mullvadvpn.screen.test.setContentWithTheme
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalTestApi::class)
class SelectLocationScreenTest {
    @JvmField @RegisterExtension val composeExtension = createEdgeToEdgeComposeExtension()

    private val listViewModel: SelectLocationListViewModel = mockk(relaxed = true)
    private val bottomSheetViewModel: LocationBottomSheetViewModel = mockk(relaxed = true)

    private val viewModelFactory: MetroViewModelFactory =
        object : MetroViewModelFactory() {
            override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel> =
                emptyMap()

            override val assistedFactoryProviders:
                Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory> =
                mapOf(
                    SelectLocationListViewModel::class to
                        {
                            object : ViewModelAssistedFactory {
                                override fun create(extras: CreationExtras): ViewModel =
                                    listViewModel
                            }
                        },
                    LocationBottomSheetViewModel::class to
                        {
                            object : ViewModelAssistedFactory {
                                override fun create(extras: CreationExtras): ViewModel =
                                    bottomSheetViewModel
                            }
                        },
                )

            override val manualAssistedFactoryProviders:
                Map<
                    KClass<out ManualViewModelAssistedFactory>,
                    () -> ManualViewModelAssistedFactory,
                > =
                emptyMap()
        }

    @BeforeEach
    fun setup() {
        MockKAnnotations.init(this)

        every { listViewModel.uiState } returns MutableStateFlow(Lce.Loading(Unit))
        every { bottomSheetViewModel.uiState } returns MutableStateFlow(Lc.Loading(Unit))
    }

    @AfterEach
    fun teardown() {
        unmockkAll()
    }

    private fun ComposeContext.initScreen(
        state: Lc<Unit, SelectLocationUiState> = Lc.Loading(Unit),
        onSelectHop: (item: RelayItem) -> Unit = {},
        onUpdateBottomSheetState: (LocationBottomSheetState) -> Unit = {},
        onModifyMultihop: (RelayItem, RelayHopType) -> Unit = { _, _ -> },
        onSearchClick: (RelayListType) -> Unit = {},
        onBackClick: () -> Unit = {},
        onFilterClick: (RelayHopType) -> Unit = {},
        onCreateCustomList: () -> Unit = {},
        onEditCustomLists: () -> Unit = {},
        removeOwnershipFilter: (RelayHopType) -> Unit = {},
        removeProviderFilter: (RelayHopType) -> Unit = {},
        onFilterChipNavigate: (FilterChip) -> Unit = {},
        onSelectRelayList: (RelayHopType) -> Unit = {},
        onSelectAutomaticEntry: () -> Unit = {},
        onAutomaticInfoClick: () -> Unit = {},
        onRecentsToggleEnableClick: () -> Unit = {},
        onRefreshRelayList: () -> Unit = {},
        onScrollToItem: (ScrollEvent) -> Unit = {},
        setMultihopMode: (MultihopMode) -> Unit = {},
    ) {

        setContentWithTheme {
            CompositionLocalProvider(LocalMetroViewModelFactory provides viewModelFactory) {
                val lazyListStates: SnapshotStateMap<RelayListType, LazyListState> = remember {
                    mutableStateMapOf()
                }
                SelectLocationScreen(
                    state = state,
                    onSearchClick = onSearchClick,
                    onBackClick = onBackClick,
                    onFilterClick = onFilterClick,
                    removeOwnershipFilter = removeOwnershipFilter,
                    removeProviderFilter = removeProviderFilter,
                    onFilterChipNavigate = onFilterChipNavigate,
                    onSelectRelayList = onSelectRelayList,
                    onRecentsToggleEnableClick = onRecentsToggleEnableClick,
                    onRefreshRelayList = onRefreshRelayList,
                    scrollToItem = onScrollToItem,
                    onSetMultihopMode = setMultihopMode,
                    relayListContent = { relayListType, bottomMargin ->
                        SelectLocationList(
                            relayListType = relayListType,
                            bottomMargin = bottomMargin,
                            onSelectRelayItem = { item, listType ->
                                if (listType is RelayListType.Multihop) {
                                    onModifyMultihop(item, listType.hopType)
                                } else {
                                    onSelectHop(item)
                                }
                            },
                            onSetMultihopToAlways = { setMultihopMode(MultihopMode.ALWAYS) },
                            onSelectAutomaticEntry = onSelectAutomaticEntry,
                            onAutomaticInfoClick = onAutomaticInfoClick,
                            onAddCustomList = onCreateCustomList,
                            onEditCustomLists = onEditCustomLists,
                            onUpdateBottomSheetState = onUpdateBottomSheetState,
                            lazyListStates = lazyListStates,
                        )
                    },
                )
            }
        }
    }

    @Test
    fun testShowRelayListState() = composeExtension.use {
        // Arrange
        every { listViewModel.uiState } returns
            MutableStateFlow(
                Lce.Content(
                    SelectLocationListUiState(
                        relayListType = RelayListType.Single,
                        relayListItems =
                            DUMMY_RELAY_COUNTRIES.map {
                                RelayListItem.GeoLocationItem(
                                    item = it,
                                    itemPosition = Position.Single,
                                    hierarchy = Hierarchy.Parent,
                                )
                            },
                        recentsEnabled = false,
                    ),
                ),
            )
        initScreen(state = Lc.Content(defaultUiState()))

        // Assert
        onNodeWithText("Relay Country 1").assertExists()
        onNodeWithText("Relay City 1").assertDoesNotExist()
        onNodeWithText("Relay host 1").assertDoesNotExist()
        onNodeWithText("Relay Country 2").assertExists()
        onNodeWithText("Relay City 2").assertDoesNotExist()
        onNodeWithText("Relay host 2").assertDoesNotExist()
    }

    @Test
    fun customListFooterShouldShowEmptyTextWhenNoCustomList() = composeExtension.use {
        // Arrange
        every { listViewModel.uiState } returns
            MutableStateFlow(
                Lce.Content(
                    SelectLocationListUiState(
                        relayListItems = listOf(RelayListItem.CustomListFooter(false)),
                        relayListType = RelayListType.Single,
                        recentsEnabled = false,
                    ),
                ),
            )
        initScreen(state = Lc.Content(defaultUiState()))

        // Assert
        onNodeWithText(CUSTOM_LISTS_EMPTY_TEXT).assertExists()
    }

    @Test
    fun whenCustomListIsClickedShouldCallOnSelectHop() = composeExtension.use {
        // Arrange
        val customList = DUMMY_RELAY_ITEM_CUSTOM_LISTS[0]
        every { listViewModel.uiState } returns
            MutableStateFlow(
                Lce.Content(
                    SelectLocationListUiState(
                        relayListItems = listOf(RelayListItem.CustomListItem(customList)),
                        relayListType = RelayListType.Single,
                        recentsEnabled = false,
                    ),
                ),
            )
        val mockedOnSelectHop: (RelayItem) -> Unit = mockk(relaxed = true)
        initScreen(
            state = Lc.Content(defaultUiState()),
            onSelectHop = mockedOnSelectHop,
        )

        // Act
        onNodeWithText(customList.name).performClick()

        // Assert
        verify { mockedOnSelectHop(customList) }
    }

    @Test
    fun whenRecentIsClickedShouldCallOnSelectHop() = composeExtension.use {
        // Arrange
        val recent = DUMMY_RELAY_COUNTRIES[0]
        every { listViewModel.uiState } returns
            MutableStateFlow(
                Lce.Content(
                    SelectLocationListUiState(
                        relayListItems = listOf(RelayListItem.RecentListItem(item = recent)),
                        relayListType = RelayListType.Single,
                        recentsEnabled = false,
                    ),
                ),
            )
        val mockedOnSelectHop: (RelayItem) -> Unit = mockk(relaxed = true)
        initScreen(
            state = Lc.Content(defaultUiState()),
            onSelectHop = mockedOnSelectHop,
        )

        // Act
        onNodeWithText(recent.name).performClick()

        // Assert
        verify { mockedOnSelectHop(recent) }
    }

    @Test
    fun ensureCustomListLongClickWorks() = composeExtension.use {
        // Arrange
        val customList = DUMMY_RELAY_ITEM_CUSTOM_LISTS[0]
        every { listViewModel.uiState } returns
            MutableStateFlow(
                Lce.Content(
                    SelectLocationListUiState(
                        relayListItems = listOf(RelayListItem.CustomListItem(item = customList)),
                        relayListType = RelayListType.Single,
                        recentsEnabled = false,
                    ),
                ),
            )
        every { bottomSheetViewModel.uiState } returns
            MutableStateFlow(
                Lc.Content(
                    LocationBottomSheetUiState.CustomList(
                        item = customList,
                        setAsExitState = SetAsState.HIDDEN,
                        setAsEntryState = SetAsState.ENABLED,
                        canDisableMultihop = false,
                    ),
                ),
            )
        val mockedOnSelectHop: (RelayItem) -> Unit = mockk(relaxed = true)
        initScreen(
            state = Lc.Content(defaultUiState()),
            onSelectHop = mockedOnSelectHop,
        )

        // Act
        onNodeWithText(customList.name).assertExists().performLongClick()
    }

    @Test
    fun ensureLocationLongClickWorks() = composeExtension.use {
        // Arrange
        val relayItem = DUMMY_RELAY_COUNTRIES[0] as RelayItem.Location
        every { listViewModel.uiState } returns
            MutableStateFlow(
                Lce.Content(
                    SelectLocationListUiState(
                        relayListItems =
                            listOf(
                                RelayListItem.GeoLocationItem(
                                    item = relayItem,
                                    itemPosition = Position.Single,
                                    hierarchy = Hierarchy.Parent,
                                    needsOtherEntry = false,
                                ),
                            ),
                        relayListType = RelayListType.Single,
                        recentsEnabled = false,
                    ),
                ),
            )
        every { bottomSheetViewModel.uiState } returns
            MutableStateFlow(
                Lc.Content(
                    LocationBottomSheetUiState.Location(
                        item = relayItem,
                        customLists = emptyList(),
                        setAsExitState = SetAsState.HIDDEN,
                        setAsEntryState = SetAsState.ENABLED,
                        canDisableMultihop = false,
                    ),
                ),
            )
        val mockedOnSelectHop: (RelayItem) -> Unit = mockk(relaxed = true)
        initScreen(
            state = Lc.Content(defaultUiState()),
            onSelectHop = mockedOnSelectHop,
        )

        // Act
        onNodeWithText(relayItem.name).assertExists().performLongClick()
    }

    @Test
    fun whenOpeningScreenAndRecentsEnabledShouldScrollToTheSelectedRecent() {
        composeExtension.use {
            // Arrange
            val selectableItem = DUMMY_RELAY_COUNTRIES[3].relays.last()
            every { listViewModel.uiState } returns
                MutableStateFlow(
                    Lce.Content(
                        SelectLocationListUiState(
                            relayListItems =
                                createSimpleRelayListItemList(
                                    recentItems = listOf(selectableItem),
                                    customListItem = DUMMY_RELAY_ITEM_CUSTOM_LISTS,
                                    locationItems = DUMMY_RELAY_COUNTRIES,
                                    selectedItem = selectableItem.id,
                                ),
                            relayListType = RelayListType.Single,
                            recentsEnabled = false,
                        ),
                    ),
                )
            initScreen(state = Lc.Content(defaultUiState()))

            // Assert
            onNode(
                    hasText(selectableItem.name)
                        .and(hasAnyAncestor(hasTestTag(RECENT_CELL_TEST_TAG))),
                    useUnmergedTree = true,
                )
                .assertExists()
        }
    }

    @Test
    fun whenOpeningScreenAndRecentsDisabledShouldScrollToTheSelectedLocation() {
        composeExtension.use {
            // Arrange
            val selectableItem = DUMMY_RELAY_COUNTRIES[3].relays.last()
            every { listViewModel.uiState } returns
                MutableStateFlow(
                    Lce.Content(
                        SelectLocationListUiState(
                            relayListItems =
                                createSimpleRelayListItemList(
                                    customListItem = DUMMY_RELAY_ITEM_CUSTOM_LISTS,
                                    locationItems = DUMMY_RELAY_COUNTRIES,
                                    selectedItem = selectableItem.id,
                                ),
                            relayListType = RelayListType.Single,
                            recentsEnabled = false,
                        ),
                    ),
                )
            initScreen(state = Lc.Content(defaultUiState().copy(isRecentsEnabled = false)))

            // Assert
            onNodeTextAndAncestorTag(
                    ancestorTag = GEOLOCATION_ITEM_TAG,
                    text = selectableItem.name,
                    useUnmergedTree = true,
                )
                .assertExists()
        }
    }

    @Test
    fun whenRelayListIsEmptyShouldShowEmptyState() = composeExtension.use {
        // Arrange
        every { listViewModel.uiState } returns
            MutableStateFlow(
                Lce.Content(
                    SelectLocationListUiState(
                        relayListType = RelayListType.Single,
                        relayListItems =
                            createSimpleRelayListItemList(
                                recentItems = emptyList(),
                                customListItem = emptyList(),
                                locationItems = emptyList(),
                                selectedItem = null,
                            ),
                        recentsEnabled = false,
                    ),
                ),
            )
        initScreen(
            state =
                Lc.Content(
                    defaultUiState()
                        .copy(isSearchButtonEnabled = false, isEntryFilterButtonEnabled = false),
                ),
        )

        // Assert
        onNodeWithText(RELAY_LOCATIONS_EMPTY_TEXT_FIRST_LINE).assertExists()
        onNodeWithText(RELAY_LOCATIONS_EMPTY_TEXT_SECOND_LINE).assertExists()
    }

    companion object {
        private const val CUSTOM_LISTS_EMPTY_TEXT = "To create a custom list press the \"+\""
        private const val RELAY_LOCATIONS_EMPTY_TEXT_FIRST_LINE = "No matching servers found."
        private const val RELAY_LOCATIONS_EMPTY_TEXT_SECOND_LINE =
            "Please try changing your filters."
    }
}

private fun defaultUiState(): SelectLocationUiState =
    SelectLocationUiState(
        filterChips = emptyList(),
        multihopListSelection = RelayHopType.EXIT,
        isSearchButtonEnabled = true,
        isEntryFilterButtonEnabled = true,
        isRecentsEnabled = true,
        hopSelection = HopSelection.Single(null),
        tunnelErrorStateCause = null,
        isEntryFilteringEnabled = true,
        lastKnownLocation = null,
        entryCountry = "Sweden",
        hasAnyEntryFilter = false,
        hasAnyExitFilter = false,
        activeMultihopMode = MultihopMode.WHEN_NEEDED,
    )
