package net.mullvad.mullvadvpn.app.debugmenu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ToggleOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.mullvad.mullvadvpn.app.debugmenu.ToggleableOption.VoucherAlwaysSucceeds
import net.mullvad.mullvadvpn.lib.common.compose.CollectSideEffectWithLifecycle
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadListItem
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadSwitch
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import org.koin.androidx.compose.koinViewModel

@Preview
@Composable
private fun PreviewDebugDialog() {
    DebugDialogContent(
        onDismiss = {},
        tryTogglePref = {},
        state =
            DebugDialogUiState(
                prefs =
                    listOf(
                        DataStorePref(
                            name = "getAccountExpiryUnixTimeSeconds",
                            displayName = "account_expiry_unix_time_seconds",
                            value = 1811402610,
                        ),
                    ),
                options = Options(),
            ),
        updateOption = { _, _ -> },
    )
}

@Composable
fun DebugDialog(onDismiss: () -> Unit) {
    val vm = koinViewModel<DebugDialogViewModel>()
    val state by vm.uiState.collectAsStateWithLifecycle()

    state.pickerRequest?.let { request ->
        StringPickerDialog(
            initialSelection = request.initialSelection,
            items = request.items,
            onItemSelected = request::select,
            onDismissRequest = request::dismiss,
        )
    }

    CollectSideEffectWithLifecycle(vm.uiSideEffect) { sideEffect ->
        when (sideEffect) {
            is DebugDialogViewModel.UiSideEffect.SupplyTextInput -> {}
            is DebugDialogViewModel.UiSideEffect.SupplyLongInput -> {}
            is DebugDialogViewModel.UiSideEffect.SupplyIntInput -> {}
        }
    }

    DebugDialogContent(
        state = state,
        onDismiss = onDismiss,
        tryTogglePref = vm::onOptionClick,
        updateOption = vm::updateToggleableOption,
    )
}

@Composable
internal fun DebugDialogContent(
    state: DebugDialogUiState,
    onDismiss: () -> Unit,
    tryTogglePref: (DataStorePref) -> Unit,
    updateOption: (ToggleableOption, Boolean) -> Unit,
) {
    AppTheme {
        val navItems = navItems()
        var selectedIndex by rememberSaveable { mutableIntStateOf(0) }

        Scaffold(
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)),
            topBar = {
                TopAppBar(
                    title = { Text("\uD83E\uDEB2 Debug Menu ") },
                    actions = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "close",
                            )
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    navItems.forEachIndexed { index, item ->
                        val isSelected = selectedIndex == index
                        NavigationBarItem(
                            selected = isSelected,
                            onClick = { selectedIndex = index },
                            icon = {
                                Icon(
                                    imageVector =
                                        if (isSelected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label,
                                )
                            },
                            label = { Text(item.label) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Surface(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                when (navItems[selectedIndex].page) {
                    Page.Settings -> SettingsPage(state = state, tryToggleOption = tryTogglePref)
                    Page.Other -> OtherPage(options = state.options, updateOption = updateOption)
                }
            }
        }
    }
}

private data class NavItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val page: Page,
)

private enum class Page {
    Settings,
    Other,
}

@Composable
private fun navItems(): List<NavItem> =
    listOf(
        NavItem(
            label = "Settings",
            selectedIcon = Icons.Filled.Settings,
            unselectedIcon = Icons.Outlined.Settings,
            page = Page.Settings,
        ),
        NavItem(
            label = "Other",
            selectedIcon = Icons.Filled.ToggleOn,
            unselectedIcon = Icons.Outlined.ToggleOn,
            page = Page.Other,
        ),
    )

@Composable
private fun SettingsPage(state: DebugDialogUiState, tryToggleOption: (DataStorePref) -> Unit) {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 16.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.prefs.forEach { option ->
            PrefListItem(
                option = option,
                onClick = { tryToggleOption(option) },
            )
        }
    }
}

@Composable
private fun PrefListItem(option: DataStorePref, onClick: () -> Unit) {
    MullvadListItem(
        onClick = onClick,
    ) {
        Column {
            Text(
                option.displayName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(option.value?.toString() ?: "null")
        }
    }
}

@Composable
private fun OtherPage(options: Options, updateOption: (ToggleableOption, value: Boolean) -> Unit) {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 16.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Voucher always succeeds")
        MullvadSwitch(
            checked = options[VoucherAlwaysSucceeds] == true,
            onCheckedChange = { on -> updateOption(VoucherAlwaysSucceeds, on) },
        )
    }
}

@Composable
fun StringPickerDialog(
    items: List<String>,
    onItemSelected: (String) -> Unit,
    onDismissRequest: () -> Unit,
    title: String = "Select an option",
    initialSelection: String? = null,
    dismissButtonText: String = "Cancel",
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = title)
        },
        text = {
            if (items.isEmpty()) {
                Text(
                    text = "No options available.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).selectableGroup(),
                ) {
                    items(items) { item ->
                        val isSelected = item == initialSelection
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .selectable(
                                        selected = isSelected,
                                        onClick = {
                                            onItemSelected(item)
                                            onDismissRequest()
                                        },
                                        role = Role.RadioButton,
                                    )
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null, // Handled by the Row for better accessibility
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(dismissButtonText)
            }
        },
    )
}
