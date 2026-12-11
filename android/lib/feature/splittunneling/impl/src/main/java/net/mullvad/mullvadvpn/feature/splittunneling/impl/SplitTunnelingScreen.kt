package net.mullvad.mullvadvpn.feature.splittunneling.impl

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.MutableCreationExtras
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.splittunneling.api.SearchSplitTunnelingNavKey
import net.mullvad.mullvadvpn.feature.splittunneling.impl.extensions.hasValidSize
import net.mullvad.mullvadvpn.feature.splittunneling.impl.extensions.isBelowMaxByteSize
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.compose.unlessIsDetail
import net.mullvad.mullvadvpn.lib.common.util.openAppDetailsSettings
import net.mullvad.mullvadvpn.lib.model.FeatureIndicator
import net.mullvad.mullvadvpn.lib.model.PackageName
import net.mullvad.mullvadvpn.lib.ui.component.ScaffoldWithSmallTopBar
import net.mullvad.mullvadvpn.lib.ui.component.button.NavigateBackIconButton
import net.mullvad.mullvadvpn.lib.ui.component.button.NavigateCloseIconButton
import net.mullvad.mullvadvpn.lib.ui.component.button.SearchButton
import net.mullvad.mullvadvpn.lib.ui.component.drawVerticalScrollbar
import net.mullvad.mullvadvpn.lib.ui.component.listitem.IconState
import net.mullvad.mullvadvpn.lib.ui.component.listitem.SplitTunnelingListItem
import net.mullvad.mullvadvpn.lib.ui.component.listitem.SwitchListItem
import net.mullvad.mullvadvpn.lib.ui.component.text.ScreenDescription
import net.mullvad.mullvadvpn.lib.ui.designsystem.ListHeader
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadCircularProgressIndicatorLarge
import net.mullvad.mullvadvpn.lib.ui.designsystem.Position
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.AlphaDisabled
import net.mullvad.mullvadvpn.lib.ui.theme.color.AlphaScrollbar
import net.mullvad.mullvadvpn.lib.ui.theme.color.AlphaVisible
import net.mullvad.mullvadvpn.lib.ui.util.visible

@Preview("ShowAppList|Loading")
@Composable
private fun PreviewSplitTunnelingScreen(
    @PreviewParameter(SplitTunnelingUiStatePreviewParameterProvider::class)
    state: Lc<Loading, SplitTunnelingUiState>,
) {
    AppTheme {
        SplitTunnelingScreen(
            state = state,
            onEnableSplitTunneling = {},
            onShowSystemAppsClick = {},
            onExcludeAppClick = {},
            onIncludeAppClick = {},
            onBackClick = {},
            navigateToSearch = {},
            onResolveIcon = { null },
            onClickSystemSettings = {},
        )
    }
}

@Composable
fun SharedTransitionScope.SplitTunneling(
    isModal: Boolean,
    navigator: Navigator,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val viewModel =
        assistedMetroViewModel<SplitTunnelingViewModel>(
            extras =
                MutableCreationExtras().apply {
                    set(SplitTunnelingViewModel.IsModalKey, isModal)
                },
        )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val packageManager = remember(context) { context.packageManager }

    SplitTunnelingScreen(
        state = state,
        modifier =
            Modifier.sharedBounds(
                rememberSharedContentState(key = FeatureIndicator.SPLIT_TUNNELING),
                animatedVisibilityScope = animatedVisibilityScope,
            ),
        onEnableSplitTunneling = viewModel::onEnableSplitTunneling,
        onShowSystemAppsClick = viewModel::onShowSystemAppsClick,
        onExcludeAppClick = viewModel::onExcludeAppClick,
        onIncludeAppClick = viewModel::onIncludeAppClick,
        onBackClick = dropUnlessResumed { navigator.goBack() },
        navigateToSearch = dropUnlessResumed { navigator.navigate(SearchSplitTunnelingNavKey) },
        onClickSystemSettings = dropUnlessResumed { context.openAppDetailsSettings() },
        onResolveIcon = { packageName -> packageManager.getApplicationIconOrNull(packageName) },
    )
}

