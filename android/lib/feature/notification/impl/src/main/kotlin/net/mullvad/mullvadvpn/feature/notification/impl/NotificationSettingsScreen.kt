package net.mullvad.mullvadvpn.feature.notification.impl

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.lib.common.Lc
import net.mullvad.mullvadvpn.lib.common.compose.CollectSideEffectWithLifecycle
import net.mullvad.mullvadvpn.lib.common.compose.isTv
import net.mullvad.mullvadvpn.lib.common.compose.unlessIsDetail
import net.mullvad.mullvadvpn.lib.common.util.openAppInfoNotificationSettings
import net.mullvad.mullvadvpn.lib.ui.component.ScaffoldWithSmallTopBar
import net.mullvad.mullvadvpn.lib.ui.component.button.NavigateBackIconButton
import net.mullvad.mullvadvpn.lib.ui.component.drawVerticalScrollbar
import net.mullvad.mullvadvpn.lib.ui.component.listitem.SwitchListItem
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadCircularProgressIndicatorLarge
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryButton
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.AlphaScrollbar

@Preview("Loading|Normal")
@Composable
private fun PreviewNotificationSettingsScreen(
    @PreviewParameter(NotificationSettingsUiStatePreviewParameterProvider::class)
    state: Lc<Unit, NotificationSettingsUiState>,
) {
    AppTheme {
        NotificationSettingsScreen(
            state = state,
            onBackClick = {},
            onToggleLocationInNotifications = {},
            onOpenSystemNotificationsSettings = {},
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NotificationSettings(navigator: Navigator) {
    val vm = metroViewModel<NotificationSettingsViewModel>()
    val state by vm.uiState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    CollectSideEffectWithLifecycle(vm.uiSideEffect) {
        when (it) {
            NotificationSettingsSideEffect.OpenSystemNotificationsSettings -> {
                context.openAppInfoNotificationSettings()
            }
        }
    }

    NotificationSettingsScreen(
        state = state,
        onBackClick = { navigator.goBack() },
        onToggleLocationInNotifications = vm::onToggleLocationInNotifications,
        onOpenSystemNotificationsSettings = vm::openSystemNotificationsSettings,
    )
}

@Composable
fun NotificationSettingsScreen(
    state: Lc<Unit, NotificationSettingsUiState>,
    onBackClick: () -> Unit,
    onToggleLocationInNotifications: (Boolean) -> Unit,
    onOpenSystemNotificationsSettings: () -> Unit,
) {
    ScaffoldWithSmallTopBar(
        appBarTitle = stringResource(id = R.string.settings_notifications),
        navigationIcon = {
            unlessIsDetail { NavigateBackIconButton(onNavigateBack = onBackClick) }
        },
        bottomBar = {
            if (!isTv()) {
                PrimaryButton(
                    modifier =
                        Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                                ),
                            )
                            .padding(
                                horizontal = Dimens.sideMarginNew,
                                vertical = Dimens.screenBottomMargin,
                            ),
                    text = stringResource(R.string.notification_settings),
                    onClick = onOpenSystemNotificationsSettings,
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            contentDescription = null,
                        )
                    },
                )
            }
        },
    ) { modifier ->
        val scrollState = rememberScrollState()
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                modifier
                    .drawVerticalScrollbar(
                        state = scrollState,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = AlphaScrollbar),
                    )
                    .verticalScroll(state = scrollState)
                    .padding(horizontal = Dimens.sideMarginNew),
        ) {
            when (state) {
                is Lc.Loading -> Loading()
                is Lc.Content -> {
                    NotificationSettingsContent(
                        state = state.value,
                        onToggleLocationInNotifications = onToggleLocationInNotifications,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationSettingsContent(
    state: NotificationSettingsUiState,
    onToggleLocationInNotifications: (Boolean) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        SwitchListItem(
            title = stringResource(R.string.enable_location_in_notification),
            isToggled = state.locationInNotificationEnabled,
            onCellClicked = onToggleLocationInNotifications,
        )
    }
}

@Composable
private fun Loading() {
    MullvadCircularProgressIndicatorLarge()
}
