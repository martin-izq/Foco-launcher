package com.martin.foco.ui

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.martin.foco.R
import com.martin.foco.ui.theme.FocusWarm
import com.martin.foco.ui.theme.focusLight

/** How long the lamp has to be held to light up: long enough that a stray touch never starts a focus. */
const val LAMP_HOLD_MS = 800

/** Radius the light reaches when the hold completes; a fingertip covers about 30 dp. */
private const val LAMP_BLOOM_DP = 96

/**
 * The focus as a lamp at the top of the home: a dim ember at rest, lit while a focus runs. Holding
 * it makes the light grow until it turns on ([onHold]); a tap opens the focus control ([onTap]). Letting go
 * early does nothing. Once lit, holding does nothing either: ending early has its own 15 s pause,
 * and the lamp must not be a way around it.
 *
 * [lit] and [progress] are lambdas so the animation only redraws. At rest nothing animates.
 */
@Composable
fun FocusLamp(
    active: Boolean,
    label: String?,
    labelColor: Color,
    lit: () -> Float,
    progress: () -> Float,
    onHolding: (Boolean) -> Unit,
    onHold: () -> Unit,
    onTap: () -> Unit,
) {
    val isActive by rememberUpdatedState(active)
    val hold by rememberUpdatedState(onHold)
    val tap by rememberUpdatedState(onTap)
    val holding by rememberUpdatedState(onHolding)
    val haptics = LocalHapticFeedback.current
    val description = stringResource(if (active) R.string.home_focus_active else R.string.home_focus_off)
    val startLabel = stringResource(R.string.focus_start_button)
    val light = focusLight
    // Fully lit it goes brighter, not just more opaque: the amber has its own tone, any other color a lighter one.
    // On the light theme going brighter would wash it out, so there it stays as is.
    val hot = when {
        MaterialTheme.colorScheme.background.luminance() > 0.5f -> light
        light == FocusWarm -> Color(0xFFFFD891)
        else -> lerp(light, Color.White, 0.45f)
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(
            Modifier
                .size(56.dp)
                .clearAndSetSemantics {
                    contentDescription = listOfNotNull(description, label).joinToString(", ")
                    role = Role.Button
                    onClick { tap(); true }
                    if (!active) onLongClick(startLabel) { hold(); true }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        // Ours: otherwise the home's own long press would open Settings.
                        down.consume()
                        var ended = false
                        if (!isActive) holding(true)
                        val up = try {
                            withTimeoutOrNull(LAMP_HOLD_MS.toLong()) {
                                waitForUpOrCancellation().also { ended = true }
                            }
                        } finally {
                            holding(false)
                        }
                        if (up != null) {
                            up.consume()
                            if (up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis) tap()
                        } else if (!ended) {
                            if (!isActive) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                hold()
                            }
                            // Swallow the rest, so lifting the finger isn't read as something else.
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                }
                .drawBehind {
                    val on = lit()
                    val p = progress()
                    val warmth = maxOf(on, p * 0.6f)
                    val core = (5f + 2f * warmth).dp.toPx()
                    val halo = core * (2.2f + 2f * on)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(light.copy(alpha = 0.22f + 0.5f * warmth), Color.Transparent),
                            center = center,
                            radius = halo,
                        ),
                        radius = halo,
                    )
                    // The held light grows well past the fingertip, which hides the lamp itself.
                    if (p > 0f) {
                        val bloom = core + (LAMP_BLOOM_DP.dp.toPx() - core) * p
                        drawCircle(
                            Brush.radialGradient(
                                0f to light.copy(alpha = 0.6f),
                                0.8f to light.copy(alpha = 0.32f),
                                1f to Color.Transparent,
                                center = center,
                                radius = bloom,
                            ),
                            radius = bloom,
                        )
                    }
                    drawCircle(lerp(light, hot, on), radius = core, alpha = 0.4f + 0.6f * warmth)
                },
        )
        // The slot stays when there's no label, so the clock doesn't jump when a focus starts.
        if (label != null) Text(label, style = MaterialTheme.typography.labelLarge, color = labelColor, textAlign = TextAlign.Center)
        else Spacer(Modifier.height(20.dp))
    }
}
