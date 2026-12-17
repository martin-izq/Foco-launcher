# Foco — an intentional-use Android launcher

A text-only, OLED-black Android launcher built with **Kotlin + Jetpack Compose**. No icons,
no grid to fill — just the apps you need, and real friction against the ones you don't.
Everything is local: no accounts, no analytics, no ads, no network calls of its own.

> UI language follows the system locale (English and Spanish included), and can be overridden
> per app in Android Settings on API 33+.

## Features

### Home
- **Text-only home**: large clock, date and optional battery. No icons.
- **Reorderable favorites**, with per-app **rename** (renames apply to favorites only) and **hide**.
- **Customization**: clock/date/favorites size, alignment, vertical position, AMOLED dark or
  light theme, and a free **accent color** (presets or a full picker).
- The **back button** never leaves the launcher — it returns home.

### Gestures
Three functions — widgets, quick launch and the app drawer — are freely assigned to the three
free directions (**left / right / up**); "down" is always the notification shade.
- **Alphabetical app drawer** with live **search** (Enter opens the first result, falling back
  to web / Play Store) and an optional **A–Z scrubber** of configurable touch width.
- **Real third-party widgets** hosted via `AppWidgetHost`: add, reorder and resize height,
  within the range each widget actually declares.
- **Quick launch**: one configurable app, one swipe.
- Swipe down expands notifications; double tap locks the screen (both need the accessibility
  service).

### Focus mode
- **Friction**: mark apps as *distracting* and a full-screen pause with a countdown appears
  before they open, showing today's usage and its share of your screen time.
- **Daily limits** per app, enforced both on open **and during use**, with a courtesy heads-up
  before the cut.
- **Scheduled sessions** (time ranges by weekday) and **manual focus** (25/50 min or open-ended)
  from a chip on the home screen.
- **Strict mode**: a focus with a fixed end can't be exited early.
- **Do Not Disturb** switched on for the duration of a focus.
- **Phone-wide enforcement**: with the accessibility service on, blocks apply to apps opened
  from anywhere, not just from Foco.

### Screen Time
Total time today, **unlock count**, a **7-day chart** and a **per-app ranking**.
Optional **notification badges** (counts only, never content).

## Tech stack

- **Kotlin** 2.0.21 · **Jetpack Compose** (BOM 2024.12.01) · **Material 3**
- MVVM with a single `Activity`; `LauncherViewModel` exposes one `StateFlow<LauncherUiState>`
  built by `combine()`-ing the repositories
- **DataStore Preferences** for settings; **kotlinx.serialization** (JSON) for complex types
- `AppWidgetHost` for third-party widgets
- A minimal `AccessibilityService` (`canRetrieveWindowContent="false"`) and an optional
  `NotificationListenerService`
- `compileSdk` 36 · `minSdk` 26 · `targetSdk` 36 · JDK 17 · AGP 8.13.2 · Gradle 8.13

## Architecture

```
PackageManager     ──► AppRepository        ──┐
DataStore          ──► SettingsRepository   ──┤
DataStore          ──► WidgetsRepository    ──┼─► LauncherViewModel ─► UI (Compose)
UsageStatsManager  ──► UsageStatsRepository ──┘      (LauncherUiState)
```

`LauncherRoot` builds its pagers from the gesture assignment: horizontal screens are pages of
an outer `HorizontalPager`, and a screen assigned "up" wraps home in a nested `VerticalPager`.
Screen Time and Settings are modal overlays. `data/FocusGate.kt` holds the single block
decision (session → limit → friction), shared by the launcher and the system-wide guard.

See [CLAUDE.md](CLAUDE.md) for the detailed design notes and the reasoning behind the
non-obvious parts (widget sizing, gesture arbitration, the guard's session model).

## Building

```bash
./gradlew assembleDebug     # debug APK
./gradlew installDebug      # install on a connected device
./gradlew bundleRelease     # signed AAB for Play (needs keystore.properties, see below)
```

Release signing reads `keystore.properties` at the project root (git-ignored). Copy
`keystore.properties.template` and fill it in; without it the release build stays unsigned.
There are no automated tests in this project.

## After installing

1. **Set it as the default launcher**: press Home and choose *Foco*, or *Settings → Set as
   default launcher*.
2. **Usage access** (optional): *Settings → Permissions → Usage access*. Required for Screen
   Time and for daily limits — a special permission the system won't grant automatically.
3. **Accessibility service** (optional): powers the notification/lock gestures and phone-wide
   block enforcement. It reads only which app is in the foreground, never screen content.
4. **Notification access** (optional): unread count badges. Counts only.
5. **Do Not Disturb access** (optional): to silence notifications during a focus.

## Privacy

Foco collects nothing and has no `INTERNET` permission. See [PRIVACY.md](PRIVACY.md).

## Project structure

```
app/src/main/java/com/martin/foco/
├── MainActivity.kt            # Compose host; HOME/back/resume; widget host lifecycle
├── BlockActivity.kt           # full-screen block shown over a restricted app
├── LauncherViewModel.kt       # combined UI state + actions + backup import/export
├── data/                      # AppRepository, SettingsRepository, UsageStatsRepository,
│                              #   WidgetsRepository, FocusGate, FocusSession
├── service/                   # accessibility guard, notification listener, FocusGuard
├── ui/                        # LauncherRoot, HomeScreen, AppDrawer, SettingsScreen,
│   ├── theme/                 #   ScreenTimeScreen, block screens, onboarding
│   └── widgets/               # WidgetController, WidgetScreen, WidgetPicker, sizing
└── util/                      # TimeFormat, NotificationShade, Dnd
```

## Third-party

The Manrope typeface is bundled under the SIL Open Font License — see
[third_party/](third_party/).
