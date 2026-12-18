package com.martin.foco.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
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
 * up to six favorites → pick your distractions → permissions, each with one line of why. Every step
 * has a visible "Next", progress dots and "Skip". Gestures aren't explained here: the real home
 * teaches them with its edge marks and help line.
 */
@Composable
fun OnboardingScreen(state: LauncherUiState, vm: LauncherViewModel, onFinish: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var favorites by rememberSaveable { mutableStateOf(listOf<String>()) }
    var distractions by rememberSaveable { mutableStateOf(listOf<String>()) }
    val next = { if (step < STEPS - 1) step++ else onFinish() }
    BackHandler(enabled = step > 0) { step-- }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .stableStatusBarsPadding()
            .padding(top = 28.dp),
    ) {
        Column(Modifier.weight(1f).fillMaxWidth()) {
            when (step) {
                0 -> WelcomeStep()
                1 -> PickStep(
                    title = stringResource(R.string.onboarding_fav_title),
                    body = stringResource(R.string.onboarding_fav_body, MAX_FAVORITES),
                    state = state,
                    picked = favorites,
                    max = MAX_FAVORITES,
                    onPicked = { favorites = it },
                )
                2 -> PickStep(
                    title = stringResource(R.string.onboarding_dist_title),
                    body = stringResource(R.string.onboarding_dist_body),
                    state = state,
                    picked = distractions,
                    max = null,
                    onPicked = { distractions = it },
                )
                else -> PermissionsStep(vm)
            }
        }

        // Footer: the action names what it does, Skip moves on without saving the step.
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp).padding(top = 12.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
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
            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                if (step < STEPS - 1) BlockQuietAction(stringResource(R.string.onboarding_skip)) { next() }
            }
            StepDots(step, STEPS)
        }
    }
}

@Composable
private fun ColumnScope.WelcomeStep() {
    Spacer(Modifier.weight(1f))
    FocusOrbArt(Modifier.fillMaxWidth().height(180.dp))
    Spacer(Modifier.height(28.dp))
    StepTitle(stringResource(R.string.onboarding_p1_title))
    StepBody(stringResource(R.string.onboarding_welcome_body))
    Spacer(Modifier.weight(1.4f))
}

/** A title, one line of why, and a checklist of apps (ranked by use, or socials first by name). */
@Composable
private fun ColumnScope.PickStep(
    title: String,
    body: String,
    state: LauncherUiState,
    picked: List<String>,
    max: Int?,
    onPicked: (List<String>) -> Unit,
) {
    StepTitle(title)
    StepBody(body)
    Spacer(Modifier.height(12.dp))
    val apps = remember(state.visibleApps, state.usage) { rankForDistraction(state.visibleApps, state) }
    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
        items(apps, key = { it.packageName }) { app ->
            val on = app.packageName in picked
            CheckRow(app.originalLabel, on, enabled = on || max == null || picked.size < max) {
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

/** Progress: a dot per step, the current one stretched. */
@Composable
private fun StepDots(current: Int, total: Int) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        repeat(total) { i ->
            Box(
                Modifier
                    .size(width = if (i == current) 16.dp else 6.dp, height = 6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (i == current) MaterialTheme.colorScheme.onBackground
                        else MaterialTheme.colorScheme.outline
                    ),
            )
        }
    }
}

/** Welcome art: a single point of attention, with rings breathing outward from it. */
@Composable
private fun FocusOrbArt(modifier: Modifier) {
    val onBg = MaterialTheme.colorScheme.onBackground
    val t = rememberInfiniteTransition(label = "orb")
    val ring by t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "ring",
    )
    val core by t.animateFloat(
        0.72f, 1f,
        infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "core",
    )
    Canvas(modifier) {
        val c = center
        val maxR = size.minDimension * 0.44f
        for (i in 0..2) {
            val p = (ring + i / 3f) % 1f
            drawCircle(
                color = onBg.copy(alpha = (1f - p) * 0.4f),
                radius = maxR * p,
                center = c,
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
        drawCircle(onBg, radius = 5.dp.toPx() * core, center = c)
    }
}
