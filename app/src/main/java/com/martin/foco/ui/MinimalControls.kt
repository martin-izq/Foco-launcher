package com.martin.foco.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.martin.foco.ui.theme.FocusWarm
import kotlin.math.abs
import kotlin.math.roundToInt

/** Minimal dialog container: a rounded near-black card, no Material chrome. */
@Composable
fun MinimalDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 24.dp, vertical = 22.dp),
            content = content,
        )
    }
}

/**
 * Single-line text input in the dialog language: a soft rounded well, no Material outline or
 * floating label. [placeholder] shows while empty.
 */
@Composable
fun MinimalTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    prefix: String? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row {
                    if (prefix != null) Text(prefix, style = textStyle, color = MaterialTheme.colorScheme.secondary)
                    Box {
                        if (value.isEmpty()) {
                            Text(placeholder, style = textStyle, color = MaterialTheme.colorScheme.secondary)
                        }
                        inner()
                    }
                }
            }
        },
    )
}

/**
 * Minimal menu: a centered near-black card (same surface as [MinimalDialog]) that replaces bottom
 * sheets for compact action sets. It stays put in the center instead of sliding up from the bottom,
 * matching the app's dialog language. Content is passed through as a scrollable Column so a tall
 * menu degrades gracefully on small screens. Pair with [MenuHeader] + [MenuItem].
 */
@Composable
fun MinimalMenu(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
            content = content,
        )
    }
}

/**
 * Like [MinimalMenu] but for long, scrollable lists (widget / app pickers): a height-capped card
 * holding a LazyColumn. Put the [MenuHeader] as the first `item { }`.
 */
@Composable
fun MinimalMenuList(onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentPadding = PaddingValues(vertical = 12.dp),
            content = content,
        )
    }
}

/** Menu header: an uppercase tracked kicker over a title, echoing the settings section labels. */
@Composable
fun MenuHeader(kicker: String, title: String) {
    Column(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 4.dp, bottom = 12.dp)) {
        Text(
            kicker.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.8.sp),
            color = MaterialTheme.colorScheme.secondary,
        )
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/**
 * Unified menu row: a primary label with an optional secondary line (below) or trailing value.
 * [accent] paints it in the warm focus amber; [destructive] in the error color.
 */
@Composable
fun MenuItem(
    text: String,
    modifier: Modifier = Modifier,
    secondary: String? = null,
    trailing: String? = null,
    destructive: Boolean = false,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        destructive -> MaterialTheme.colorScheme.error
        accent -> FocusWarm
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickableText(onClick) else Modifier)
            .padding(horizontal = 28.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = tint)
            if (secondary != null) {
                Text(
                    secondary,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        if (trailing != null) {
            Text(
                trailing,
                style = MaterialTheme.typography.labelLarge,
                color = if (accent) FocusWarm else MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
fun DialogTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
fun DialogBody(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp),
    )
}

/** Right-aligned action row for dialog buttons. */
@Composable
fun DialogActions(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Text button in the minimal style. */
@Composable
fun DialogButton(
    text: String,
    enabled: Boolean = true,
    emphasized: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            destructive -> MaterialTheme.colorScheme.error
            emphasized -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.secondary
        },
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .then(if (enabled) Modifier.clickableText(onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/**
 * Thin, monochrome slider: a hairline track with a small knob. Tap or horizontal-drag to set.
 *
 * [onChange] fires continuously while scrubbing; [onCommit] fires once the finger lifts, for
 * callers that can't act per frame (one that asks for confirmation would ask on every pixel).
 * Both are read through [rememberUpdatedState] so the long-lived gesture handlers never call back
 * into a stale lambda — the handlers only restart when the range changes.
 */
@Composable
fun MinimalSlider(
    value: Int,
    min: Int,
    max: Int,
    onCommit: (() -> Unit)? = null,
    onChange: (Int) -> Unit,
) {
    val range = (max - min).coerceAtLeast(1)
    val fraction = ((value - min).toFloat() / range).coerceIn(0f, 1f)
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(30.dp)
            // Tap to set; horizontal drag to scrub — vertical scrolls pass through to the list.
            .pointerInput(min, max) {
                detectTapGestures { pos ->
                    change((min + (pos.x / size.width.toFloat()).coerceIn(0f, 1f) * range).roundToInt())
                    commit?.invoke()
                }
            }
            .pointerInput(min, max) {
                detectHorizontalDragGestures(onDragEnd = { commit?.invoke() }) { ch, _ ->
                    change((min + (ch.position.x / size.width.toFloat()).coerceIn(0f, 1f) * range).roundToInt())
                    ch.consume()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val thumb = 16.dp
        val thumbX = (maxWidth - thumb) * fraction
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
        Box(Modifier.fillMaxWidth(fraction).height(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        Box(Modifier.offset(x = thumbX).size(thumb).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    }
}

/**
 * A minimal scroll wheel: a short vertical list that snaps, with the centered row highlighted
 * inside a soft window and neighbors fading out. Drag to spin, it settles on the nearest value.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(
    count: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    label: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    val itemHeight = 38.dp
    val visible = 3
    val density = LocalDensity.current
    val itemPx = with(density) { itemHeight.toPx() }
    val state = rememberLazyListState(selected.coerceIn(0, (count - 1).coerceAtLeast(0)))
    val fling = rememberSnapFlingBehavior(lazyListState = state)

    // When scrolling settles, report the row closest to the viewport center.
    LaunchedEffect(state, count) {
        snapshotFlow { state.isScrollInProgress }.collect { scrolling ->
            if (!scrolling) {
                val info = state.layoutInfo
                if (info.visibleItemsInfo.isNotEmpty()) {
                    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                    val idx = info.visibleItemsInfo.minByOrNull {
                        abs((it.offset + it.size / 2f) - center)
                    }!!.index
                    if (idx != selected) onSelect(idx)
                }
            }
        }
    }

    Box(modifier.height(itemHeight * visible), contentAlignment = Alignment.Center) {
        // Selection window.
        Box(
            Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        LazyColumn(
            state = state,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = itemHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(count) { i ->
                val info = state.layoutInfo
                val center = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                val dist = info.visibleItemsInfo.firstOrNull { it.index == i }
                    ?.let { abs((it.offset + it.size / 2f) - center) } ?: itemPx
                val norm = (dist / itemPx).coerceIn(0f, 1f)
                Box(Modifier.height(itemHeight).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        label(i),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 1f - 0.72f * norm),
                    )
                }
            }
        }
    }
}