@Composable
fun SplitTunnelingScreen(
    state: Lc<Loading, SplitTunnelingUiState>,
    onEnableSplitTunneling: (Boolean) -> Unit,
    onShowSystemAppsClick: (show: Boolean) -> Unit,
    onExcludeAppClick: (packageName: PackageName) -> Unit,
    onIncludeAppClick: (packageName: PackageName) -> Unit,
    onBackClick: () -> Unit,
    onResolveIcon: (PackageName) -> Drawable?,
    navigateToSearch: () -> Unit,
    onClickSystemSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current

    ScaffoldWithSmallTopBar(
        modifier = modifier.fillMaxSize(),
        appBarTitle = stringResource(id = R.string.split_tunneling),
        navigationIcon = {
            if (state.isModal()) {
                NavigateCloseIconButton(onNavigateClose = onBackClick)
            } else {
                unlessIsDetail { NavigateBackIconButton(onNavigateBack = onBackClick) }
            }
        },
        actions = { SearchButton(onClick = navigateToSearch, enabled = state.searchEnabled()) },
    ) { contentModifier ->
        val lazyListState = rememberLazyListState()
        LazyColumn(
            modifier =
                contentModifier
                    .drawVerticalScrollbar(
                        state = lazyListState,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = AlphaScrollbar),
                    )
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = Dimens.sideMarginNew),
            horizontalAlignment = Alignment.CenterHorizontally,
            state = lazyListState,
        ) {
            description()
            when (state) {
                is Lc.Loading -> {
                    spacer()
                    loading()
                }

                is Lc.Content -> {
                    enabledToggle(
                        enabled = state.value.enabled,
                        onEnableSplitTunneling = onEnableSplitTunneling,
                    )
                    item { HorizontalDivider(color = Color.Transparent) }
                    systemAppsToggle(
                        showSystemApps = state.value.showSystemApps,
                        onShowSystemAppsClick = onShowSystemAppsClick,
                        enabled = state.value.enabled,
                    )
                    if (state.value.hasApps) {
                        appList(
                            state = state.value,
                            focusManager = focusManager,
                            onExcludeAppClick = onExcludeAppClick,
                            onIncludeAppClick = onIncludeAppClick,
                            onResolveIcon = onResolveIcon,
                        )
                    } else {
                        headerItem(
                            key = SplitTunnelingContentKey.INCLUDED_APPLICATIONS,
                            textId = R.string.all_applications,
                            enabled = true,
                        )
                        empty(onClick = onClickSystemSettings)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.enabledToggle(
    enabled: Boolean,
    onEnableSplitTunneling: (Boolean) -> Unit,
) {
    item {
        SwitchListItem(
            title = stringResource(id = R.string.enable),
            isToggled = enabled,
            onCellClicked = onEnableSplitTunneling,
            position = Position.Top,
        )
    }
}

private fun LazyListScope.description() {
    item(key = CommonContentKey.DESCRIPTION, contentType = ContentType.DESCRIPTION) {
        ScreenDescription(
            text =
                buildString {
                    appendLine(stringResource(id = R.string.split_tunneling_description))
                    append(stringResource(id = R.string.split_tunneling_description_warning))
                },
            modifier = Modifier.padding(bottom = Dimens.mediumPadding),
        )
    }
}

private fun LazyListScope.loading() {
    item(key = CommonContentKey.PROGRESS, contentType = ContentType.PROGRESS) {
        MullvadCircularProgressIndicatorLarge()
    }
}

private fun LazyListScope.empty(onClick: () -> Unit) {
    item(key = CommonContentKey.EMPTY, contentType = ContentType.EMPTY) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = EMPTY_ITEM_MIN_HEIGHT)
                    .clickable(onClick = onClick),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.info),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(Dimens.smallPadding))
            Text(
                text =
                    buildAnnotatedString {
                        appendLine(stringResource(R.string.split_tunneling_empty_first_paragraph))
                        withStyle(
                            style =
                                SpanStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textDecoration = TextDecoration.Underline,
                                ),
                        ) {
                            append(stringResource(R.string.split_tunneling_empty_second_paragraph))
                        }
                    },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun LazyListScope.appList(
    state: SplitTunnelingUiState,
    focusManager: FocusManager,
    onExcludeAppClick: (packageName: PackageName) -> Unit,
    onIncludeAppClick: (packageName: PackageName) -> Unit,
    onResolveIcon: (PackageName) -> Drawable?,
) {
    if (state.excludedApps.isNotEmpty()) {
        excludedAppsHeaderItem(
            key = SplitTunnelingContentKey.EXCLUDED_APPLICATIONS,
            textId = R.string.exclude_applications,
            enabled = state.enabled,
            excludedAppsCount = state.excludedApps.size,
            includedAppsCount = state.includedApps.size,
        )
        appItems(
            apps = state.excludedApps,
            focusManager = focusManager,
            onAppClick = onIncludeAppClick,
            onResolveIcon = onResolveIcon,
            enabled = state.enabled,
            excluded = true,
        )
    }
    spacer()
    headerItem(
        key = SplitTunnelingContentKey.INCLUDED_APPLICATIONS,
        textId = R.string.all_applications,
        enabled = state.enabled,
    )
    appItems(
        apps = state.includedApps,
        focusManager = focusManager,
        onAppClick = onExcludeAppClick,
        onResolveIcon = onResolveIcon,
        enabled = state.enabled,
        excluded = false,
    )
    spacer()
}

@Suppress("LongParameterList")
internal fun LazyListScope.appItems(
    apps: List<AppItem>,
    focusManager: FocusManager,
    onAppClick: (PackageName) -> Unit,
    onResolveIcon: (PackageName) -> Drawable?,
    enabled: Boolean,
    excluded: Boolean,
) {
    itemsIndexedWithDivider(
        items = apps,
        key = { _, listItem -> listItem.packageName.value },
        contentType = { _, _ -> ContentType.ITEM },
    ) { index, listItem ->
        val packageName = listItem.packageName
        var icon by retain(packageName) { mutableStateOf<IconState>(IconState.Loading) }
        LaunchedEffect(packageName) {
            @Suppress("InjectDispatcher")
            launch(Dispatchers.IO) {
                val drawable = onResolveIcon(packageName)
                icon =
                    if (
                        drawable != null && drawable.isBelowMaxByteSize() && drawable.hasValidSize()
                    ) {
                        IconState.Icon(drawable = drawable)
                    } else {
                        IconState.NoIcon
                    }
            }
        }
        SplitTunnelingListItem(
            title = AnnotatedString(listItem.appName),
            iconState = icon,
            isSelected = excluded,
            isEnabled = enabled,
            modifier = Modifier.animateItem(),
            position =
                when (index) {
                    0 if apps.size == 1 -> Position.Single
                    0 -> Position.Top
                    apps.lastIndex -> Position.Bottom
                    else -> Position.Middle
                },
            backgroundAlpha =
                if (enabled) {
                    AlphaVisible
                } else {
                    AlphaDisabled
                },
        ) {
            // Move focus down unless the clicked item was the last in this
            // section.
            if (index < apps.size - 1) {
                focusManager.moveFocus(FocusDirection.Down)
            } else {
                focusManager.moveFocus(FocusDirection.Up)
            }

            onAppClick(listItem.packageName)
        }
    }
}

internal fun LazyListScope.headerItem(key: String, textId: Int, enabled: Boolean) {
    itemWithDivider(key = key, contentType = ContentType.HEADER) {
        ListHeader(
            modifier = Modifier.animateItem().visible(enabled),
            text = stringResource(id = textId),
        )
    }
}

internal fun LazyListScope.excludedAppsHeaderItem(
    key: String,
    textId: Int,
    enabled: Boolean,
    excludedAppsCount: Int,
    includedAppsCount: Int,
) {
    itemWithDivider(key = key, contentType = ContentType.HEADER) {
        ListHeader(
            modifier = Modifier.animateItem().visible(enabled),
            text = stringResource(id = textId),
            trailingText =
                stringResource(
                    R.string.x_out_of_y,
                    excludedAppsCount,
                    excludedAppsCount + includedAppsCount,
                ),
        )
    }
}

internal fun LazyListScope.systemAppsToggle(
    showSystemApps: Boolean,
    onShowSystemAppsClick: (show: Boolean) -> Unit,
    enabled: Boolean,
) {
    itemWithDivider(
        key = SplitTunnelingContentKey.SHOW_SYSTEM_APPLICATIONS,
        contentType = ContentType.OTHER_ITEM,
    ) {
        SwitchListItem(
            title = stringResource(id = R.string.show_system_apps),
            isToggled = showSystemApps,
            onCellClicked = { newValue -> onShowSystemAppsClick(newValue) },
            isEnabled = enabled,
            modifier = Modifier.animateItem(),
            backgroundAlpha =
                if (enabled) {
                    AlphaVisible
                } else {
                    AlphaDisabled
                },
            position = Position.Bottom,
        )
    }
}

private fun LazyListScope.spacer() {
    item(contentType = ContentType.SPACER) {
        Spacer(
            modifier = Modifier.animateItem().height(Dimens.cellVerticalSpacing),
        )
    }
}

private fun Lc<Loading, SplitTunnelingUiState>.isModal(): Boolean =
    when (this) {
        is Lc.Loading -> value.isModal
        is Lc.Content -> value.isModal
    }

private fun Lc<Loading, SplitTunnelingUiState>.searchEnabled(): Boolean =
    when (this) {
        is Lc.Loading -> false
        is Lc.Content -> value.enabled && value.hasApps
    }

fun PackageManager.getApplicationIconOrNull(packageName: PackageName): Drawable? =
    try {
        getApplicationIcon(packageName.value)
    } catch (_: PackageManager.NameNotFoundException) {
        // Name not found is thrown if the application is not installed
        null
    } catch (_: IllegalArgumentException) {
        // IllegalArgumentException is thrown if the application has an invalid icon
        null
    } catch (_: OutOfMemoryError) {
        // OutOfMemoryError is thrown if the icon is too large
        null
    }

object CommonContentKey {
    const val DESCRIPTION = "description"
    const val PROGRESS = "progress"
    const val EMPTY = "empty"
}

private inline fun <T> LazyListScope.itemsIndexedWithDivider(
    items: List<T>,
    noinline key: ((index: Int, item: T) -> Any)? = null,
    crossinline contentType: (index: Int, item: T) -> Any? = { _, _ -> null },
    crossinline itemContent: @Composable LazyItemScope.(index: Int, item: T) -> Unit,
) =
    itemsIndexed(items = items, key = key, contentType = contentType) { index, item ->
        itemContent(index, item)
        HorizontalDivider(color = Color.Transparent)
    }

private inline fun LazyListScope.itemWithDivider(
    key: Any? = null,
    contentType: Any? = null,
    crossinline itemContent: @Composable LazyItemScope.() -> Unit,
) =
    item(key = key, contentType = contentType) {
        itemContent()
        HorizontalDivider(color = Color.Transparent)
    }

internal object SplitTunnelingContentKey {
    const val EXCLUDED_APPLICATIONS = "excluded"
    const val SHOW_SYSTEM_APPLICATIONS = "show_system"
    const val INCLUDED_APPLICATIONS = "included"
}

private val EMPTY_ITEM_MIN_HEIGHT = 48.dp
