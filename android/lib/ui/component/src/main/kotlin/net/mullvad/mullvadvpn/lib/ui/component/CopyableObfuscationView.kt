package net.mullvad.mullvadvpn.lib.ui.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment.Companion.CenterVertically
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.positive

@Preview
@Composable
private fun PreviewCopyableObfuscationView() {
    AppTheme {
        Surface {
            CopyableObfuscationView("1111222233334444", {}, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Preview
@Composable
private fun PreviewCopyAnimatedIconButtonWithLeadingContent() {
    AppTheme {
        Surface {
            CopyAnimatedIconButton(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = Dimens.smallPadding),
                onClick = {},
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = "1234 1234 1234 1234",
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
fun CopyableObfuscationView(
    content: String,
    onCopyClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var obfuscationEnabled by remember { mutableStateOf(true) }

    Row(verticalAlignment = CenterVertically, modifier = modifier) {
        AccountNumberView(
            accountNumber = content,
            obfuscateWithPasswordDots = obfuscationEnabled,
            modifier = Modifier.weight(1f),
        )
        AnimatedIconButton(
            defaultIcon = Icons.Outlined.Visibility,
            secondaryIcon = Icons.Outlined.VisibilityOff,
            defaultIconTint = MaterialTheme.colorScheme.onSurface,
            secondaryIconTint = MaterialTheme.colorScheme.onSurface,
            isToggleButton = true,
            contentDescription =
                if (obfuscationEnabled) stringResource(id = R.string.show_account_number)
                else stringResource(id = R.string.hide_account_number),
            onClick = { obfuscationEnabled = !obfuscationEnabled },
        )

        CopyAnimatedIconButton(onClick = { onCopyClicked(content) })
    }
}

@Composable
fun CopyAnimatedIconButton(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues? = null,
    onClick: () -> Unit,
    leadingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    AnimatedIconButton(
        modifier = modifier,
        defaultIcon = Icons.Rounded.ContentCopy,
        secondaryIcon = Icons.Rounded.Check,
        defaultIconTint = MaterialTheme.colorScheme.onSurface,
        secondaryIconTint = MaterialTheme.colorScheme.positive,
        isToggleButton = false,
        contentDescription = stringResource(id = R.string.copy_account_number),
        contentPadding = contentPadding,
        onClick = onClick,
        leadingContent = leadingContent,
    )
}
