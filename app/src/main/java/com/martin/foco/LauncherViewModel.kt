package com.martin.foco

import com.martin.foco.util.folded
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.martin.foco.data.AppInfo
import com.martin.foco.data.AppRepository
import com.martin.foco.data.FocusSession
import com.martin.foco.data.LauncherSettings
import com.martin.foco.data.SettingsRepository
import com.martin.foco.data.gated
import com.martin.foco.data.UsageSnapshot
import com.martin.foco.data.UsageStatsRepository
import com.martin.foco.data.WidgetPlacement
import com.martin.foco.data.WidgetsRepository
import com.martin.foco.service.FocusGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Backups are read leniently: a backup written by an older build carries keys for preferences that
 * no longer exist (the drawer title/top-space customization, for one), and the strict parser would
 * reject the whole file over them.
 */
private val backupJson = Json { ignoreUnknownKeys = true }

/** Everything a backup carries: preferences + placed widgets (entitlement is @Transient, never exported). */
@Serializable
data class BackupData(
    val settings: LauncherSettings,   // no default: any other JSON would pass for an empty backup and wipe everything
    val widgets: List<WidgetPlacement>? = null,   // null = not in the file, leave the current ones
)

data class LauncherUiState(
    val settings: LauncherSettings = LauncherSettings(),
    val allApps: List<AppInfo> = emptyList(),
    val visibleApps: List<AppInfo> = emptyList(),
    val favoriteApps: List<AppInfo> = emptyList(),
    val usage: UsageSnapshot = UsageSnapshot(),
    val widgets: List<WidgetPlacement> = emptyList(),
)

class LauncherViewModel(app: Application) : AndroidViewModel(app) {

    private val appRepo = AppRepository(app)
    private val settingsRepo = SettingsRepository(app)
    private val usageRepo = UsageStatsRepository(app)
    private val widgetsRepo = WidgetsRepository(app)

    private val allAppsFlow = MutableStateFlow<List<AppInfo>>(emptyList())
    private val usageFlow = MutableStateFlow(UsageSnapshot())

    /** Event to return home (when HOME is pressed). */
    private val _goHome = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val goHome = _goHome.asSharedFlow()

    val uiState: StateFlow<LauncherUiState> =
        combine(
            allAppsFlow,
            settingsRepo.settings,
            usageFlow,
            widgetsRepo.widgets,
        ) { apps, raw, usage, widgets ->
            // Light pins the Full-only prefs to defaults; the whole app reads the gated view.
            val settings = raw.gated(raw.pro)
            // The drawer shows and sorts by the original name; renames only apply
            // to favorites.
            val visible = apps
                .filter { it.packageName !in settings.hidden }
                .sortedBy { it.originalLabel.folded() }
            val favs = settings.favorites.mapNotNull { pkg ->
                apps.firstOrNull { it.packageName == pkg }
            }
            LauncherUiState(settings, apps, visible, favs, usage, widgets)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LauncherUiState())

