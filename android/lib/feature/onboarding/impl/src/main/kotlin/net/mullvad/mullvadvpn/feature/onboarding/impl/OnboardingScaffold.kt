package net.mullvad.mullvadvpn.feature.onboarding.impl

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import net.mullvad.mullvadvpn.lib.ui.component.ScaffoldWithSmallTopBar
import net.mullvad.mullvadvpn.lib.ui.component.button.NavigateBackIconButton
import net.mullvad.mullvadvpn.lib.ui.component.button.NavigateCloseIconButton
import net.mullvad.mullvadvpn.lib.ui.resource.R
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_SCREEN_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.tag.ONBOARDING_SKIP_BUTTON_TEST_TAG
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.util.applyIf
import net.mullvad.mullvadvpn.lib.ui.util.applyIfNotNull

@Composable
fun OnboardingScaffold(
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(Dimens.verticalSpace),
    backIcon: BackIconType = BackIconType.Arrow,
    onBackClick: (() -> Unit)? = null,
    onSkipClick: (() -> Unit)? = null,
    scrollEnabled: Boolean = true,
    topMargin: Dp? = Dimens.screenTopMargin,
    sideMargin: Dp? = Dimens.sideMarginNew,
    bottomBar: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ScaffoldWithSmallTopBar(
        snackbarHostState = snackbarHostState,
        appBarTitle = "",
        modifier = modifier.testTag(ONBOARDING_SCREEN_TEST_TAG),
        navigationIcon = {
            if (onBackClick != null) {
                when (backIcon) {
                    BackIconType.Arrow -> NavigateBackIconButton(onNavigateBack = onBackClick)
                    BackIconType.Cross -> NavigateCloseIconButton(onNavigateClose = onBackClick)
                }
            }
        },
        actions = {
            if (onSkipClick != null) {
                TextButton(
                    onClick = onSkipClick,
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier = Modifier.testTag(ONBOARDING_SKIP_BUTTON_TEST_TAG),
                ) {
                    Text(text = stringResource(id = R.string.skip))
                }
            }
        },
        bottomBar = bottomBar,
    ) { scaffoldModifier ->
        Column(
            modifier =
                scaffoldModifier
                    .fillMaxSize()
                    .applyIf(scrollEnabled) { verticalScroll(rememberScrollState()) }
                    .applyIfNotNull(sideMargin) {
                        padding(horizontal = it)
                    },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = verticalArrangement,
        ) {
            if (topMargin != null) Spacer(Modifier.height(topMargin))
            content()
        }
    }
}

@Composable
fun OnboardingBottomBar(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                    ),
                )
                .padding(
                    horizontal = Dimens.sideMarginNew,
                    vertical = Dimens.screenBottomMarginNew,
                ),
        verticalArrangement = Arrangement.spacedBy(Dimens.buttonSpacing),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

@Composable
fun OnboardingInfoIcon() {
    Icon(
        imageVector = Icons.Rounded.Info,
        contentDescription = null,
        modifier = Modifier.size(Dimens.dialogIconHeight),
    )
}

@Composable
fun OnboardingTitleText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

@Composable
fun ColumnScope.OnboardingBodyText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.align(Alignment.Start).then(modifier),
    )
}

@Composable
fun OnboardingIllustration(modifier: Modifier = Modifier, @DrawableRes drawableRes: Int) {
    Image(
        contentScale = ContentScale.FillWidth,
        modifier = modifier.widthIn(max = Dimens.settingsDetailsImageMaxWidth).fillMaxWidth(),
        painter = painterResource(drawableRes),
        contentDescription = null,
    )
}
