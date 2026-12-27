package com.martin.foco.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlin.random.Random
import kotlinx.coroutines.delay
import com.martin.foco.ui.theme.focusLight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.martin.foco.LauncherUiState
import com.martin.foco.LauncherViewModel
import com.martin.foco.R
import com.martin.foco.service.NotificationAccessibilityService
import com.martin.foco.util.openAccessibilitySettings

private const val STEPS = 4
private const val MAX_FAVORITES = 6

/**
 * First run in four steps that leave the app set up instead of a tour to read: what Foco is → pick
 * up to six favorites → pick your distractions → permissions, each with one line of why. The step
 * count and a ✕ that leaves the setup sit on top; "Next" is the only button. Gestures aren't
 * explained here: the real home teaches them with its edge marks and help line.
 */
@Composable
fun OnboardingScreen(state: LauncherUiState, vm: LauncherViewModel, onFinish: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var favorites by rememberSaveable { mutableStateOf(listOf<String>()) }
    var distractions by rememberSaveable { mutableStateOf(listOf<String>()) }
    val next = { if (step < STEPS - 1) step++ else onFinish() }
    BackHandler(enabled = step > 0) { step-- }

    // The welcome in one gesture: the noise dims and the focus light comes on. It leaves with step 1.
    var quiet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(900); quiet = true }
    val light = focusLight
    val glow by animateFloatAsState(if (step == 0 && quiet) 0.24f else 0f, tween(1800), label = "glow")

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(light.copy(alpha = glow), Color.Transparent),
                        center = Offset(size.width / 2f, 0f),
                        radius = size.height * 0.6f,
                    )
                )
            }
            .stableStatusBarsPadding(),
    ) {
        StepHeader(step, onClose = if (step < STEPS - 1) onFinish else null)
        val pauseTag = stringResource(R.string.onboarding_dist_tag)
        Column(Modifier.weight(1f).fillMaxWidth()) {
            when (step) {
                0 -> WelcomeStep(state.visibleApps.map { it.originalLabel }, quiet)
                1 -> PickStep(
                    title = stringResource(R.string.onboarding_fav_title),
                    body = stringResource(R.string.onboarding_fav_body, MAX_FAVORITES),
                    state = state,
                    picked = favorites,
                    max = MAX_FAVORITES,
                    tag = { (favorites.indexOf(it) + 1).toString() },
                    onPicked = { favorites = it },
                )
                2 -> PickStep(
                    title = stringResource(R.string.onboarding_dist_title),
                    body = stringResource(R.string.onboarding_dist_body),
                    state = state,
                    picked = distractions,
                    max = null,
                    tag = { pauseTag },
                    tagColor = focusLight,
                    onPicked = { distractions = it },
                )
                else -> PermissionsStep(vm)
            }
        }

        // Footer: one action that says what it takes with it. With nothing picked it just moves on.
        Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp).padding(top = 12.dp, bottom = 28.dp)) {
            val label = when (step) {
                1 -> if (favorites.isEmpty()) stringResource(R.string.onboarding_next)
                     else stringResource(R.string.onboarding_next_n, favorites.size)
                2 -> if (distractions.isEmpty()) stringResource(R.string.onboarding_next)
                     else stringResource(R.string.onboarding_next_n, distractions.size)
                STEPS - 1 -> stringResource(R.string.common_done)
                else -> stringResource(R.string.onboarding_next)
            }
            FilledPill(label, Modifier.fillMaxWidth()) {
                when (step) {
                    1 -> if (favorites.isNotEmpty()) vm.addFavorites(favorites)
                    2 -> if (distractions.isNotEmpty()) vm.addDistracting(distractions)
                }
                next()
            }
        }
    }
}

/** "1 / 4" and the way out. [onClose] null (last step) leaves only the count. */
@Composable
private fun StepHeader(step: Int, onClose: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(start = 28.dp, end = 12.dp, top = 4.dp).height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${step + 1} / $STEPS",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f),
        )
        if (onClose != null) {
            CloseButton(stringResource(R.string.onboarding_skip), onClose)
        }
    }
}

/**
 * The phone's own noise: every installed app's name as one wall of text, which goes quiet under the
 * title. It's the user's phone, not an illustration, and it's what Foco does.
 */
