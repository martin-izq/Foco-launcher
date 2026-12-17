package com.martin.foco.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.martin.foco.R

/** Full hue sweep; six 60° stops draw the whole wheel with straight interpolation between them. */
val HueStops = List(7) { Color.hsv(it * 60f, 1f, 1f) }

/**
 * Free color picker: a saturation/brightness field over a hue strip, plus the hex value for exact
 * input. Any color in the gamut is reachable — the presets are just shortcuts into the same space.
 *
 * Kept as HSV (not RGB sliders) because picking by eye is what this is for: hue is the coarse
 * choice, and the field is the fine one. [onConfirm] always yields an opaque color.
 */
@Composable
fun ColorPickerDialog(
    initial: Color,
    onConfirm: (Color) -> Unit,
    onDismiss: () -> Unit,
) {
    val start = remember(initial) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var bri by remember { mutableFloatStateOf(start[2]) }
    val color = Color.hsv(hue, sat, bri)

    // Hex mirrors the field both ways: typing a full 6-digit value moves the handles, and moving the
    // handles rewrites the text. Input is normalized to uppercase on the way in so the sync back
    // never rewrites what the user just typed (which would bounce the cursor to the end).
    var hex by remember { mutableStateOf(hexOf(color)) }
    LaunchedEffect(color) {
        val formatted = hexOf(color)
        if (hex != formatted) hex = formatted
    }

    MinimalDialog(onDismiss) {
        DialogTitle(stringResource(R.string.color_picker_title))
        Spacer(Modifier.height(18.dp))

        // Saturation (x) × brightness (y) for the current hue.
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        sat = (p.x / size.width).coerceIn(0f, 1f)
                        bri = 1f - (p.y / size.height).coerceIn(0f, 1f)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        bri = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                    }
                }
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val center = Offset(sat * size.width, (1f - bri) * size.height)
            // Two rings so the handle stays visible over both ends of the field.
            drawCircle(Color.Black.copy(alpha = 0.45f), 10.dp.toPx(), center, style = Stroke(4.dp.toPx()))
            drawCircle(Color.White, 10.dp.toPx(), center, style = Stroke(2.dp.toPx()))
        }

        Spacer(Modifier.height(16.dp))

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures { p -> hue = (p.x / size.width).coerceIn(0f, 1f) * 360f }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        hue = (change.position.x / size.width).coerceIn(0f, 1f) * 360f
                    }
                }
        ) {
            drawRect(Brush.horizontalGradient(HueStops))
            val x = (hue / 360f) * size.width
            val r = size.height / 2f - 2.dp.toPx()
            val center = Offset(x.coerceIn(r + 2.dp.toPx(), size.width - r - 2.dp.toPx()), size.height / 2f)
            drawCircle(Color.Black.copy(alpha = 0.45f), r, center, style = Stroke(4.dp.toPx()))
            drawCircle(Color.White, r, center, style = Stroke(2.dp.toPx()))
        }

        Spacer(Modifier.height(18.dp))

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // The swatch sits on the dialog surface, so a color too dark or too pale to read as the
            // accent shows that here, before it's applied.
            Box(Modifier.size(44.dp).clip(CircleShape).background(color))
            OutlinedTextField(
                value = hex,
                onValueChange = { raw ->
                    hex = raw.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
                        .take(6)
                        .uppercase()
                    parseHex(hex)?.let { parsed ->
                        val hsv = FloatArray(3)
                        android.graphics.Color.colorToHSV(parsed.toArgb(), hsv)
                        hue = hsv[0]
                        sat = hsv[1]
                        bri = hsv[2]
                    }
                },
                singleLine = true,
                leadingIcon = { Text("#", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                label = { Text(stringResource(R.string.color_picker_hex)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        DialogActions {
            DialogButton(stringResource(R.string.common_cancel), emphasized = false, onClick = onDismiss)
            DialogButton(stringResource(R.string.common_save)) { onConfirm(color); onDismiss() }
        }
    }
}

/** "RRGGBB", uppercase, no alpha — the form the hex field shows and accepts. */
private fun hexOf(color: Color): String =
    String.format(java.util.Locale.US, "%06X", color.toArgb() and 0xFFFFFF)

private fun parseHex(hex: String): Color? =
    if (hex.length == 6) runCatching { Color(hex.toLong(16).toInt() or 0xFF000000.toInt()) }.getOrNull()
    else null
