package net.mullvad.mullvadvpn.feature.appicon.impl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.launch
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.appicon.impl.obfuscation.AppObfuscation
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.compose.isTv
import net.mullvad.mullvadvpn.lib.common.compose.showSnackbarImmediately
import net.mullvad.mullvadvpn.lib.common.compose.unlessIsDetail
import net.mullvad.mullvadvpn.lib.ui.component.SPACE_CHAR
import net.mullvad.mullvadvpn.lib.ui.component.ScaffoldWithSmallTopBar
import net.mullvad.mullvadvpn.lib.ui.component.annotatedStringResource
import net.mullvad.mullvadvpn.lib.ui.component.button.NavigateBackIconButton
import net.mullvad.mullvadvpn.lib.ui.component.griditem.AppIconAndTitleGridItem
import net.mullvad.mullvadvpn.lib.ui.component.text.ScreenDescription
import net.mullvad.mullvadvpn.lib.ui.designsystem.ListHeader
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadCircularProgressIndicatorMedium
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.positive

@Preview
@Composable
private fun PreviewAppIconScreen() {
    AppTheme {
        AppIconScreen(
            state =
                Lc.Content(
                    AppIconUiState(
                        availableObfuscations = AppObfuscation.entries,
                        currentAppObfuscation = AppObfuscation.DEFAULT,
                    ),
                ),
            snackbarHostState = SnackbarHostState(),
            onObfuscationSelected = {},
            onBackClick = {},
        )
    }
}

@Composable
fun AppIcon(navigator: Navigator) {
    val viewModel = metroViewModel<AppIconViewModel>()
    val uiState = viewModel.uiState.collectAsStateWithLifecycle().value

    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(uiState.contentOrNull()?.applyingChange) {
        if (uiState.contentOrNull()?.applyingChange == true) {
            launch {
                snackbarHostState.showSnackbarImmediately(
                    message = resources.getString(R.string.applying_changes),
                    duration = SnackbarDuration.Indefinite,
                )
            }
        }
    }

    AppIconScreen(
        state = uiState,
        snackbarHostState = snackbarHostState,
        onObfuscationSelected = viewModel::setAppObfuscation,
        onBackClick = dropUnlessResumed { navigator.goBack() },
    )
}

@Composable
fun AppIconScreen(
    state: Lc<Unit, AppIconUiState>,
    snackbarHostState: SnackbarHostState,
    onObfuscationSelected: (AppObfuscation) -> Unit,
    onBackClick: () -> Unit,
) {
    ScaffoldWithSmallTopBar(
        snackbarHostState = snackbarHostState,
        appBarTitle = stringResource(id = R.string.app_icon),
        navigationIcon = {
            unlessIsDetail { NavigateBackIconButton(onNavigateBack = onBackClick) }
        },
    ) { modifier ->
        val lazyGridState: LazyGridState = rememberLazyGridState()
        LazyVerticalGrid(
            state = lazyGridState,
            modifier = modifier.padding(horizontal = Dimens.sideMarginNew),
            columns = GridCells.Adaptive(GRID_MIN_WIDTH),
        ) {
            when (state) {
                is Lc.Content -> content(state.value, onObfuscationSelected)
                is Lc.Loading -> loading()
            }
        }
    }
}

private fun LazyGridScope.content(
    state: AppIconUiState,
    onObfuscationSelected: (AppObfuscation) -> Unit = {},
) {
    item(span = { GridItemSpan(this.maxLineSpan) }) { Description() }
    item(span = { GridItemSpan(this.maxLineSpan) }) {
        ListHeader(content = { Text(text = stringResource(R.string.icon_and_title)) })
    }
    items(items = state.availableObfuscations, key = { it.className }) { item ->
        Card(
            shape = MaterialTheme.shapes.large,
            onClick = { onObfuscationSelected(item) },
            enabled = !state.applyingChange,
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                ),
            border =
                if (item == state.currentAppObfuscation) {
                    BorderStroke(width = BORDER_WIDTH, color = MaterialTheme.colorScheme.positive)
                } else {
                    null
                },
            modifier = Modifier.padding(all = Dimens.tinyPadding),
        ) {
            AppIconAndTitleGridItem(
                modifier =
                    Modifier.align(Alignment.CenterHorizontally).padding(all = Dimens.smallPadding),
                appTitle = stringResource(item.labelId),
                appIcon =
                    if (isTv()) {
                        item.bannerId
                    } else {
                        item.iconId
                    },
            )
        }
    }
    item(span = { GridItemSpan(this.maxLineSpan) }) {
        Spacer(modifier = Modifier.height(Dimens.cellVerticalSpacing))
    }
}

@Composable
private fun Description() {
    ScreenDescription(
        text =
            buildAnnotatedString {
                appendLine(stringResource(R.string.appearance_description))
                appendLine()
                append(annotatedStringResource(R.string.appearance_description_warning))
                append(SPACE_CHAR)
                append(stringResource(R.string.appearance_description_warning_restart))
            },
        modifier = Modifier.padding(bottom = Dimens.smallPadding),
    )
}

private fun LazyGridScope.loading() {
    item { MullvadCircularProgressIndicatorMedium() }
}

private val GRID_MIN_WIDTH = 110.dp
private val BORDER_WIDTH = 3.dp
