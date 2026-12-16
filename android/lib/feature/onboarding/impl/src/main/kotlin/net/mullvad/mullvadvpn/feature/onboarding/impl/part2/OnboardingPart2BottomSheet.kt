package net.mullvad.mullvadvpn.feature.onboarding.impl.part2

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.dropUnlessResumed
import net.mullvad.mullvadvpn.core.Navigator
import net.mullvad.mullvadvpn.feature.onboarding.api.OnboardingCheckShouldStartPart2NavResult
import net.mullvad.mullvadvpn.lib.ui.component.MullvadModalBottomSheet
import net.mullvad.mullvadvpn.lib.ui.component.annotatedStringResource
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryButton
import net.mullvad.mullvadvpn.lib.ui.designsystem.PrimaryOutlinedButton
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.positive

@Preview
@Composable
private fun PreviewOnboardingPart2BottomSheet() {
    AppTheme {
        Scaffold {
            Column(Modifier.padding(it)) {
                Spacer(Modifier.weight(1f))
                BottomSheetContent(
                    onStartOnboarding = {},
                    onSkipOnboarding = {},
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingPart2BottomSheet(navigator: Navigator) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    MullvadModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = { navigator.goBack() },
    ) {
        BottomSheetContent(
            onStartOnboarding =
                dropUnlessResumed {
                    navigator.goBack(
                        result = OnboardingCheckShouldStartPart2NavResult(startOnboarding = true),
                    )
                },
            onSkipOnboarding =
                dropUnlessResumed {
                    navigator.goBack(
                        result = OnboardingCheckShouldStartPart2NavResult(startOnboarding = false),
                    )
                },
        )
    }
}

@Composable
private fun BottomSheetContent(
    onStartOnboarding: () -> Unit,
    onSkipOnboarding: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.mediumSpacer),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Dimens.largeSpacer))
        val color = MaterialTheme.colorScheme.positive
        Icon(
            modifier =
                Modifier.size(Dimens.dialogIconHeight).drawBehind {
                    drawCircle(
                        color = color,
                        radius = size.minDimension * 0.38f,
                    )
                },
            imageVector = Icons.Rounded.CheckCircle,
            tint = MaterialTheme.colorScheme.onSurface,
            contentDescription = null,
        )
        Spacer(Modifier.height(Dimens.mediumSpacer))
        Text(
            text = stringResource(id = R.string.connected_successfully),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Dimens.mediumSpacer))
        Text(
            text = stringResource(id = R.string.setup_device_settings_headline),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Dimens.largePadding))
        PrimaryButton(
            onClick = onStartOnboarding,
            text = stringResource(R.string.start),
        )
        Spacer(Modifier.height(Dimens.smallSpacer))
        PrimaryOutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = onSkipOnboarding,
            text = annotatedStringResource(R.string.skip),
        )
        Spacer(Modifier.height(Dimens.largeSpacer))
    }
}