    /**
     * The stored settings, before [gated] pins the Full-only ones to their defaults. Only the backup
     * export may read this: exporting the gated view would write defaults for every locked
     * preference, and importing that file back would overwrite the values the user still has.
     *
     * Eager, not [SharingStarted.WhileSubscribed]: nothing collects it, so a lazy flow would hand
     * the export a placeholder.
     */
    private val rawSettings: StateFlow<LauncherSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, LauncherSettings())

    /**
     * False until the first settings value is read from DataStore. Lets the UI avoid flashing the
     * onboarding screen (whose default `onboarded` is false) before real settings load.
     */
    val settingsLoaded: StateFlow<Boolean> =
        settingsRepo.settings
            .map { true }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        refresh()
    }

    /** Reloads the app list and usage stats (call from onResume). */
    fun refresh() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { appRepo.loadApps() }
            allAppsFlow.value = apps
            val snap = withContext(Dispatchers.IO) { usageRepo.snapshot() }
            usageFlow.value = snap
        }
    }

    fun emitGoHome() {
        _goHome.tryEmit(Unit)
    }

    /**
     * Pending "show the focus rules" request (from a pause's "See your focus", possibly in
     * [BlockActivity]). A state, not an event, so a cold start can't drop it before the UI collects.
     */
    val openFocusRequest = MutableStateFlow(false)

    fun hasUsagePermission(): Boolean = usageRepo.hasPermission()

    // --- Actions ---
    // Foco opened this app itself (past its own friction/limit decision), so tell the system-wide
    // guard to skip its next block for it — otherwise the guard would show friction a second time.
    fun launch(app: AppInfo) {
        FocusGuard.grantBridge(app.packageName)
        appRepo.launch(app.packageName)
    }
    fun openAlarms() = appRepo.openAlarms()
    fun openAppInfo(app: AppInfo) = appRepo.openAppInfo(app.packageName)
    fun uninstall(app: AppInfo) = appRepo.requestUninstall(app.packageName)

    fun toggleFavorite(app: AppInfo) { viewModelScope.launch { settingsRepo.toggleFavorite(app.packageName) } }
    fun moveFavorite(app: AppInfo, up: Boolean) { viewModelScope.launch { settingsRepo.moveFavorite(app.packageName, up) } }
    fun setHidden(app: AppInfo, hidden: Boolean) { viewModelScope.launch { settingsRepo.setHidden(app.packageName, hidden) } }
    fun setDistracting(app: AppInfo, v: Boolean) { viewModelScope.launch { settingsRepo.setDistracting(app.packageName, v) } }
    fun addDistracting(pkgs: Collection<String>) { viewModelScope.launch { settingsRepo.addDistracting(pkgs) } }
    fun addFavorites(pkgs: List<String>) { viewModelScope.launch { settingsRepo.addFavorites(pkgs) } }
    fun rename(app: AppInfo, newName: String) { viewModelScope.launch { settingsRepo.rename(app.packageName, newName) } }
    fun setAppLimit(app: AppInfo, minutes: Int?) { viewModelScope.launch { settingsRepo.setAppLimit(app.packageName, minutes) } }
    fun upsertFocusSession(session: FocusSession) { viewModelScope.launch { settingsRepo.upsertFocusSession(session) } }
    fun removeFocusSession(id: String) { viewModelScope.launch { settingsRepo.removeFocusSession(id) } }
    /** Starts a manual focus now ([minutes] 0 = no end time) and remembers the length for the lamp. */
    fun startManualFocus(minutes: Int) { viewModelScope.launch { settingsRepo.startManualFocus(minutes) } }
    fun setManualFocusUntil(v: Long) { viewModelScope.launch { settingsRepo.setManualFocusUntil(v) } }
    fun setFocusSkipUntil(v: Long) { viewModelScope.launch { settingsRepo.setFocusSkipUntil(v) } }
    fun setShowFocusOnHome(v: Boolean) { viewModelScope.launch { settingsRepo.setShowFocusOnHome(v) } }
    fun setDndInFocus(v: Boolean) { viewModelScope.launch { settingsRepo.setDndInFocus(v) } }
    fun setStrictFocus(v: Boolean) { viewModelScope.launch { settingsRepo.setStrictFocus(v) } }
    fun setEnforceBlocks(v: Boolean) { viewModelScope.launch { settingsRepo.setEnforceBlocks(v) } }
    fun setSessionIdleMinutes(v: Int) { viewModelScope.launch { settingsRepo.setSessionIdleMinutes(v) } }
    fun setLimitWarnMinutes(v: Int) { viewModelScope.launch { settingsRepo.setLimitWarnMinutes(v) } }

    /** Serializes settings + widgets to JSON (for backup export). */
    fun exportSettingsJson(): String =
        Json.encodeToString(BackupData(rawSettings.value, uiState.value.widgets))

    /**
     * Reads a backup JSON, or null if it isn't one. Accepts the combined format ({settings, widgets})
     * and, for backward compatibility, an older bare-settings backup (no widgets: they stay as they are).
     */
    fun parseBackup(json: String): BackupData? =
        runCatching { backupJson.decodeFromString<BackupData>(json) }.getOrNull()
            // Every field has a default here, so check it's really ours: "onboarded" is in every export.
            ?: json.takeIf { "\"onboarded\"" in it }
                ?.let { runCatching { backupJson.decodeFromString<LauncherSettings>(it) }.getOrNull() }
                ?.let { BackupData(it) }

    fun importBackup(backup: BackupData) {
        viewModelScope.launch {
            settingsRepo.importSettings(backup.settings)
            backup.widgets?.let { widgetsRepo.replaceAll(it) }
        }
    }

    fun setShowClock(v: Boolean) { viewModelScope.launch { settingsRepo.setShowClock(v) } }
    fun setShowDate(v: Boolean) { viewModelScope.launch { settingsRepo.setShowDate(v) } }
    fun setShowBattery(v: Boolean) { viewModelScope.launch { settingsRepo.setShowBattery(v) } }
    fun setShowScreenTimeHome(v: Boolean) { viewModelScope.launch { settingsRepo.setShowScreenTimeHome(v) } }
    fun setFrictionEnabled(v: Boolean) { viewModelScope.launch { settingsRepo.setFrictionEnabled(v) } }
    fun setFrictionSeconds(v: Int) { viewModelScope.launch { settingsRepo.setFrictionSeconds(v) } }
    fun setAmoled(v: Boolean) { viewModelScope.launch { settingsRepo.setAmoled(v) } }
    fun setAccentColor(v: Int) { viewModelScope.launch { settingsRepo.setAccentColor(v) } }
    fun setClockSize(v: Int) { viewModelScope.launch { settingsRepo.setClockSize(v) } }
    fun setDateSize(v: Int) { viewModelScope.launch { settingsRepo.setDateSize(v) } }
    fun setFavoritesSize(v: Int) { viewModelScope.launch { settingsRepo.setFavoritesSize(v) } }
    fun setFavoritesSpacing(v: Int) { viewModelScope.launch { settingsRepo.setFavoritesSpacing(v) } }
    fun setHomeAlign(v: Int) { viewModelScope.launch { settingsRepo.setHomeAlign(v) } }
    fun setVerticalPos(v: Int) { viewModelScope.launch { settingsRepo.setVerticalPos(v) } }
    fun setClockOpensAlarms(v: Boolean) { viewModelScope.launch { settingsRepo.setClockOpensAlarms(v) } }
    fun setHideStatusBar(v: Boolean) { viewModelScope.launch { settingsRepo.setHideStatusBar(v) } }
    fun setShowNotificationBadges(v: Boolean) { viewModelScope.launch { settingsRepo.setShowNotificationBadges(v) } }
    fun setGestureDir(item: Int, dir: Int) { viewModelScope.launch { settingsRepo.setGestureDir(item, dir) } }
    fun setAppDrawerSize(v: Int) { viewModelScope.launch { settingsRepo.setAppDrawerSize(v) } }
    fun setAppDrawerAlign(v: Int) { viewModelScope.launch { settingsRepo.setAppDrawerAlign(v) } }
    fun setAlphabetIndex(v: Boolean) { viewModelScope.launch { settingsRepo.setAlphabetIndex(v) } }
    fun setScrubberWidth(v: Int) { viewModelScope.launch { settingsRepo.setScrubberWidth(v) } }
    fun setSearchBarBottom(v: Boolean) { viewModelScope.launch { settingsRepo.setSearchBarBottom(v) } }
    fun setQuickLaunchPackage(pkg: String?) { viewModelScope.launch { settingsRepo.setQuickLaunchPackage(pkg) } }
    fun setOnboarded(v: Boolean) { viewModelScope.launch { settingsRepo.setOnboarded(v) } }
    fun countHomeOpen() { viewModelScope.launch { settingsRepo.countHomeOpen() } }
    fun setPro(v: Boolean) { viewModelScope.launch { settingsRepo.setPro(v) } }
    fun launchByPackage(pkg: String) {
        FocusGuard.grantBridge(pkg)
        appRepo.launch(pkg)
    }

    // --- Widgets ---
    fun addWidget(placement: WidgetPlacement) { viewModelScope.launch { widgetsRepo.add(placement) } }
    fun removeWidget(appWidgetId: Int) { viewModelScope.launch { widgetsRepo.remove(appWidgetId) } }
    fun setWidgetHeight(appWidgetId: Int, heightDp: Int) { viewModelScope.launch { widgetsRepo.setHeight(appWidgetId, heightDp) } }
    fun moveWidget(appWidgetId: Int, up: Boolean) { viewModelScope.launch { widgetsRepo.move(appWidgetId, up) } }
}
