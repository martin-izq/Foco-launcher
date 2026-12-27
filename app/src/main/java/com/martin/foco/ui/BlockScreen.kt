package com.martin.foco.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.martin.foco.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.martin.foco.ui.theme.focusLight
import kotlinx.coroutines.delay

/**
 * Full-screen scaffold shared by the three block moments (friction, daily limit, focus session).
 * This is the screen the user meets at every pause, so it carries the brand instead of a generic
 * dialog: the warm focus light breathing slowly from the top ("take a breath"), centered thin
 * display typography, an uppercase tracked kicker — no cards, no icons.
 *
 * The [content] slot runs inside the main column (below the kicker + app name), so screens can use
 * `Spacer(Modifier.weight(1f))` to compose their own vertical rhythm down to their actions.
 *
 * [showClose] puts a ✕ on top that does the same as back: the "not now" of every pause.
 * [closeLabel] says where it leads, for screen readers.
 */
@Composable
fun BlockScreen(
    kicker: String,
    appLabel: String,
    onBack: () -> Unit,
    showClose: Boolean = false,
    closeLabel: String = stringResource(R.string.block_go_home),
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onBack)

    // Slow breathing of the warm glow — the visual metronome for the pause (~one breath cycle).
    val breath by rememberInfiniteTransition(label = "breath").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3800, easing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathAlpha",
    )

    val light = focusLight
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Swallow taps on empty areas so they don't fall through to the live UI stacked below
            // this overlay in LauncherRoot (unlike the Dialog it replaced, nothing blocks for us).
            // A no-op clickable blocks pass-through while nested child clickables (the buttons)
            // still win their own taps — a plain event-consuming node would instead cancel them.
            .clickableText {}
            // Same radial "light on" as the home's focus glow, but latent: it breathes.
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to light.copy(alpha = 0.30f * breath),
                            0.45f to light.copy(alpha = 0.12f * breath),
                            1f to Color.Transparent,
                        ),
                        center = Offset(size.width / 2f, 0f),
                        radius = size.height * 0.62f,
                    )
                )
            }
            .systemBarsPadding()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            kicker.uppercase(),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
            color = focusLight,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            appLabel,
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = 40.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-1).sp,
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
        Spacer(Modifier.height(20.dp))
        content()
        Spacer(Modifier.height(28.dp))
    }
    if (showClose) {
        Box(Modifier.fillMaxSize().systemBarsPadding().padding(top = 4.dp, end = 12.dp), contentAlignment = Alignment.TopEnd) {
            CloseButton(closeLabel, onBack)
        }
    }
}

/** Centered supporting line on a block screen. */
@Composable
fun BlockBody(text: String, topPadding: Int = 10) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = topPadding.dp),
    )
}

/**
 * The countdown as the screen's centerpiece: the seconds inside the same warm ring that shows a
 * running focus ([FocusRing]), emptying as they go. The 168dp slot stays when it fades out at zero,
 * so the layout doesn't jump.
 */
@Composable
fun BlockCountdown(remaining: Int, total: Int) {
    // While the number reads n, the arc drains from n/total to (n-1)/total: aiming at the next tick
    // keeps the two together, and both run out at the same moment.
    val fraction = remember { Animatable(remaining.toFloat() / total.coerceAtLeast(1)) }
    LaunchedEffect(remaining) {
        fraction.animateTo(
            (remaining - 1).coerceAtLeast(0).toFloat() / total.coerceAtLeast(1),
            tween(1000, easing = LinearEasing),
        )
    }
    Box(Modifier.height(168.dp), contentAlignment = Alignment.Center) {
        Crossfade(targetState = remaining > 0, label = "countdown") { counting ->
            if (counting) {
                FocusRing(fraction.value) {
                    Text(
                        remaining.toString(),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 64.sp,
                            fontWeight = FontWeight.Light,
                        ),
                        color = focusLight,
                    )
                }
            }
        }
    }
}

/**
 * The healthy way out — deliberately the easy, prominent action: an outlined pill (same language
 * as the home focus chip at rest). [destructive] tints it with the error color for the "exit focus"
 * action. [quiet] dims the label: the same button for the way through (open anyway, keep using it),
 * so it's easy to tap but still second to the healthy exit.
 */
@Composable
fun BlockPrimaryAction(text: String, onClick: () -> Unit, destructive: Boolean = false, quiet: Boolean = false) {
    val shape = RoundedCornerShape(50)
    val color = when {
        destructive -> MaterialTheme.colorScheme.error
        quiet -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onBackground
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = color,
        modifier = Modifier
            .clip(shape)
            .border(1.dp, if (destructive) color.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline, shape)
            .clickableText(onClick)
            .padding(horizontal = 36.dp, vertical = 14.dp),
    )
}

/**
 * The main forward action outside the pauses (next, unlock, save): a filled neutral pill. Never warm
 * — amber means focus. [BlockPrimaryAction] is its outlined ("ghost") sibling.
 */
@Composable
fun FilledPill(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.background,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.35f))
            .then(if (enabled) Modifier.clickableText(onClick) else Modifier)
            .padding(horizontal = 36.dp, vertical = 14.dp),
    )
}

/** Seconds left on a pause, ticking down to 0. Starts over only if the screen is recreated. */
@Composable
fun rememberBlockCountdown(seconds: Int): Int {
    var remaining by remember { mutableIntStateOf(seconds) }
    LaunchedEffect(Unit) {
        while (remaining > 0) {
            delay(1000)
            remaining -= 1
        }
    }
    return remaining
}

/**
 * The choreography shared by the screens where the wait *reveals* the escape instead of merely
 * enabling it. While the countdown runs there is only the draining ring; at zero it dissolves and
 * [escapeText] fades in at the bottom, quiet. The conservative way out is the screen's ✕, there from
 * the first second, so it's never harder to reach than the escape.
 *
 * Two screens wear it: friction before opening an app (escape = open it anyway) and
 * [ConfirmReleaseScreen] before loosening a lock (escape = the loosening change itself).
 *
 * Owns the vertical rhythm from the body down to the actions, so callers just place it last.
 */
@Composable
fun ColumnScope.BlockReveal(remaining: Int, total: Int, escapeText: String, onEscape: () -> Unit) {
    Spacer(Modifier.weight(1f))
    BlockCountdown(remaining, total)
    Spacer(Modifier.weight(1f))
    RevealEscape(visible = remaining <= 0, text = escapeText, onClick = onEscape)
}

/** Its own composable so [AnimatedVisibility] resolves against the [Box], not the `ColumnScope` overload. */
@Composable
private fun RevealEscape(visible: Boolean, text: String, onClick: () -> Unit) {
    Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(400, delayMillis = 120)) +
                slideInVertically(tween(400, delayMillis = 120)) { it / 2 },
            exit = fadeOut(),
        ) {
            BlockPrimaryAction(text, onClick = onClick, quiet = true)
        }
    }
}
