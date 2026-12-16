package net.mullvad.mullvadvpn.lib.ui.component.dialog

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.scene.DialogSceneStrategy
import kotlinx.parcelize.Parcelize
import net.mullvad.mullvadvpn.core.NavKey2
import net.mullvad.mullvadvpn.core.NavResult
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.lib.ui.resource.R

@Parcelize
data class DiscardChangesNegativeConfirmNavKey(
    val text: String,
    val confirmButtonText: String,
    val cancelButtonText: String,
) : NavKey2

@Parcelize data object DiscardChangesNavKey : NavKey2

@Parcelize data object DiscardChangesConfirmedNavResult : NavResult

fun EntryProviderScope<NavKey2>.discardChangesEntry(navigator: Navigator) {
    entry<DiscardChangesNavKey>(metadata = DialogSceneStrategy.dialog()) {
        DiscardChanges(
            navigator = navigator,
        )
    }
    entry<DiscardChangesNegativeConfirmNavKey>(metadata = DialogSceneStrategy.dialog()) { navKey ->
        DiscardChangesNegativeConfirm(
            navigator = navigator,
            text = navKey.text,
            confirmButtonText = navKey.confirmButtonText,
            cancelButtonText = navKey.cancelButtonText,
        )
    }
}

@Composable
private fun DiscardChanges(
    navigator: Navigator,
) {
    InfoConfirmationDialog(
        onResult = {
            if (it != null) {
                navigator.goBack(result = DiscardChangesConfirmedNavResult)
            } else {
                navigator.goBack()
            }
        },
        titleType =
            InfoConfirmationDialogTitleType.TitleOnly(
                stringResource(R.string.discard_changes),
            ),
        confirmButtonTitle = stringResource(R.string.discard),
        cancelButtonTitle = stringResource(R.string.cancel),
    )
}

@Composable
private fun DiscardChangesNegativeConfirm(
    navigator: Navigator,
    text: String,
    confirmButtonText: String,
    cancelButtonText: String,
) {
    NoTitleNegativeConfirmationDialog(
        iconTint = MaterialTheme.colorScheme.onSurface,
        text = text,
        confirmationText = confirmButtonText,
        cancelText = cancelButtonText,
        onConfirm = {
            navigator.goBack(result = DiscardChangesConfirmedNavResult)
        },
        onBack = {
            navigator.goBack()
        },
    )
}