@Composable
private fun ColumnScope.WelcomeStep(names: List<String>, quiet: Boolean) {
    val noise by animateFloatAsState(if (quiet) 0.13f else 0.75f, tween(1800), label = "noise")
    val wall = remember(names) { names.shuffled(Random(7)).take(80).joinToString("   ") }
    Text(
        wall,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light, lineHeight = 38.sp),
        color = MaterialTheme.colorScheme.onBackground,
        overflow = TextOverflow.Clip,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .clipToBounds()
            .graphicsLayer { alpha = noise }
            .clearAndSetSemantics {}
            .padding(horizontal = 28.dp),
    )
    Spacer(Modifier.height(28.dp))
    StepTitle(stringResource(R.string.onboarding_p1_title))
    Spacer(Modifier.height(24.dp))
}

/**
 * An app name set like on the home. Picked = lit, with a [tag] saying what that means (its place on
 * the home, or that it gets a pause), so the state never rests on brightness alone.
 */
@Composable
private fun PickRow(label: String, on: Boolean, tag: String?, tagColor: Color, enabled: Boolean, onToggle: () -> Unit) {
    val color by animateColorAsState(
        if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.secondary,
        label = "pick",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .toggleable(on, interactionSource = null, indication = null, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 28.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Light),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (tag != null) {
            Text(tag, style = MaterialTheme.typography.labelLarge, color = tagColor.takeOrElse { MaterialTheme.colorScheme.secondary })
        }
    }
}

/** A title, one line of why, and the apps to pick from (ranked by use, or socials first by name). */
@Composable
private fun ColumnScope.PickStep(
    title: String,
    body: String,
    state: LauncherUiState,
    picked: List<String>,
    max: Int?,
    tag: (String) -> String,
    tagColor: Color = Color.Unspecified,
    onPicked: (List<String>) -> Unit,
) {
    StepTitle(title)
    StepBody(body)
    Spacer(Modifier.height(12.dp))
    val apps = remember(state.visibleApps, state.usage) { rankForDistraction(state.visibleApps, state) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        items(apps, key = { it.packageName }) { app ->
            val on = app.packageName in picked
            PickRow(app.originalLabel, on, if (on) tag(app.packageName) else null, tagColor, enabled = on || max == null || picked.size < max) {
                onPicked(if (on) picked - app.packageName else picked + app.packageName)
            }
        }
    }
}

/**
 * Each permission with one line of what Foco uses it for. Accessibility keeps its honest
 * declaration and stays optional; Foco works without any of them.
 */
@Composable
private fun PermissionsStep(vm: LauncherViewModel) {
    val context = LocalContext.current
    fun isDefault(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName
    }
    var launcher by remember { mutableStateOf(isDefault()) }
    var usage by remember { mutableStateOf(vm.hasUsagePermission()) }
    var a11y by remember { mutableStateOf(NotificationAccessibilityService.isActive()) }
    // Re-check on return from system settings, so a just-granted permission shows at once.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                launcher = isDefault()
                usage = vm.hasUsagePermission()
                a11y = NotificationAccessibilityService.isActive()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    fun open(action: String) = runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        StepTitle(stringResource(R.string.onboarding_p6_title))
        StepBody(stringResource(R.string.onboarding_p6_body))
        Spacer(Modifier.height(20.dp))
        PermissionItem(
            stringResource(R.string.onboarding_perm_launcher),
            stringResource(R.string.onboarding_perm_launcher_body),
            launcher,
        ) { open(Settings.ACTION_HOME_SETTINGS) }
        PermissionItem(
            stringResource(R.string.onboarding_perm_usage),
            stringResource(R.string.onboarding_perm_usage_body),
            usage,
        ) { open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }
        PermissionItem(
            stringResource(R.string.onboarding_perm_a11y),
            stringResource(R.string.onboarding_perm_a11y_body),
            a11y,
        ) { openAccessibilitySettings(context) }
    }
}

@Composable
private fun PermissionItem(title: String, body: String, granted: Boolean, onEnable: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (granted) Modifier else Modifier.clickableText(onEnable))
            .padding(horizontal = 28.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
            Text(body, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (granted) "✓" else stringResource(R.string.onboarding_enable) + " ›",
            style = MaterialTheme.typography.labelLarge,
            color = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
private fun StepTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Light, letterSpacing = (-0.8).sp),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 28.dp),
    )
}

@Composable
private fun StepBody(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(horizontal = 28.dp).padding(top = 10.dp),
    )
}
