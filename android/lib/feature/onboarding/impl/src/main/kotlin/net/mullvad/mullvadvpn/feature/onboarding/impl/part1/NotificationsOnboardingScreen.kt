package net.mullvad.mullvadvpn.feature.onboarding.impl.part1

import android.Manifest
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.dropUnlessResumed
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.PermissionStatus
import com.google.accompanist.permissions.rememberPermissionState
import dev.zacsweers.metrox.viewmodel.metroViewModel
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.onboarding.api.GoodToKnowStep
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingNavKey
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBodyText
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingBottomBar
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingIllustration
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingInfoIcon
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingScaffold
import net.mullvad.mullvadvpn.feature.onboarding.impl.OnboardingTitleText
import net.mullvad.mullvadvpn.lib.common.util.openAppInfoNotificationSettings
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryButton
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryOutlinedButton
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_ENABLE_NOTIFICATIONS_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_NO_THANKS_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewNotificationsOnboardingScreen() {
    AppTheme {
        NotificationsOnboardingScreen(
            onEnableNotificationsClick = {},
            onNextClick = {},
        )
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun NotificationsOnboarding(navigator: Navigator) {
    val vm: NotificationsOnboardingViewModel = metroViewModel()

    fun goToGoodToKnow() {
        vm.onNotificationStepDismissed()
        navigator.navigate(OnboardingNavKey(GoodToKnowStep.GoodToKnow1), clearBackStack = true)
    }

    var isNotificationDialogDenied by rememberSaveable { mutableStateOf(false) }

    val permissionState =
        notificationPermissionState(
            onGranted = ::goToGoodToKnow,
            onDialogDenied = { isNotificationDialogDenied = true },
        )

    val context = LocalContext.current

    if (permissionState == null || permissionState.status == PermissionStatus.Granted) {
        LaunchedEffect(Unit) { goToGoodToKnow() }
    } else {
        NotificationsOnboardingScreen(
            onEnableNotificationsClick =
                dropUnlessResumed {
                    if (isNotificationDialogDenied) {
                        context.openAppInfoNotificationSettings()
                    } else {
                        permissionState.launchPermissionRequest()
                    }
                },
            onNextClick = dropUnlessResumed { goToGoodToKnow() },
        )
    }
}

@Composable
fun NotificationsOnboardingScreen(
    onEnableNotificationsClick: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OnboardingScaffold(
        modifier = modifier,
        bottomBar = {
            OnboardingBottomBar {
                PrimaryButton(
                    onClick = onEnableNotificationsClick,
                    text = stringResource(id = R.string.enable_notifications),
                    modifier =
                        Modifier.fillMaxWidth()
                            .testTag(ONBOARDING_ENABLE_NOTIFICATIONS_BUTTON_TEST_TAG),
                )
                PrimaryOutlinedButton(
                    onClick = onNextClick,
                    text = AnnotatedString(stringResource(id = R.string.no_thanks)),
                    modifier =
                        Modifier.fillMaxWidth().testTag(ONBOARDING_NO_THANKS_BUTTON_TEST_TAG),
                )
            }
        },
    ) {
        OnboardingInfoIcon()
        OnboardingTitleText(text = stringResource(id = R.string.want_notifications))
        OnboardingIllustration(
            modifier = Modifier.padding(top = Dimens.smallPadding),
            drawableRes = R.drawable.onboarding_notifications,
        )
        OnboardingBodyText(
            text = stringResource(id = R.string.onboarding_notifications_description),
        )
        OnboardingBodyText(
            text = stringResource(id = R.string.onboarding_notifications_no_ads),
        )
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
@Suppress("ReturnCount")
private fun notificationPermissionState(
    onGranted: () -> Unit,
    onDialogDenied: () -> Unit,
): PermissionState? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null

    val activity = LocalActivity.current ?: return null
    val permission = Manifest.permission.POST_NOTIFICATIONS

    return rememberPermissionState(permission = permission) { isGranted ->
        if (!isGranted) {
            val rationaleAfter =
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    permission,
                )

            // If rationaleAfter is false after a request, future requests won't show the dialog.
            if (!rationaleAfter) {
                onDialogDenied()
            }
        } else {
            onGranted()
        }
    }
}
