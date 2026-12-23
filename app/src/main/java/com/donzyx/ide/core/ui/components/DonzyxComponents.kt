package com.donzyx.ide.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.donzyx.ide.core.ui.animations.MotionDurations
import com.donzyx.ide.core.ui.animations.shimmerBrush
import com.donzyx.ide.core.ui.theme.DonzyxRadii
import com.donzyx.ide.core.ui.theme.DonzyxSpacing
import com.donzyx.ide.core.ui.theme.DonzyxThemeTokens

enum class ButtonVariant { Primary, Secondary, Ghost, Destructive, Success }

@Composable
fun DonzyxButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
) {
    val c = DonzyxThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !DonzyxThemeTokens.reduceMotion) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "btn_scale"
    )
    val shape = RoundedCornerShape(DonzyxRadii.md)
    val isClickable = enabled && !loading

    val content: @Composable RowScope.() -> Unit = {
        androidx.compose.animation.Crossfade(targetState = loading, animationSpec = tween(MotionDurations.FAST), label = "btn_load") { isLoad ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.animateContentSize(tween(MotionDurations.FAST))) {
                if (isLoad) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = if (variant == ButtonVariant.Secondary || variant == ButtonVariant.Ghost) c.textPrimary else Color.White
                    )
                    Spacer(Modifier.width(DonzyxSpacing.sm))
                } else if (leadingIcon != null) {
                    Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(DonzyxSpacing.sm))
                }
                Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (trailingIcon != null && !isLoad) {
                    Spacer(Modifier.width(DonzyxSpacing.sm))
                    Icon(trailingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    when (variant) {
        ButtonVariant.Primary -> Button(
            onClick = onClick,
            enabled = isClickable,
            shape = shape,
            interactionSource = interaction,
            contentPadding = contentPadding,
            colors = ButtonDefaults.buttonColors(
                containerColor = c.accent,
                contentColor = Color.White,
                disabledContainerColor = c.surfaceElevated,
                disabledContentColor = c.textMuted
            ),
            modifier = modifier.defaultMinSize(minHeight = 48.dp).scale(scale)
        ) { content() }

        ButtonVariant.Success -> Button(
            onClick = onClick,
            enabled = isClickable,
            shape = shape,
            interactionSource = interaction,
            contentPadding = contentPadding,
            colors = ButtonDefaults.buttonColors(
                containerColor = c.success,
                contentColor = Color.White,
                disabledContainerColor = c.surfaceElevated,
                disabledContentColor = c.textMuted
            ),
            modifier = modifier.defaultMinSize(minHeight = 48.dp).scale(scale)
        ) { content() }

        ButtonVariant.Destructive -> OutlinedButton(
            onClick = onClick,
            enabled = isClickable,
            shape = shape,
            interactionSource = interaction,
            contentPadding = contentPadding,
            border = BorderStroke(1.dp, c.error.copy(alpha = 0.55f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = c.errorContainer,
                contentColor = c.error,
                disabledContentColor = c.textMuted
            ),
            modifier = modifier.defaultMinSize(minHeight = 48.dp).scale(scale)
        ) { content() }

        ButtonVariant.Secondary -> OutlinedButton(
            onClick = onClick,
            enabled = isClickable,
            shape = shape,
            interactionSource = interaction,
            contentPadding = contentPadding,
            border = BorderStroke(1.dp, c.border),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = c.surfaceElevated.copy(alpha = 0.5f),
                contentColor = c.textPrimary,
                disabledContentColor = c.textMuted
            ),
            modifier = modifier.defaultMinSize(minHeight = 48.dp).scale(scale)
        ) { content() }

        ButtonVariant.Ghost -> OutlinedButton(
            onClick = onClick,
            enabled = isClickable,
            shape = shape,
            interactionSource = interaction,
            contentPadding = contentPadding,
            border = null,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.Transparent,
                contentColor = c.accent,
                disabledContentColor = c.textMuted
            ),
            modifier = modifier.defaultMinSize(minHeight = 48.dp).scale(scale)
        ) { content() }
    }
}

