package net.mullvad.mullvadvpn.feature.location.impl

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import net.mullvad.mullvadvpn.feature.location.api.LocationBottomSheetState
import net.mullvad.mullvadvpn.lib.model.CustomListId
import net.mullvad.mullvadvpn.lib.model.RelayItem
import net.mullvad.mullvadvpn.lib.model.RelayItemId
import net.mullvad.mullvadvpn.lib.model.RelayListType
import net.mullvad.mullvadvpn.lib.ui.component.DividerButton
import net.mullvad.mullvadvpn.lib.ui.component.applyHighlights
import net.mullvad.mullvadvpn.lib.ui.component.listitem.LeadingContentAnimatedVisibility
import net.mullvad.mullvadvpn.lib.ui.component.listitem.SelectableListItem
import net.mullvad.mullvadvpn.lib.ui.component.relaylist.RelayListItem
import net.mullvad.mullvadvpn.lib.ui.component.relaylist.SelectableRelayListItem
import net.mullvad.mullvadvpn.lib.ui.component.text.ListItemInfo
import net.mullvad.mullvadvpn.lib.ui.designsystem.Hierarchy
import net.mullvad.mullvadvpn.lib.ui.designsystem.ListHeader
import net.mullvad.mullvadvpn.lib.ui.designsystem.ListItemClickArea
import net.mullvad.mullvadvpn.lib.ui.designsystem.ListItemDefaults
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadListItem
import net.mullvad.mullvadvpn.lib.ui.designsystem.Position
import net.mullvad.mullvadvpn.lib.ui.tag.LOCATION_CELL_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.RECENT_CELL_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.SELECT_LOCATION_CUSTOM_LIST_HEADER_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.highlight

/** Used by both the select location screen and search select location screen */
@Suppress("LongParameterList")
fun LazyListScope.relayListContent(
    relayListItems: List<RelayListItem>,
    relayListType: RelayListType,
    onSelectRelayItem: (RelayItem) -> Unit,
    onSelectAutomaticEntry: () -> Unit,
    onAutomaticInfoClick: () -> Unit,
    onToggleExpand: (RelayItemId, CustomListId?, Boolean) -> Unit,
    onUpdateBottomSheetState: (LocationBottomSheetState) -> Unit,
    customListHeader:
        @Composable
        (LazyItemScope.(listItem: RelayListItem.CustomListHeader) -> Unit) =
        {},
    locationHeader: @Composable (LazyItemScope.(Int, Int) -> Unit) =
        { filteredRelaysCount, totalRelaysCount ->
            RelayLocationHeader(filteredRelaysCount, totalRelaysCount)
        },
) {
    items(
        items = relayListItems,
        key = { item: RelayListItem -> item.key },
        contentType = { item: RelayListItem -> item.contentType },
        itemContent = { listItem: RelayListItem ->
            Column(modifier = Modifier.animateItem()) {
                when (listItem) {
                    is RelayListItem.CustomListHeader -> customListHeader(listItem)
                    is RelayListItem.CustomListItem ->
                        CustomListItem(
                            listItem = listItem,
                            relayListType = relayListType,
                            annotatedTitle =
                                listItem.highlights?.applyHighlights(
                                    listItem.item.name,
                                    highlightColor = MaterialTheme.colorScheme.highlight,
                                ),
                            onSelect = onSelectRelayItem,
                            onToggleExpand = onToggleExpand,
                            onUpdateBottomSheetState = onUpdateBottomSheetState,
                        )

                    is RelayListItem.CustomListEntryItem ->
                        CustomListEntryItem(
                            listItem = listItem,
                            relayListType = relayListType,
                            onSelect = onSelectRelayItem,
                            onToggleExpand = onToggleExpand,
                            onUpdateBottomSheetState = onUpdateBottomSheetState,
                        )

                    is RelayListItem.CustomListFooter -> CustomListFooter(listItem)
                    is RelayListItem.LocationHeader ->
                        locationHeader(listItem.filteredRelays, listItem.allRelays)

                    is RelayListItem.AutomaticEntryItem ->
                        AutomaticItem(
                            listItem,
                            onSelectAutomaticEntry = onSelectAutomaticEntry,
                            onAutomaticInfoClick = onAutomaticInfoClick,
                        )

                    is RelayListItem.GeoLocationItem ->
                        GeoLocationItem(
                            listItem = listItem,
                            relayListType = relayListType,
                            annotatedTitle =
                                listItem.highlights?.applyHighlights(
                                    listItem.item.name,
                                    highlightColor = MaterialTheme.colorScheme.highlight,
                                ),
                            onSelect = onSelectRelayItem,
                            onToggleExpand = onToggleExpand,
                            onUpdateBottomSheetState = onUpdateBottomSheetState,
                        )

                    RelayListItem.RecentsListHeader -> RecentsListHeader()
                    is RelayListItem.RecentListItem ->
                        RecentListItem(
                            listItem = listItem,
                            relayListType = relayListType,
                            onSelect = onSelectRelayItem,
                            onUpdateBottomSheetState = onUpdateBottomSheetState,
                        )

                    RelayListItem.RecentsListFooter -> RecentsListFooter()
                    is RelayListItem.EmptyRelayList -> EmptyRelayListText()
                    is RelayListItem.LocationsEmptyText -> LocationsEmptyText(listItem.searchTerm)
                    is RelayListItem.SectionDivider -> SectionDivider()
                }
            }
        },
    )
}

