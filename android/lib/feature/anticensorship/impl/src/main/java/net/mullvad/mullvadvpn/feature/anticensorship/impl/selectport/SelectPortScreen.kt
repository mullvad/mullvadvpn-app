package net.mullvad.mullvadvpn.feature.anticensorship.impl.selectport

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.MutableCreationExtras
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import net.mullvad.mullvadvpn.core.LocalResultStore
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.anticensorship.api.CustomPortNavKey
import net.mullvad.mullvadvpn.feature.anticensorship.api.CustomPortNavResult
import net.mullvad.mullvadvpn.feature.anticensorship.api.SelectPortNavKey
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.compose.dropUnlessResumed
import net.mullvad.mullvadvpn.lib.common.compose.itemWithDivider
import net.mullvad.mullvadvpn.lib.common.compose.unlessIsDetail
import net.mullvad.mullvadvpn.lib.model.Constraint
import net.mullvad.mullvadvpn.lib.model.Port
import net.mullvad.mullvadvpn.lib.ui.component.ScaffoldWithSmallTopBar
import net.mullvad.mullvadvpn.lib.ui.component.button.NavigateBackIconButton
import net.mullvad.mullvadvpn.lib.ui.component.drawVerticalScrollbar
import net.mullvad.mullvadvpn.lib.ui.component.listitem.CustomPortListItem
import net.mullvad.mullvadvpn.lib.ui.component.listitem.InfoListItem
import net.mullvad.mullvadvpn.lib.ui.component.listitem.SelectableListItem
import net.mullvad.mullvadvpn.lib.ui.designsystem.Hierarchy
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadCircularProgressIndicatorLarge
import net.mullvad.mullvadvpn.lib.ui.designsystem.Position
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.tag.SELECT_PORT_CUSTOM_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.SELECT_PORT_ITEM_AUTOMATIC_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.SELECT_PORT_ITEM_X_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.AlphaScrollbar

@Preview("Loading|Automatic|80")
@Composable
private fun PreviewSelectPortScreen(
    @PreviewParameter(SelectPortUiStatePreviewParameterProvider::class)
    state: Lc<Unit, SelectPortUiState>,
) {
    AppTheme {
        SelectPortScreen(
            state = state,
            onObfuscationPortSelected = {},
            onBackClick = {},
            navigateToCustomPortDialog = {},
        )
    }
}

@Composable
fun SelectPort(navArgs: SelectPortNavKey, navigator: Navigator) {
    val viewModel =
        assistedMetroViewModel<SelectPortViewModel>(
            extras =
                MutableCreationExtras().apply {
                    set(SelectPortViewModel.SelectPortNavKey, navArgs)
                },
        )
    val stateLc by viewModel.uiState.collectAsStateWithLifecycle()

    LocalResultStore.current.consumeResult<CustomPortNavResult> { result ->
        val port = result.port
        if (port != null) {
            viewModel.onPortSelected(Constraint.Only(port))
        } else {
            viewModel.resetCustomPort()
        }
    }

    SelectPortScreen(
        state = stateLc,
        onObfuscationPortSelected = viewModel::onPortSelected,
        navigateToCustomPortDialog =
            dropUnlessResumed { customPort ->
                val state = stateLc.contentOrNull() ?: return@dropUnlessResumed

                navigator.navigate(
                    CustomPortNavKey(
                        portType = state.portType,
                        allowedPortRanges = state.allowedPortRanges,
                        recommendedPortRanges = state.recommendedPortRanges,
                        customPort = customPort,
                    ),
                )
            },
        onBackClick = dropUnlessResumed { navigator.goBack() },
    )
}

@Composable
fun SelectPortScreen(
    state: Lc<Unit, SelectPortUiState>,
    onObfuscationPortSelected: (Constraint<Port>) -> Unit,
    navigateToCustomPortDialog: (Port?) -> Unit,
    onBackClick: () -> Unit,
) {

    ScaffoldWithSmallTopBar(
        appBarTitle = state.contentOrNull()?.title.orEmpty(),
        navigationIcon = {
            unlessIsDetail { NavigateBackIconButton(onNavigateBack = onBackClick) }
        },
    ) { modifier ->
        val lazyListState: LazyListState = rememberLazyListState()
        LazyColumn(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                modifier
                    .drawVerticalScrollbar(
                        state = lazyListState,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = AlphaScrollbar),
                    )
                    .padding(horizontal = Dimens.sideMarginNew),
            state = lazyListState,
        ) {
            when (state) {
                is Lc.Loading -> loading()
                is Lc.Content ->
                    content(
                        state = state.value,
                        onObfuscationPortSelected = onObfuscationPortSelected,
                        navigateToCustomPortDialog = navigateToCustomPortDialog,
                    )
            }
        }
    }
}

private fun LazyListScope.content(
    state: SelectPortUiState,
    onObfuscationPortSelected: (Constraint<Port>) -> Unit,
    navigateToCustomPortDialog: (Port?) -> Unit,
) {
    itemWithDivider { InfoListItem(position = Position.Top, title = stringResource(R.string.port)) }
    itemWithDivider {
        SelectableListItem(
            hierarchy = Hierarchy.Child1,
            position =
                if (state.customPortEnabled || state.presetPorts.isNotEmpty()) Position.Middle
                else Position.Bottom,
            title = stringResource(id = R.string.automatic),
            isSelected = state.port is Constraint.Any,
            onClick = { onObfuscationPortSelected(Constraint.Any) },
            testTag = SELECT_PORT_ITEM_AUTOMATIC_TEST_TAG,
        )
    }
    state.presetPorts.forEachIndexed { index, port ->
        itemWithDivider {
            @Suppress("ImplicitDefaultLocale")
            SelectableListItem(
                hierarchy = Hierarchy.Child1,
                position =
                    if (state.customPortEnabled || index != state.presetPorts.lastIndex)
                        Position.Middle
                    else Position.Bottom,
                title = port.toString(),
                isSelected = state.port.getOrNull() == port,
                onClick = { onObfuscationPortSelected(Constraint.Only(port)) },
                testTag = SELECT_PORT_ITEM_X_TEST_TAG.format(port.value),
            )
        }
    }
    if (state.customPortEnabled) {
        itemWithDivider {
            CustomPortListItem(
                hierarchy = Hierarchy.Child1,
                position = Position.Bottom,
                title = stringResource(id = R.string.wireguard_custom_port_title),
                isSelected = state.isCustom,
                port = state.customPort,
                onMainCellClicked = {
                    if (state.customPort != null) {
                        onObfuscationPortSelected(Constraint.Only(state.customPort))
                    } else {
                        navigateToCustomPortDialog(null)
                    }
                },
                onPortCellClicked = { navigateToCustomPortDialog(state.customPort) },
                mainTestTag = SELECT_PORT_CUSTOM_TEST_TAG,
            )
        }
    }
}

private fun LazyListScope.loading() {
    item { MullvadCircularProgressIndicatorLarge() }
}
