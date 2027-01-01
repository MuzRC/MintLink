package com.muzrc.mintlink.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.muzrc.mintlink.R
import com.muzrc.mintlink.ui.theme.MintLinkColors

/**
 * Komponen Wajib #1: TonalDarkCard
 * Kad gelap bertona dengan gradasi & sempadan bercahaya halus mengikut warna status.
 */
@Composable
fun TonalDarkCard(
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    cornerRadius: Dp = 16.dp,
    contentPadding: PaddingValues = PaddingValues(15.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = if (accentColor != null) {
        MintLinkColors.activeCardBackground(accentColor)
    } else {
        MintLinkColors.passiveCardBackground()
    }
    val borderBrush = if (accentColor != null) {
        MintLinkColors.activeCardBorder(accentColor)
    } else {
        Brush.linearGradient(listOf(MintLinkColors.Outline, MintLinkColors.Outline))
    }

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(clickableModifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Komponen Wajib #2: StatusPillBadge
 * Lencana kapsul pendek (1-2 patah perkataan) dengan pilihan titik berdenyut langsung.
 */
@Composable
fun StatusPillBadge(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    pulsing: Boolean = false
) {
    val pulseAlpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "status_pulse")
        val animated by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        )
        animated
    } else {
        1f
    }

    val pillShape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(pillShape)
            .background(accentColor.copy(alpha = 0.16f))
            .border(1.dp, accentColor.copy(alpha = 0.38f), pillShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (pulsing) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }
        Text(
            text = text,
            color = accentColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Komponen Wajib #3: SegmentedPillRow
 * Pemilih kapsul sebaris untuk penapis pantas, mod sambungan, atau bahasa.
 */
@Composable
fun SegmentedPillRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MintLinkColors.AccentPrimary
) {
    val containerShape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(MintLinkColors.Surface)
            .border(1.dp, MintLinkColors.Outline, containerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) accentColor.copy(alpha = 0.20f) else Color.Transparent,
                animationSpec = tween(220),
                label = "seg_bg"
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) accentColor.copy(alpha = 0.55f) else Color.Transparent,
                animationSpec = tween(220),
                label = "seg_border"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) accentColor else MintLinkColors.TextSecondary,
                animationSpec = tween(220),
                label = "seg_text"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bgColor)
                    .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                    .clickable { onSelect(index) }
                    .padding(vertical = 9.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = textColor,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Komponen Wajib #4: GradientActionButton
 * Butang tindakan utama bergradasi Cyan -> Neon Green dengan teks hitam pekat 1 baris.
 */
@Composable
fun GradientActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    danger: Boolean = false
) {
    val shape = RoundedCornerShape(14.dp)
    val activeBrush = if (danger) {
        Brush.horizontalGradient(
            listOf(MintLinkColors.SemanticDanger, MintLinkColors.SemanticDanger.copy(alpha = 0.85f))
        )
    } else {
        MintLinkColors.primaryActionGradient()
    }
    val disabledBrush = Brush.horizontalGradient(
        listOf(MintLinkColors.SurfaceVariant, MintLinkColors.SurfaceVariant)
    )
    val contentColor = when {
        !enabled -> MintLinkColors.TextSecondary
        danger -> MintLinkColors.TextPrimary
        else -> MintLinkColors.OnAccentDark
    }

    Box(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(if (enabled) activeBrush else disabledBrush)
            .border(
                width = if (enabled) 0.dp else 1.dp,
                color = if (enabled) Color.Transparent else MintLinkColors.Outline,
                shape = shape
            )
            .clickable(enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.2.dp,
                color = contentColor
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = text,
                    color = contentColor,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Butang sekunder gelap bertona untuk tindakan sokongan (Imbas QR, Salin, Padam).
 */
@Composable
fun TonalOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MintLinkColors.AccentPrimary,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val shape = RoundedCornerShape(14.dp)
    val effectiveAccent = if (enabled) accentColor else MintLinkColors.TextSecondary
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(if (enabled) accentColor.copy(alpha = 0.10f) else MintLinkColors.Surface)
            .border(
                BorderStroke(1.dp, if (enabled) accentColor.copy(alpha = 0.42f) else MintLinkColors.Outline),
                shape
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = effectiveAccent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Text(
                text = text,
                color = effectiveAccent,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Komponen Wajib #5: MinimalSwitchRow
 * Baris tetapan hidup/mati dengan tajuk tegas, subteks maksimum 1 baris, dan suis SemanticSuccess.
 */
@Composable
fun MinimalSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    helpTitle: String? = null,
    helpBody: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    color = if (enabled) MintLinkColors.TextPrimary else MintLinkColors.TextSecondary,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!helpTitle.isNullOrBlank() && !helpBody.isNullOrBlank()) {
                    InfoHelpIconButton(title = helpTitle, description = helpBody)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = MintLinkColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MintLinkColors.OnAccentDark,
                checkedTrackColor = MintLinkColors.SemanticSuccess,
                checkedBorderColor = MintLinkColors.SemanticSuccess,
                uncheckedThumbColor = MintLinkColors.TextSecondary,
                uncheckedTrackColor = MintLinkColors.SurfaceVariant,
                uncheckedBorderColor = MintLinkColors.Outline
            )
        )
    }
}

/**
 * Komponen Wajib #6: CompactStepperRow
 * Pelaras angka sebaris (- | nilai Electric Cyan | +) tanpa membuka dialog tambahan.
 */
@Composable
fun CompactStepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
    canDecrement: Boolean = true,
    canIncrement: Boolean = true,
    subtitle: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = label,
                color = MintLinkColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = MintLinkColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StepperCircleButton(
                icon = Icons.Rounded.Remove,
                enabled = canDecrement,
                onClick = onDecrement
            )
            Text(
                text = valueText,
                color = MintLinkColors.AccentPrimary,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            StepperCircleButton(
                icon = Icons.Rounded.Add,
                enabled = canIncrement,
                onClick = onIncrement
            )
        }
    }
}