@Composable
fun DonzyxCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    borderColor: Color? = null,
    backgroundColor: Color? = null,
    cornerRadius: Dp = DonzyxRadii.lg,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(DonzyxSpacing.lg),
    content: @Composable ColumnScope.() -> Unit
) {
    val c = DonzyxThemeTokens.colors
    val targetBorder by animateColorAsState(
        targetValue = borderColor ?: if (highlighted) c.accent else c.border,
        animationSpec = tween(MotionDurations.FAST),
        label = "card_border"
    )
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .then(
                if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier
            ),
        shape = shape,
        color = backgroundColor ?: c.surface,
        border = BorderStroke(if (highlighted) 1.5.dp else 1.dp, targetBorder)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun DonzyxBadge(
    text: String,
    color: Color? = null,
    backgroundColor: Color? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    val fg = color ?: c.accent
    val bg = backgroundColor ?: fg.copy(alpha = 0.14f)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DonzyxTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    errorText: String? = null,
    helperText: String? = null,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 6,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    readOnly: Boolean = false
) {
    val c = DonzyxThemeTokens.colors
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label, style = MaterialTheme.typography.bodySmall) },
            placeholder = if (placeholder.isNotEmpty()) { { Text(placeholder, color = c.textMuted) } } else null,
            leadingIcon = if (leadingIcon != null) {
                { Icon(leadingIcon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp)) }
            } else null,
            trailingIcon = trailing,
            isError = !errorText.isNullOrBlank(),
            singleLine = singleLine,
            maxLines = maxLines,
            readOnly = readOnly,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            shape = RoundedCornerShape(DonzyxRadii.md),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = c.surfaceElevated.copy(alpha = 0.55f),
                unfocusedContainerColor = c.surface,
                focusedBorderColor = c.accent,
                unfocusedBorderColor = c.border,
                errorBorderColor = c.error,
                focusedTextColor = c.textPrimary,
                unfocusedTextColor = c.textPrimary,
                focusedLabelColor = c.accent,
                unfocusedLabelColor = c.textSecondary,
                cursorColor = c.accent
            ),
            modifier = Modifier.fillMaxWidth()
        )
        if (!errorText.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(errorText, color = c.error, style = MaterialTheme.typography.bodySmall)
        } else if (!helperText.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(helperText, color = c.textMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun DonzyxSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val c = DonzyxThemeTokens.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier.then(
            if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
        ),
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = c.accent,
            uncheckedThumbColor = c.textSecondary,
            uncheckedTrackColor = c.surfaceElevated,
            uncheckedBorderColor = c.border
        )
    )
}

@Composable
fun DonzyxTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val c = DonzyxThemeTokens.colors
    Surface(
        color = c.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = DonzyxSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = c.textPrimary
                        )
                    }
                }
                if (leadingContent != null) {
                    leadingContent()
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = DonzyxSpacing.xs)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = c.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                actions()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(c.borderSubtle)
            )
        }
    }
}

@Composable
fun DonzyxLogoMark(size: Dp = 84.dp) {
    val c = DonzyxThemeTokens.colors
    val gradient = Brush.linearGradient(
        colors = listOf(Color(0xFF7C3AED), c.accent, Color(0xFF06B6D4))
    )
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.095f

        val left = Path().apply {
            moveTo(w * 0.34f, h * 0.25f)
            lineTo(w * 0.12f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.75f)
        }
        drawPath(left, gradient, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))

        val right = Path().apply {
            moveTo(w * 0.66f, h * 0.25f)
            lineTo(w * 0.88f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.75f)
        }
        drawPath(right, gradient, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))

        drawLine(
            brush = gradient,
            start = Offset(w * 0.57f, h * 0.14f),
            end = Offset(w * 0.43f, h * 0.86f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round
        )

        drawCircle(
            color = c.background,
            radius = w * 0.11f,
            center = Offset(w * 0.50f, h * 0.50f)
        )
        drawCircle(
            brush = gradient,
            radius = w * 0.11f,
            center = Offset(w * 0.50f, h * 0.50f),
            style = Stroke(stroke * 0.45f)
        )
        drawCircle(
            color = Color(0xFF38BDF8),
            radius = w * 0.05f,
            center = Offset(w * 0.50f, h * 0.50f)
        )
    }
}