@Composable
private fun LocationsEmptyText(searchTerm: String) {
    Text(
        text = stringResource(R.string.search_no_matches_for_text, searchTerm),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(Dimens.cellVerticalSpacing),
    )
}

@Composable
fun Modifier.positionalPadding(itemPosition: Position): Modifier =
    when (itemPosition) {
        Position.Top,
        Position.Single -> padding(top = Dimens.miniPadding)

        Position.Middle -> padding(top = Dimens.listItemDivider)
        Position.Bottom -> padding(top = Dimens.listItemDivider, bottom = Dimens.miniPadding)
    }

@Composable
private fun AutomaticItem(
    listItem: RelayListItem.AutomaticEntryItem,
    onSelectAutomaticEntry: () -> Unit,
    onAutomaticInfoClick: () -> Unit,
) {
    val colors = ListItemDefaults.colors()

    MullvadListItem(
        modifier =
            Modifier.positionalPadding(listItem.itemPosition).testTag(LOCATION_CELL_TEST_TAG),
        isSelected = listItem.isSelected,
        isEnabled = true,
        onClick = onSelectAutomaticEntry,
        colors = colors,
        mainClickArea = ListItemClickArea.LeadingAndMain,
        leadingContent = {
            LeadingContentAnimatedVisibility(
                modifier = Modifier.align(Alignment.Center),
                visible = listItem.isSelected,
            ) {
                if (listItem.isSelected) {
                    Icon(
                        modifier = Modifier.padding(end = Dimens.smallPadding),
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                    )
                }
            }
        },
        content = {
            Text(
                text = stringResource(R.string.automatic),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            DividerButton(onClick = onAutomaticInfoClick, icon = Icons.Rounded.Info)
        },
    )
}

@Composable
private fun GeoLocationItem(
    listItem: RelayListItem.GeoLocationItem,
    relayListType: RelayListType,
    annotatedTitle: AnnotatedString?,
    onSelect: (RelayItem) -> Unit,
    onToggleExpand: (RelayItemId, CustomListId?, Boolean) -> Unit,
    onUpdateBottomSheetState: (LocationBottomSheetState) -> Unit,
) {
    SelectableRelayListItem(
        relayListItem = listItem,
        annotatedTitle = annotatedTitle,
        onClick = { onSelect(listItem.item) },
        onLongClick = {
            onUpdateBottomSheetState(
                LocationBottomSheetState.ShowLocationBottomSheet(
                    item = listItem.item,
                    relayListType = relayListType,
                ),
            )
        },
        onToggleExpand = { onToggleExpand(listItem.item.id, null, it) },
        modifier =
            Modifier.positionalPadding(listItem.itemPosition).testTag(LOCATION_CELL_TEST_TAG),
        showMultihopWhenNeededIcon = listItem.needsOtherEntry,
    )
}

@Composable
private fun RecentListItem(
    listItem: RelayListItem.RecentListItem,
    relayListType: RelayListType,
    onSelect: (RelayItem) -> Unit,
    onUpdateBottomSheetState: (LocationBottomSheetState) -> Unit,
) {
    val subtitle =
        when (val relayItem = listItem.item) {
            is RelayItem.Location.Relay ->
                stringResource(
                    R.string.country_comma_city,
                    relayItem.countryName,
                    relayItem.cityName,
                )

            is RelayItem.Location.City -> relayItem.countryName
            is RelayItem.Location.Country,
            is RelayItem.CustomList -> null
        }

    SelectableListItem(
        modifier = Modifier.positionalPadding(listItem.itemPosition),
        isSelected = listItem.isSelected,
        isEnabled = listItem.item.active,
        testTag = RECENT_CELL_TEST_TAG,
        title = listItem.item.name,
        subtitle = subtitle,
        onClick = { onSelect(listItem.item) },
        onLongClick = {
            when (val entry = listItem.item) {
                is RelayItem.CustomList ->
                    onUpdateBottomSheetState(
                        LocationBottomSheetState.ShowEditCustomListBottomSheet(
                            item = entry,
                            relayListType = relayListType,
                        ),
                    )

                is RelayItem.Location ->
                    onUpdateBottomSheetState(
                        LocationBottomSheetState.ShowLocationBottomSheet(
                            item = entry,
                            relayListType = relayListType,
                        ),
                    )
            }
        },
    )
}

@Composable
private fun CustomListItem(
    listItem: RelayListItem.CustomListItem,
    relayListType: RelayListType,
    annotatedTitle: AnnotatedString? = null,
    onSelect: (RelayItem) -> Unit,
    onToggleExpand: (RelayItemId, CustomListId?, Boolean) -> Unit,
    onUpdateBottomSheetState: (LocationBottomSheetState) -> Unit,
) {
    SelectableRelayListItem(
        relayListItem = listItem,
        annotatedTitle = annotatedTitle,
        onClick = { onSelect(listItem.item) },
        onLongClick = {
            onUpdateBottomSheetState(
                LocationBottomSheetState.ShowEditCustomListBottomSheet(
                    item = listItem.item,
                    relayListType = relayListType,
                ),
            )
        },
        onToggleExpand = { onToggleExpand(listItem.item.id, null, it) },
        modifier = Modifier.positionalPadding(listItem.itemPosition),
    )
}

@Composable
private fun CustomListEntryItem(
    listItem: RelayListItem.CustomListEntryItem,
    relayListType: RelayListType,
    onSelect: (RelayItem) -> Unit,
    onToggleExpand: (RelayItemId, CustomListId?, Boolean) -> Unit,
    onUpdateBottomSheetState: (LocationBottomSheetState) -> Unit,
) {
    SelectableRelayListItem(
        relayListItem = listItem,
        onClick = { onSelect(listItem.item) },
        // Only direct children can be removed
        onLongClick =
            if (listItem.hierarchy == Hierarchy.Child1) {
                {
                    onUpdateBottomSheetState(
                        LocationBottomSheetState.ShowCustomListsEntryBottomSheet(
                            customListId = listItem.parentId,
                            item = listItem.item,
                            relayListType = relayListType,
                        ),
                    )
                }
            } else {
                null
            },
        onToggleExpand = { expand: Boolean ->
            onToggleExpand(listItem.item.id, listItem.parentId, expand)
        },
        showMultihopWhenNeededIcon = listItem.needsOtherEntry,
        modifier = Modifier.positionalPadding(listItem.itemPosition),
    )
}

@Composable
fun CustomListHeader(addCustomList: () -> Unit, editCustomLists: (() -> Unit)?) {
    ListHeader(
        { Text(stringResource(R.string.custom_lists), overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            IconButton(onClick = addCustomList) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(id = R.string.new_list),
                )
            }
            editCustomLists?.run {
                IconButton(onClick = editCustomLists) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(id = R.string.edit_lists),
                    )
                }
            }
        },
        modifier = Modifier.testTag(SELECT_LOCATION_CUSTOM_LIST_HEADER_TEST_TAG),
    )
}

@Composable
private fun CustomListFooter(item: RelayListItem.CustomListFooter) {
    ListItemInfo(
        text =
            if (item.hasCustomList) {
                stringResource(R.string.to_add_locations_to_a_list)
            } else {
                stringResource(R.string.to_create_a_custom_list)
            },
    )
}

@Composable
private fun RelayLocationHeader(
    filteredRelaysCount: Int,
    totalRelaysCount: Int,
) {
    ListHeader(
        content = {
            Text(text = stringResource(R.string.all_locations), overflow = TextOverflow.Ellipsis)
        },
        trailingText =
            if (filteredRelaysCount < totalRelaysCount) {
                stringResource(R.string.showing_x_of_x, filteredRelaysCount, totalRelaysCount)
            } else {
                null
            },
    )
}

@Composable
private fun RecentsListHeader() {
    ListHeader(
        content = {
            Text(text = stringResource(id = R.string.recents), overflow = TextOverflow.Ellipsis)
        },
    )
}

@Composable
private fun RecentsListFooter() {
    ListItemInfo(text = stringResource(R.string.no_recent_selection))
}

@Composable
private fun SectionDivider() {
    Spacer(modifier = Modifier.height(Dimens.cellVerticalSpacing))
}
