package net.mullvad.mullvadvpn.lib.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

@Suppress("LongParameterList")
@Composable
fun AnimatedIconButton(
    modifier: Modifier = Modifier,
    defaultIcon: ImageVector,
    secondaryIcon: ImageVector,
    pressEffectDuration: Duration = AnimatedIconButtonDefaults.pressEffectDuration,
    defaultIconTint: Color,
    secondaryIconTint: Color,
    contentDescription: String,
    isToggleButton: Boolean = false,
    onClick: () -> Unit,
) {
    var state by remember { mutableStateOf(ButtonState.IDLE) }
    if (state == ButtonState.PRESSED) {
        LaunchedEffect(Unit) {
            delay(pressEffectDuration)
            state = ButtonState.IDLE
        }
    }

    IconButton(
        modifier = modifier,
        onClick = {
            when (state) {
                ButtonState.IDLE -> {
                    state =
                        if (isToggleButton) ButtonState.TOGGLED
                        else ButtonState.PRESSED
                    onClick()
                }
                ButtonState.TOGGLED -> {
                    state = ButtonState.IDLE
                    onClick()
                }
                ButtonState.PRESSED -> {}
            }
        },
    ) {
        AnimatedContent(targetState = state, label = contentDescription) { targetState ->
            val imageVector: ImageVector
            val tint: Color
            when (targetState) {
                ButtonState.IDLE -> {
                    imageVector = defaultIcon
                    tint = defaultIconTint
                }
                ButtonState.TOGGLED -> {
                    imageVector = secondaryIcon
                    tint = secondaryIconTint
                }
                ButtonState.PRESSED -> {
                    imageVector = secondaryIcon
                    tint = secondaryIconTint
                }
            }

            Icon(imageVector = imageVector, contentDescription = contentDescription, tint = tint)
        }
    }
}

@Suppress("LongParameterList")
@Composable
fun AnimatedIcon(
    modifier: Modifier = Modifier,
    defaultIcon: ImageVector,
    secondaryIcon: ImageVector,
    defaultIconTint: Color,
    secondaryIconTint: Color,
    contentDescription: String,
    state: AnimatedIconState,
) {

    Box(
        modifier = modifier.size(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(targetState = state, label = contentDescription) { targetState ->
            val imageVector: ImageVector
            val tint: Color
            when (targetState) {
                AnimatedIconState.DEFAULT -> {
                    imageVector = defaultIcon
                    tint = defaultIconTint
                }
                AnimatedIconState.SECONDARY -> {
                    imageVector = secondaryIcon
                    tint = secondaryIconTint
                }
            }

            Icon(imageVector = imageVector, contentDescription = contentDescription, tint = tint)
        }
    }
}

enum class ButtonState {
    IDLE,
    TOGGLED,
    PRESSED,
}

enum class AnimatedIconState {
    DEFAULT,
    SECONDARY,
}

object AnimatedIconButtonDefaults {
    val pressEffectDuration: Duration = 1000.milliseconds
}