@Composable
fun DonzyxProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
    strokeWidth: Dp = 12.dp,
    startColor: Color = DonzyxThemeTokens.colors.accent,
    endColor: Color = Color(0xFF06B6D4),
    centerLabel: String,
    subtitle: String = ""
) {
    val c = DonzyxThemeTokens.colors
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(
            durationMillis = if (DonzyxThemeTokens.reduceMotion) 0 else 420,
            easing = FastOutSlowInEasing
        ),
        label = "ring_progress"
    )
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val sw = strokeWidth.toPx()
            drawArc(
                color = c.surfaceElevated,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(sw, cap = StrokeCap.Round)
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(startColor, endColor, startColor)),
                startAngle = -90f,
                sweepAngle = animated * 360f,
                useCenter = false,
                style = Stroke(sw, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = c.textPrimary
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary
                )
            }
        }
    }
}

@Composable
fun DonzyxEmptyState(
    title: String,
    description: String,
    icon: ImageVector = Icons.Rounded.Inbox,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(DonzyxSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(c.surfaceElevated)
                .border(1.dp, c.border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(DonzyxSpacing.md))
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
        Spacer(Modifier.height(DonzyxSpacing.xs))
        Text(description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(DonzyxSpacing.lg))
            DonzyxButton(text = actionLabel, onClick = onAction)
        }
    }
}

@Composable
fun DonzyxErrorBanner(
    message: String,
    detail: String? = null,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    DonzyxCard(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = c.errorContainer,
        borderColor = c.error.copy(alpha = 0.45f),
        cornerRadius = DonzyxRadii.md,
        contentPadding = PaddingValues(DonzyxSpacing.md)
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = "Error", tint = c.error, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(message, style = MaterialTheme.typography.titleSmall, color = c.error)
                if (!detail.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                if (retryLabel != null && onRetry != null) {
                    Spacer(Modifier.height(DonzyxSpacing.sm))
                    DonzyxButton(text = retryLabel, onClick = onRetry, variant = ButtonVariant.Destructive)
                }
            }
        }
    }
}

@Composable
fun DonzyxSkeletonRow(modifier: Modifier = Modifier, height: Dp = 72.dp) {
    val brush = shimmerBrush()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(DonzyxRadii.lg))
            .background(brush)
    )
}

data class ToastMessage(
    val text: String,
    val isError: Boolean = false,
    val isSuccess: Boolean = false
)

@Composable
fun DonzyxToastOverlay(
    toast: ToastMessage?,
    modifier: Modifier = Modifier
) {
    val c = DonzyxThemeTokens.colors
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn(tween(180)) + slideInVertically { -it / 2 },
        exit = fadeOut(tween(180)) + slideOutVertically { -it / 2 },
        modifier = modifier
    ) {
        toast?.let {
            val tint = when {
                it.isError -> c.error
                it.isSuccess -> c.success
                else -> c.info
            }
            val icon = when {
                it.isError -> Icons.Rounded.ErrorOutline
                it.isSuccess -> Icons.Rounded.CheckCircle
                else -> Icons.Rounded.Info
            }
            Surface(
                shape = RoundedCornerShape(DonzyxRadii.md),
                color = c.surfaceElevated,
                border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
                shadowElevation = 6.dp,
                modifier = Modifier.padding(horizontal = DonzyxSpacing.lg, vertical = DonzyxSpacing.sm)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DonzyxSpacing.sm)
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Text(it.text, style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
                }
            }
        }
    }
}
