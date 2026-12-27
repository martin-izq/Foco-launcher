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
import com.martin.foco.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.martin.foco.ui.theme.focusLight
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
 * holding a LazyColumn. Put the [MenuHeader] as the first `item { }`. [footer] stays below the list,
 * always visible: the confirm button must not wait at the end of a scroll.
 */
@Composable
fun MinimalMenuList(
    onDismiss: () -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = 12.dp),
                content = content,
            )
            footer?.invoke(this)
        }
    }
}

/** Menu header: an uppercase tracked kicker over a title, echoing the settings section labels. */
@Composable
fun MenuHeader(kicker: String, title: String, onClose: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(start = 28.dp, top = 4.dp, bottom = 12.dp)) {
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
    CloseButton(stringResource(R.string.common_cancel), onClose, Modifier.padding(end = 12.dp))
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
        accent -> focusLight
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
                color = if (accent) focusLight else MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
fun DialogTitle(text: String, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        // Every popup cancels here, never with a button. The offset lines the glyph up with the edge.
        CloseButton(stringResource(R.string.common_cancel), onClose, Modifier.offset(x = 16.dp))
    }
}

/** Right-aligned action row for dialog buttons; wraps when three don't fit or the font is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogActions(content: @Composable RowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Compact pill: filled for the dialog's main action, outlined for the rest. */
@Composable
fun DialogButton(
    text: String,
    enabled: Boolean = true,
    emphasized: Boolean = true,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    val filled = emphasized && !destructive
    val scheme = MaterialTheme.colorScheme
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = when {
            destructive -> scheme.error
            filled -> scheme.background
            else -> scheme.secondary
        },
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.35f)
            .clip(shape)
            .then(
                if (filled) Modifier.background(scheme.onBackground)
                else Modifier.border(1.dp, if (destructive) scheme.error.copy(alpha = 0.6f) else scheme.outline, shape)
            )
            .then(if (enabled) Modifier.clickableText(onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 11.dp),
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
 * A number that is also its own input: looks like plain text, and tapping it brings up the numeric
 * keypad with the value selected. Digits that would go over [range] are refused, so what's on
 * screen is never more than what gets saved. [format] is how it reads while not being edited.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NumberInput(
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    underline: Boolean = true,
    onDone: () -> Unit = {},
    format: (Int) -> String = { it.toString() },
) {
    var field by remember { mutableStateOf(TextFieldValue(format(value))) }
    var focused by remember { mutableStateOf(false) }
    var reported by remember { mutableIntStateOf(value) }
    val focusManager = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val line = if (focused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline

    LaunchedEffect(Unit) { if (autoFocus) requester.requestFocus() }
    // Closing the keypad with back ends the edit too, instead of leaving the number selected.
    val ime = WindowInsets.isImeVisible
    var imeSeen by remember { mutableStateOf(false) }
    LaunchedEffect(ime) {
        if (ime) imeSeen = true
        else if (imeSeen) {
            imeSeen = false
            if (focused) focusManager.clearFocus()
        }
    }
    // Changed from outside (the slider): show it. Our own edits are already on screen.
    LaunchedEffect(value) {
        if (value != reported) {
            reported = value
            field = TextFieldValue(if (focused) value.toString() else format(value))
        }
    }
    // In an effect so it lands after the tap that gave focus, which would place the cursor instead.
    LaunchedEffect(focused) {
        if (focused) value.toString().let { field = TextFieldValue(it, TextRange(0, it.length)) }
    }
    BasicTextField(
        value = field,
        onValueChange = { new ->
            val digits = new.text.filter(Char::isDigit)
            val n = digits.toIntOrNull()
            if (digits.length <= range.last.toString().length && (n == null || n <= range.last)) {
                field = new.copy(text = digits)
                if (n != null) {
                    reported = n.coerceAtLeast(range.first)
                    onChange(reported)
                }
            }
        },
        singleLine = true,
        textStyle = style.copy(color = color, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        modifier = modifier
            .focusRequester(requester)
            .onFocusChanged {
                if (focused && !it.isFocused) {
                    field = TextFieldValue(format(reported))
                    onDone()
                }
                focused = it.isFocused
            }
            .then(
                if (!underline) Modifier else Modifier.drawBehind {
                    val w = 56.dp.toPx()
                    drawRect(line, Offset((size.width - w) / 2f, size.height - 1.dp.toPx()), Size(w, 1.dp.toPx()))
                }
            ),
    )
}

/**
 * A [WheelPicker] from 0 to [total] - 1 whose value can also be typed: a tap swaps it for a
 * [NumberInput] in place. It spins in steps of [coarse], unless the value typed falls between them.
 */
@Composable
fun TypeableWheel(
    total: Int,
    coarse: Int,
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var typing by remember { mutableStateOf(false) }
    fun stepFor(v: Int) = if (v % coarse == 0) coarse else 1
    var step by remember { mutableIntStateOf(stepFor(value)) }
    if (typing) {
        Box(modifier.height(114.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            NumberInput(
                value, 0..(total - 1), onChange,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                autoFocus = true,
                underline = false,
                onDone = { step = stepFor(value); typing = false },
                format = { "%02d".format(it) },
            )
        }
    } else {
        WheelPicker(
            total / step, value / step, { onChange(it * step) }, { "%02d".format(it * step) },
            modifier.clickableText { typing = true },
        )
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
    // The effect below outlives recompositions: without these it would keep reporting through the
    // first callback, undoing whatever the sibling wheel changed since.
    val current by rememberUpdatedState(selected)
    val report by rememberUpdatedState(onSelect)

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
                    if (idx != current) report(idx)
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
