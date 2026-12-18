package net.mullvad.mullvadvpn.feature.onboarding.impl.part2

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.mullvad.mullvadvpn.feature.onboarding.impl.R
import net.mullvad.mullvadvpn.lib.ui.designsystem.Checkbox
import net.mullvad.mullvadvpn.lib.ui.theme.AppTheme
import net.mullvad.mullvadvpn.lib.ui.theme.Dimens
import net.mullvad.mullvadvpn.lib.ui.theme.color.AlphaDisabled
import net.mullvad.mullvadvpn.lib.ui.theme.color.positive
import net.mullvad.mullvadvpn.lib.ui.util.applyIf
import net.mullvad.mullvadvpn.lib.ui.util.applyIfNotNull

@Preview
@Composable
private fun PreviewExpandableCard() {
    AppTheme {
        Column(
            modifier =
                Modifier.background(MaterialTheme.colorScheme.background)
                    .selectableGroup()
                    .padding(Dimens.mediumPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
        ) {
            ExpandableSettingsCard(
                title = "Good privacy,\ngood performance",
                description = "A balance between privacy and performance.",
                badge = "Recommended",
                selected = false,
                onInfoClick = {},
                onClick = {},
            )
            ExpandableSettingsCard(
                title = "Better privacy,\nlower performance",
                description =
                    "Additional privacy measures that negatively impacts power usage, " +
                        "data usage and connection speed.",
                selected = true,
                onInfoClick = {},
                onClick = {},
            )
            ExpandableSettingsCard(
                title = "When needed",
                description = null,
                badge = "Better performance",
                selected = false,
                onInfoClick = {},
                onClick = {},
            )
        }
    }
}

@Preview
@Composable
private fun PreviewOneRowCard() {
    AppTheme {
        Column(
            modifier =
                Modifier.background(MaterialTheme.colorScheme.background)
                    .selectableGroup()
                    .padding(Dimens.mediumPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
        ) {
            OneRowSettingsCard(
                title = "Always",
                badge = "Better privacy",
                selected = true,
                onClick = {},
            )
            OneRowSettingsCard(
                title = "This text is too long for one line",
                badge = "Better privacy",
                selected = true,
                onClick = {},
            )
            OneRowSettingsCard(
                title = "Trackers",
                selected = true,
                isCheckbox = true,
                onInfoClick = {},
                onClick = {},
            )
        }
    }
}

@Preview
@Composable
private fun PreviewSectionNavigationCard() {
    AppTheme {
        Column(
            modifier =
                Modifier.background(MaterialTheme.colorScheme.background)
                    .padding(Dimens.mediumPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.mediumPadding),
        ) {
            SectionNavigationCard(
                title = "Content blockers",
                selection = "Ads, Trackers, Malware, Gambling, Adult content, Social media",
                onClick = {},
            )
        }
    }
}

@Composable
fun ExpandableSettingsCard(
    modifier: Modifier = Modifier,
    title: String,
    description: String? = null,
    badge: String? = null,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onInfoClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(CardCornerRadius)
    val borderColor by
        animateColorAsState(
            targetValue =
                if (selected) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.outline,
        )
    val borderWidth = if (selected) SelectedBorderWidth else Dimens.thinBorderWidth

    Box(
        modifier =
            modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(width = borderWidth, color = borderColor, shape = shape),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .selectable(
                        selected = selected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = onClick,
                    )
                    .padding(Dimens.mediumPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionIndicator(selected = selected, enabled = enabled, isCheckbox = false)

            Spacer(Modifier.width(Dimens.mediumPadding))

            Column(
                modifier =
                    Modifier.weight(1f).applyIfNotNull(onInfoClick) {
                        Modifier.padding(end = DescriptionTextEndPadding)
                    },
            ) {
                if (badge != null) {
                    CardBadge(text = badge)
                    Spacer(Modifier.height(Dimens.smallPadding))
                }

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (description != null) {
                    Spacer(Modifier.height(Dimens.smallPadding))

                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        onInfoClick?.let { onInfo ->
            CardInfoButton(
                modifier = Modifier.align(Alignment.TopEnd).padding(Dimens.tinyPadding),
                contentDescription = stringResource(R.string.info_about, title.replace('\n', ' ')),
                onClick = onInfo,
            )
        }
    }
}

@Composable
fun OneRowSettingsCard(
    modifier: Modifier = Modifier,
    title: String,
    badge: String? = null,
    selected: Boolean,
    enabled: Boolean = true,
    isCheckbox: Boolean = false,
    onClick: () -> Unit,
    onInfoClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(CardCornerRadius)
    val borderColor by
        animateColorAsState(
            targetValue =
                if (selected) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.outline,
        )
    val borderWidth = if (selected) SelectedBorderWidth else Dimens.thinBorderWidth

    Box(
        modifier =
            modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(width = borderWidth, color = borderColor, shape = shape),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .selectable(
                        selected = selected,
                        enabled = enabled,
                        role = if (isCheckbox) Role.Checkbox else Role.RadioButton,
                        onClick = onClick,
                    )
                    .padding(Dimens.mediumPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionIndicator(selected = selected, enabled = enabled, isCheckbox = isCheckbox)

            Spacer(Modifier.width(Dimens.mediumPadding))

            Text(
                modifier = Modifier.weight(1f),
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (badge != null) {
                CardBadge(text = badge)
            }

            if (onInfoClick != null) {
                CardInfoButton(
                    modifier = Modifier.offset(x = 12.dp),
                    contentDescription = stringResource(R.string.info_about, title),
                    onClick = onInfoClick,
                )
            }
        }
    }
}

@Composable
fun SectionNavigationCard(
    modifier: Modifier = Modifier,
    title: String,
    selection: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(CardCornerRadius)
    Box(
        modifier =
            modifier
                .clip(shape)
                .clickable(onClick = onClick)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = Dimens.thinBorderWidth,
                    color = MaterialTheme.colorScheme.outline,
                    shape = shape,
                ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(Dimens.mediumPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Text(
                    text = selection,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                tint = MaterialTheme.colorScheme.onSurface,
                contentDescription = null,
            )
        }
    }
}

@Composable
private fun CardBadge(modifier: Modifier = Modifier, text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .padding(horizontal = Dimens.smallPadding, vertical = Dimens.tinyPadding),
    )
}

@Composable
private fun SelectionIndicator(
    modifier: Modifier = Modifier,
    selected: Boolean,
    enabled: Boolean,
    isCheckbox: Boolean,
) {
    val color by
        animateColorAsState(
            targetValue =
                when {
                    !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = AlphaDisabled)
                    selected -> MaterialTheme.colorScheme.positive
                    else -> MaterialTheme.colorScheme.outline
                },
        )
    val dotSize by
        animateDpAsState(
            targetValue = if (selected) IndicatorDotSize else 0.dp,
        )

    Box(
        modifier =
            modifier.size(IndicatorSize).applyIf(!isCheckbox) {
                border(IndicatorBorderWidth, color, CircleShape)
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isCheckbox) {
            Checkbox(
                enabled = enabled,
                checked = selected,
                onCheckedChange = null,
            )
        } else {
            Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun CardInfoButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    IconButton(modifier = modifier, onClick = onClick) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private val CardCornerRadius = 8.dp
private val SelectedBorderWidth = 2.dp
private val IndicatorSize = 24.dp
private val IndicatorBorderWidth = 2.dp
private val IndicatorDotSize = 12.dp
private val DescriptionTextEndPadding = 36.dp
