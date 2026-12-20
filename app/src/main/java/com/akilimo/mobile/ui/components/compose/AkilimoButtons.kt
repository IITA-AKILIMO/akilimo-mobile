package com.akilimo.mobile.ui.components.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.OutlinedButton as M3OutlinedButton
import androidx.compose.material3.TextButton as M3TextButton

/**
 * The app's button defaults, in one place. Every value is only a default: a screen overrides it by passing the
 * same parameter to [Button], [OutlinedButton] or [TextButton] (cornerRadius, shape, colors, minHeight...).
 */
object AkilimoButtonDefaults {
    /** Corner radius of every button (8dp), instead of Material's fully round pill. Change it here for the whole app. */
    val CornerRadius: Dp = 8.dp

    /** The shape a button gets for a given [cornerRadius]. */
    fun shape(cornerRadius: Dp = CornerRadius): Shape = RoundedCornerShape(cornerRadius)

    /** Minimum height; Material's own 40dp until the app wants taller touch targets. */
    val MinHeight: Dp = ButtonDefaults.MinHeight

    /** Opaque, readable disabled colours: the default M3 38% alpha is too faint outdoors. */
    @Composable
    fun colors(): ButtonColors = ButtonDefaults.buttonColors(
        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    @Composable
    fun outlinedColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    @Composable
    fun textColors(): ButtonColors = ButtonDefaults.textButtonColors(
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * App buttons: the Material 3 buttons with [AkilimoButtonDefaults]. Same names and parameters as Material's
 * (plus [cornerRadius] and [minHeight]), so a screen only swaps its import.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = AkilimoButtonDefaults.CornerRadius,
    shape: Shape = AkilimoButtonDefaults.shape(cornerRadius),
    colors: ButtonColors = AkilimoButtonDefaults.colors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    minHeight: Dp = AkilimoButtonDefaults.MinHeight,
    content: @Composable RowScope.() -> Unit,
) = M3Button(
    onClick = onClick,
    modifier = modifier.heightIn(min = minHeight),
    enabled = enabled,
    shape = shape,
    colors = colors,
    elevation = elevation,
    border = border,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
    content = content,
)

@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = AkilimoButtonDefaults.CornerRadius,
    shape: Shape = AkilimoButtonDefaults.shape(cornerRadius),
    colors: ButtonColors = AkilimoButtonDefaults.outlinedColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    minHeight: Dp = AkilimoButtonDefaults.MinHeight,
    content: @Composable RowScope.() -> Unit,
) = M3OutlinedButton(
    onClick = onClick,
    modifier = modifier.heightIn(min = minHeight),
    enabled = enabled,
    shape = shape,
    colors = colors,
    elevation = elevation,
    border = border,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
    content = content,
)

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = AkilimoButtonDefaults.CornerRadius,
    shape: Shape = AkilimoButtonDefaults.shape(cornerRadius),
    colors: ButtonColors = AkilimoButtonDefaults.textColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    minHeight: Dp = AkilimoButtonDefaults.MinHeight,
    content: @Composable RowScope.() -> Unit,
) = M3TextButton(
    onClick = onClick,
    modifier = modifier.heightIn(min = minHeight),
    enabled = enabled,
    shape = shape,
    colors = colors,
    elevation = elevation,
    border = border,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
    content = content,
)
