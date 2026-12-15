package net.mullvad.mullvadvpn.lib.ui.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import net.mullvad.mullvadvpn.lib.ui.designsystem.MullvadCircularProgressIndicatorSmall
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens

@Preview
@Composable
private fun PreviewInformationView() {
    InformationView(content = "test content")
}

@Preview
@Composable
private fun PreviewEmptyInformationView() {
    InformationView(content = "", whenMissing = MissingPolicy.SHOW_SPINNER)
}

@Composable
fun InformationView(
    content: String,
    modifier: Modifier = Modifier,
    whenMissing: MissingPolicy = MissingPolicy.SHOW_VIEW,
    maxLines: Int = Int.MAX_VALUE,
    fontFamily: FontFamily? = null,
) {
    return if (content.isNotEmpty()) {
        AutoResizeText(
            style = MaterialTheme.typography.titleMedium,
            text = content,
            minTextSize = MaterialTheme.typography.bodySmall.fontSize,
            maxTextSize = MaterialTheme.typography.titleMedium.fontSize,
            maxLines = maxLines,
            modifier = modifier.padding(vertical = Dimens.smallPadding),
            fontFamily = fontFamily,
        )
    } else {
        when (whenMissing) {
            MissingPolicy.SHOW_VIEW -> {
                AutoResizeText(
                    style = MaterialTheme.typography.titleMedium,
                    text = content,
                    minTextSize = MaterialTheme.typography.bodySmall.fontSize,
                    maxTextSize = MaterialTheme.typography.titleMedium.fontSize,
                    maxLines = maxLines,
                    modifier = modifier.padding(vertical = Dimens.smallPadding),
                )
            }
            MissingPolicy.HIDE_VIEW -> {}
            MissingPolicy.SHOW_SPINNER -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = modifier.padding(Dimens.smallPadding),
                ) {
                    MullvadCircularProgressIndicatorSmall()
                }
            }
        }
    }
}

enum class MissingPolicy {
    SHOW_VIEW,
    HIDE_VIEW,
    SHOW_SPINNER,
}