@Composable
private fun StepperCircleButton(
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (enabled) MintLinkColors.SurfaceVariant else MintLinkColors.Surface)
            .border(
                width = 1.dp,
                color = if (enabled) MintLinkColors.AccentPrimary.copy(alpha = 0.45f) else MintLinkColors.Outline,
                shape = CircleShape
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) MintLinkColors.TextPrimary else MintLinkColors.TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Komponen Wajib #7: InfoHelpIconButton (Ikon ? Terapung)
 * Menyembunyikan istilah teknikal di sebalik ikon ? halus dengan kad terapung gelap bertona.
 */
@Composable
fun InfoHelpIconButton(
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    var showTooltip by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MintLinkColors.AccentPrimary.copy(alpha = 0.14f))
            .border(1.dp, MintLinkColors.AccentPrimary.copy(alpha = 0.42f), CircleShape)
            .clickable { showTooltip = true },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.QuestionMark,
            contentDescription = stringResource(R.string.cd_help_info),
            tint = MintLinkColors.AccentPrimary,
            modifier = Modifier.size(13.dp)
        )
    }

    if (showTooltip) {
        Dialog(
            onDismissRequest = { showTooltip = false },
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true)
        ) {
            val shape = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            listOf(MintLinkColors.SurfaceVariant, MintLinkColors.Surface)
                        )
                    )
                    .border(1.dp, MintLinkColors.AccentPrimary.copy(alpha = 0.55f), shape)
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        color = MintLinkColors.AccentPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = { showTooltip = false },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MintLinkColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MintLinkColors.Outline, thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = description,
                    color = MintLinkColors.TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 20.sp
                )
            }
        }
    }
}

/**
 * Pembantu Progressive Disclosure: Kad Auto-Lipat (contoh: Kebenaran Sistem).
 */
@Composable
fun CollapsibleTonalCard(
    title: String,
    badgeText: String,
    badgeColor: Color,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    TonalDarkCard(
        modifier = modifier,
        accentColor = accentColor,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = MintLinkColors.TextPrimary,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            StatusPillBadge(text = badgeText, accentColor = badgeColor)
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MintLinkColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(200)) + fadeOut(tween(150))
        ) {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                HorizontalDivider(color = MintLinkColors.Outline, thickness = 1.dp)
                Spacer(modifier = Modifier.height(10.dp))
                content()
            }
        }
    }
}

@Composable
fun TonalDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(vertical = 8.dp),
        thickness = 1.dp,
        color = MintLinkColors.Outline
    )
}
