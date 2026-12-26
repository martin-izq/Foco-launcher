package com.martin.foco.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.martin.foco.R
import com.martin.foco.data.AppInfo
import com.martin.foco.data.LauncherSettings
import com.martin.foco.data.focusActiveAt
import java.time.LocalDateTime

/**
 * Per-app actions, in three labeled groups instead of a flat list: Focus (distraction, daily
 * limit) first, then Home (favorite, reorder, widget), then App (rename, hide, info, uninstall).
 * The header carries today's use when the app is a distraction or has a limit.
 */
@Composable
fun AppOptionsSheet(
    app: AppInfo,
    settings: LauncherSettings,
    usedTodayMs: Long,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onHide: () -> Unit,
    onToggleDistracting: () -> Unit,
    onSetLimit: () -> Unit,
    onAddWidget: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    // Options that only affect the app while it lives on the home screen (rename, reorder).
    // Hidden when the menu is opened from the app drawer, where they have no visible effect.
    showHomeOptions: Boolean = true,
) {
    val isFavorite = app.packageName in settings.favorites
    val isDistracting = app.packageName in settings.distracting
    val limit = settings.appLimits[app.packageName]
    // While a focus is active, the distracting mark can't be lifted — otherwise unmarking an app
    // would be an escape hatch around the block. Marking new apps stays allowed.
    val now = LocalDateTime.now()
    val focusActive = settings.focusActiveAt(
        System.currentTimeMillis(), now.dayOfWeek.value, now.hour * 60 + now.minute,
    )
    val distractingLocked = isDistracting && focusActive
    val usedMin = (usedTodayMs / 60_000).toInt()

    MinimalMenu(onDismiss) {
        MenuHeader(
            kicker = when {
                limit != null -> stringResource(R.string.app_options_used_of, usedMin, limit)
                isDistracting -> stringResource(R.string.app_options_used, usedMin)
                else -> stringResource(R.string.app_options_kicker)
            },
            title = app.displayLabel(settings.renames),
            onClose = onDismiss,
        )

        MenuGroupLabel(stringResource(R.string.app_options_group_focus))
        MenuSwitchItem(
            stringResource(R.string.app_options_distracting),
            checked = isDistracting,
            enabled = !distractingLocked,
            secondary = if (distractingLocked) stringResource(R.string.app_options_distracting_locked) else null,
        ) { onToggleDistracting(); if (isDistracting) onDismiss() }
        MenuItem(
            stringResource(R.string.app_options_limit),
            trailing = (limit?.let { stringResource(R.string.focus_minutes_value, it) }
                ?: stringResource(R.string.limit_off)) + "  ›",
        ) { onSetLimit() }

        MenuGroupLabel(stringResource(R.string.app_options_group_home))
        MenuSwitchItem(stringResource(R.string.app_options_favorite), checked = isFavorite) { onToggleFavorite() }
        if (showHomeOptions && isFavorite) {
            MenuItem(stringResource(R.string.app_options_move_up)) { onMoveUp() }
            MenuItem(stringResource(R.string.app_options_move_down)) { onMoveDown() }
        }
        MenuItem(stringResource(R.string.app_options_add_widget), trailing = "›") { onAddWidget(); onDismiss() }

        MenuGroupLabel(stringResource(R.string.app_options_group_app))
        if (showHomeOptions) {
            MenuItem(stringResource(R.string.app_options_rename)) { onRename() }
        }
        MenuItem(stringResource(R.string.app_options_hide)) { onHide(); onDismiss() }
        MenuItem(stringResource(R.string.app_options_info)) { onInfo(); onDismiss() }
        MenuItem(stringResource(R.string.app_options_uninstall), destructive = true) { onUninstall(); onDismiss() }
    }
}

/** Small uppercase label opening a group inside a menu. */
@Composable
private fun MenuGroupLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 2.dp),
    )
}

/** A menu row with a switch on the right; the whole row toggles it. */
@Composable
private fun MenuSwitchItem(
    text: String,
    checked: Boolean,
    enabled: Boolean = true,
    secondary: String? = null,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickableText(onToggle) else Modifier)
            .padding(horizontal = 28.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            )
            if (secondary != null) {
                Text(secondary, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
            }
        }
        Switch(checked = checked, onCheckedChange = { onToggle() }, enabled = enabled, colors = minimalSwitchColors())
    }
}
