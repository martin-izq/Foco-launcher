# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Comandos de desarrollo

```bash
# Compilar APK de debug
./gradlew assembleDebug

# Compilar APK de release
./gradlew assembleRelease

# Instalar directamente en dispositivo/emulador conectado
./gradlew installDebug

# Limpiar artefactos de build
./gradlew clean
```

No hay tests automatizados en el proyecto (ni unitarios ni de instrumentación).

## Arquitectura

**Foco** es un launcher de Android minimalista (sin íconos, solo texto) escrito en Kotlin + Jetpack Compose. Sigue MVVM con un único Activity y navegación por overlays modales, sin back stack de Fragments.

### Flujo de datos

```
PackageManager     ──► AppRepository        ──┐
DataStore          ──► SettingsRepository   ──┤
DataStore          ──► WidgetsRepository    ──┼─► LauncherViewModel (LauncherUiState) ──► UI
UsageStatsManager  ──► UsageStatsRepository ──┘
```

`LauncherViewModel` combina los 4 flows en un único `StateFlow<LauncherUiState>` mediante `combine()`. Toda mutación pasa por métodos públicos del ViewModel (lanzar app, alternar favorito, ocultar, renombrar, agregar/mover/redimensionar widget, etc.).

### Estructura de la UI

**Gestos configurables (asignación libre).** Tres funciones —widgets, acceso rápido y app drawer— se reparten las tres direcciones libres desde el inicio (**izquierda / derecha / arriba**); "abajo" queda siempre para el panel de notificaciones. `SettingsRepository` guarda `widgetsDir`, `quickLaunchDir` y `drawerDir` (0=izq, 1=der, 2=arriba) forzados a ser una permutación de `{0,1,2}`; `setGestureDir(item, dir)` intercambia si la dirección ya estaba ocupada.

`LauncherRoot` arma los pagers dinámicamente según esa asignación:
- **`WidgetScreen`** (widgets de terceros vía `AppWidgetHost`) y **`AppDrawer`** (lista alfabética + búsqueda) son *pantallas*; se ubican en la dirección asignada.
- El **acceso rápido** no es una página: es un gesto en `HomeScreen` (deslizar hacia `quickLaunchDir`) que lanza una app configurable.
- Las pantallas horizontales (izq/der) van como páginas del `HorizontalPager` externo `[izq?, Home, der?]`; si una pantalla está "arriba", `HomeScreen` se envuelve en un `VerticalPager` anidado `[Home, pantalla]`.
- `HomeScreen` dibuja dos marcas finas en los bordes y, durante los primeros 7 días o 20 aperturas (`gestureHintSince`/`gestureHintOpens`, `@Transient`, fuera del backup), una línea de ayuda «‹ izq · ⌃ arriba · der ›» que se arma con `gestureNameAt()` sobre la asignación actual. El mismo helper alimenta el mini diagrama de gestos de Ajustes.
- `HomeScreen` (`quickLaunchDir`) captura el swipe hacia el lado del acceso rápido; ese lado nunca tiene página, así que el pager no lo consume.
- Ambos pagers usan `beyondViewportPageCount = 1` para mantener vivas las `AppWidgetHostView` (si no, se desanclan y quedan invisibles al volver).

Sobre el pager se superponen 3 overlays controlados por flags locales en `LauncherRoot`:
- `ScreenTimeScreen`: estadísticas de uso (requiere permiso especial)
- `SettingsScreen`: preferencias + gestión de apps ocultas
- `YourFocusScreen` (**«Tu foco»**, `ui/YourFocusScreen.kt`): el centro del modo foco. Ahora (foco en curso con barra o próxima sesión; tocar abre `FocusControlScreen`), distracciones (marcadas o con límite, con su regla y el uso de hoy; tocar abre el menú de la app), sesiones (editor + switch, ambos con `ReleaseGate`) y «Agregar distracciones» (`AppChecklistDialog`, solo agrega). Entradas: primera fila del hub de Ajustes, Tiempo de pantalla, toque largo en el reloj y el «Ver tu foco» de las pausas. Las reglas finas (fricción, `enforceBlocks`, estricto, DND) siguen en Ajustes › Modo foco, enlazadas como «Más reglas del foco». `yourFocusBack` recuerda a qué overlay volver.

El menú de cada app (`AppOptionsSheet`) va en tres grupos con etiqueta: Foco (Distracción con switch, Límite diario), Inicio (Favorita, mover, Agregar widget → `WidgetPicker` con la búsqueda precargada) y App (renombrar, ocultar, info, desinstalar). El encabezado muestra el uso de hoy si es distracción o tiene límite.

En el primer arranque, `LauncherRoot` muestra `OnboardingScreen` en vez del pager mientras `settings.onboarded` sea false (4 pasos que configuran: qué es Foco → hasta 6 favoritas → distracciones → permisos con una línea de para qué, incluido ponerlo como inicio; «Siguiente», puntos y «Saltar» en cada paso. Las listas usan `rankForDistraction`: por uso si hay permiso, si no por nombre con redes arriba. Los gestos no se explican ahí: los enseña el inicio. Si se saltea todo, el inicio vacío ofrece «Elegir favoritas»). Se gatea con `vm.settingsLoaded` (StateFlow que pasa a true tras la primera lectura de DataStore) para no mostrar un flash del onboarding antes de que carguen los settings reales.

### Internacionalización (i18n)

Todos los textos visibles están en recursos: `res/values/strings.xml` (inglés, idioma por defecto) y `res/values-es/strings.xml` (español). Android elige el idioma según el locale del SO. **No agregar literales de UI en el código**: usar `stringResource(R.string.…)` (o `context.getString` fuera de composables) y añadir la clave en ambos `strings.xml`. La fecha del inicio y los días del gráfico de Screen Time usan `Locale.getDefault()`.

### Datos persistidos (DataStore)

`SettingsRepository` (`launcher_settings`) gestiona las preferencias vía DataStore Preferences:
- `favorites`: lista ordenada (separada por `\n`)
- `hidden` / `distracting`: conjuntos de package names
- `renames`: `Map<String, String>` serializado como JSON (kotlinx.serialization); **solo aplica a favoritos**, el cajón muestra el nombre original
- `appLimits`: `Map<String, Int>` (package → minutos/día) serializado como JSON; límite de tiempo diario por app
- Booleanos: `showClock`, `showDate`, `showBattery`, `showScreenTimeHome`, `frictionEnabled`, `amoledDark`, `clockOpensAlarms`, `hideStatusBar`, `alphabetIndex`, `searchBarBottom`, `onboarded`
- Direcciones de gestos (permutación de `{0,1,2}` = izq/der/arriba): `widgetsDir`, `quickLaunchDir`, `drawerDir` (la clave legacy `widgets_on_left` se lee solo para migrar)
- Ints (tamaños/alineación/espaciado): `clockSize`, `dateSize`, `favoritesSize`, `homeAlign`, `verticalPos`, `appDrawerSize`, `appDrawerAlign`, `scrubberWidth` (ancho táctil de la guía, dp)
- `frictionSeconds`: Int (segundos de espera de la fricción, 0..30 vía slider; 0 = sin espera)
- `sessionIdleMinutes`: Int (1..30, default 5; ventana de "misma visita" del guard system-wide)
- `limitWarnMinutes`: Int (0..10, default 1; aviso previo antes de que un límite diario corte en pleno uso, 0 = sin aviso)
- `quickLaunchPackage`: String? (app de acceso rápido)

**El entitlement Full va en su propio DataStore (`entitlement`), no en `launcher_settings`.** Las reglas de backup de Android excluyen **archivos, no claves**: con `pro_unlocked` adentro de `launcher_settings`, o el entitlement viajaba al backup de Google (restaurable en otro dispositivo = compra clonada) o había que excluir el archivo entero y tirar a la basura el backup de preferencias del usuario. Separado, `res/xml/data_extraction_rules.xml` (API 31+) y `res/xml/backup_rules.xml` (API ≤30) descartan solo ese. El `@Transient` de `LauncherSettings.pro` es otra cosa: excluye el campo del JSON del backup manual.

**`exportSettingsJson()` lee `rawSettings`, no `uiState`.** El estado de la UI ya pasó por `gated()`, así que exportar desde ahí escribiría los defaults de cada preferencia bloqueada y el import los persistiría, pisando lo que el usuario todavía tenía guardado. `rawSettings` es `SharingStarted.Eagerly` a propósito: nadie lo colecta, y uno lazy le entregaría al export el valor inicial vacío.

`WidgetsRepository` (`launcher_widgets`, separado) persiste la lista de `WidgetPlacement(appWidgetId, heightDp)` como JSON. `WidgetController` (creado en `MainActivity`) aloja el `AppWidgetHost`, hace el binding con consentimiento y cachea las `AppWidgetHostView`.

### Widgets: tamaños, edición y selector

**No imponerle a un widget un alto fuera de lo que declara.** Un widget solo renderiza en las medidas que provee: estirado más allá de su `maxResizeHeight` no hay `RemoteViews` aplicable y muestra su estado de error ("No se puede mostrar el contenido") — era la causa de los widgets rotos. `ui/widgets/WidgetSizing.kt` es la única fuente de verdad: `widgetSizing(info, density, screenHeightDp)` deriva `defaultHeightDp` (desde `targetCellHeight` en API 31+, si no `minHeight`), `minHeightDp`, `maxHeightDp` y `resizable`; `resolve()`/`clamp()` acotan el alto guardado. Ojo: `minHeight`/`min|maxResizeHeight` vienen en **píxeles**, hay que dividirlos por `density`.

**`resizeMode` no bloquea el redimensionado.** Se probó y fue peor: un widget cuyo tamaño recomendado calculamos mal quedaba varado ahí, sin forma de corregirlo. `resizeMode` solo aprieta el **tope por defecto** cuando el widget no declara `maxResizeHeight` (2× su alto natural en vez del 85% de pantalla), suficiente para ajustarlo sin poder estirarlo hasta romperlo. `resizable` sale del **rango** (`max - min`), no del flag: si el widget realmente tiene una sola medida, no hay barra de agarre.

`WidgetScreen` persiste el alto acotado vía un `LaunchedEffect` (migración: cura solo los widgets guardados fuera de rango) y `WidgetHostViewItem` informa el **ancho medido real** (con `onSizeChanged`, no una estimación de pantalla) y solo llama `updateAppWidgetOptions` **cuando el tamaño cambió** (llamarlo en cada frame dispara `onAppWidgetOptionsChanged` y hace parpadear algunos widgets). Medir con `BoxWithConstraints` **no sirve acá**: es un `SubcomposeLayout` y una re-subcomposición reconstruye el `AndroidView`, re-parentando la vista del widget y matando el gesto en curso.

**Widgets con scroll propio: `WidgetFrame` decide a la mitad del `touchSlop`.** El scroll de Compose reclama el gesto al slop completo; si el frame decidiera en ese mismo umbral sería un empate cuyo ganador depende del timing de dispatch — y es lo que hacía que widgets scrolleables (Gmail, agenda) dejaran de scrollear ante cambios cercanos que ni tocaban esta lógica. Con la mitad, el widget siempre pide el gesto primero; un arrastre horizontal lo suelta a tiempo para el pager, que recién arranca al slop completo.

**Edición.** La pantalla no tiene botones: un **long-press en cualquier parte** abre un `MinimalMenu` con "Agregar widget" / "Editar widgets". En modo edición aparece "Listo" en el encabezado (atrás también sale).

**Nada del modo edición cambia el layout.** Todo va *superpuesto* dentro del recuadro del widget, nunca alrededor: si suma alto, la página se corre y hay que adivinar dónde van a quedar los widgets al salir. Por eso la **barra de agarre** del alto se ancla al borde inferior *dentro* del widget (target de 44 dp a lo ancho, chip visible chico sobre un scrim para que se lea encima del contenido), y mover/quitar viven detrás de un **long-press sobre el widget** (otro `MinimalMenu`) en vez de una fila de botones ↑/↓/Quitar, que sumaba muchísimo alto. Ese detector de taps sí puede ir en una capa Compose encima del widget, porque en modo edición el widget ya está inerte por `blockTouches`.

El long-press se detecta en Compose (`Modifier.onLongPress`) observando la fase **`Initial` sin consumir**: así los taps siguen llegando al widget, y si el scroll o el arrastre de la barra reclaman el puntero se aborta. Hacerlo con un `GestureDetector` dentro de `WidgetFrame` **no funciona**: cuando Compose se queda con el gesto la `View` deja de recibir eventos, nunca ve el movimiento que cancelaría el long press y entra a modo edición con solo scrollear. El corte real es el `touchSlop`. Aparte, `blockTouches` en `WidgetFrame` evita que el widget reaccione mientras se edita o hay un menú encima (si no, se come el tap que abrió el menú), pero deja caer el gesto a Compose para que la página siga scrolleando.

**Selector.** `WidgetPicker` carga los providers en `Dispatchers.IO` vía `produceState` (hacerlo inline congelaba la pantalla: es una llamada a `PackageManager` por widget), con búsqueda y una miniatura por fila (`loadPreviewImage`, fallback a `loadIcon`) cargada de forma perezosa e independiente para no bloquear el scroll.

### Permiso de uso (`PACKAGE_USAGE_STATS`)

Este permiso **no se puede solicitar con un dialog estándar**; el usuario debe concederlo manualmente en *Ajustes → Privacidad → Aplicaciones con acceso de uso*. `UsageStatsRepository.hasPermission()` usa `AppOpsManager` para verificarlo. Toda la UI de tiempo de pantalla queda bloqueada detrás de este permiso.

El uso de **hoy** (tiempo por app + desbloqueos) se calcula recorriendo el **stream de eventos** (`queryEvents`) y emparejando `MOVE_TO_FOREGROUND`/`MOVE_TO_BACKGROUND`, no con `queryAndAggregateUsageStats`: este último devuelve buckets diarios completos cuyo `totalTimeInForeground` **no está recortado** al rango pedido, así que recién pasada la medianoche seguía informando la sesión completa del día anterior (horas de uso y desbloqueos fantasma). Una sesión abierta antes del inicio de la ventana (cruza medianoche) se cuenta desde `startOfDay`. El gráfico semanal reusa ese total preciso para hoy y sigue usando el agregado (más barato) para los días completos pasados.

### Pantallas de bloqueo (fricción / límite / foco)

Las tres pantallas de bloqueo comparten `BlockScreen` (`ui/BlockScreen.kt`), un scaffold **fullscreen** con la identidad de la marca: glow ámbar radial desde arriba que **respira** (alpha animado en ciclo ~4 s), kicker en mayúsculas con tracking en `FocusWarm`, nombre de la app en display fina, countdown como número gigante ámbar (`BlockCountdown`, se desvanece al llegar a 0) y jerarquía de acciones invertida — la salida sana (`BlockPrimaryAction`, píldora con borde) es la prominente y "Abrir igual" (`BlockQuietAction`) es texto silencioso deshabilitado hasta el fin del countdown. Incluye `BackHandler` (atrás = descartar).

**La espera *revela* la escapatoria, no la habilita** (`BlockReveal` en `BlockScreen.kt`, con `rememberBlockCountdown`). Mientras corre el countdown no hay nada que tocar salvo el número y la acción conservadora, calma, abajo; al llegar a 0 el número se disuelve, la conservadora **sube** al lugar del contador y la escapatoria aparece, callada, donde estaba la otra. Un botón de escape deshabilitado desde el segundo cero convierte la espera en una cuenta regresiva *hacia* él. La usan dos pantallas con los roles cambiados de lugar: `FrictionDialog` (conservar = "ahora no", escape = abrir igual) y `ConfirmReleaseScreen` (conservar = dejar la traba, escape = el cambio que la afloja).

- `FrictionDialog` (`ui/FrictionDialog.kt`): al abrir apps "distractoras" si `frictionEnabled = true`. Muestra tiempo de uso del día en la app, su % del tiempo de pantalla total (`totalTodayMs`, opcional) y countdown configurable (3/5/10 s). La **frase de la pausa rota** (`ui/FrictionMessages.kt`): un mensaje fijo deja de leerse a los pocos días, así que hay tres sets (`friction_lines_calm|mid|direct` en ambos `strings.xml`) y el **tono escala con `usedTodayMs`** (calmo <20 min, intermedio 20-60, directo 1 h+; sin permiso de uso siempre calmo). La elección usa una *shuffle bag* en memoria del proceso (`FrictionMessages.next`) —se recorre todo el set antes de repetir, y una bolsa nueva nunca abre con la última frase mostrada—, compartida por `LauncherRoot` y `BlockActivity`; no se persiste (perderla sólo re-baraja, y no cuesta I/O al abrir la app).
- `LimitReachedDialog` (`ui/FocusLimit.kt`): límite diario alcanzado; **bloqueo firme** — sin countdown ni "Abrir igual", la app no se puede abrir hasta el día siguiente. **Decidido a propósito (dic-2026)**: se evaluó volverlo un freno suave con la pausa de 15 s, pero el watcher en vivo del servicio lo volvería a cortar en loop y habría que tocar el servicio; se mantiene firme y los textos dicen «se libera mañana».
- `LimitWarningDialog` (`ui/FocusLimit.kt`): aviso previo al corte del límite. No es un bloqueo (la app sigue viva detrás): número gigante con los minutos restantes —**estático**, porque mientras esta pantalla está arriba la app está pausada y su uso no corre—, "Salir ahora" prominente y "Seguir usándola" como acción silenciosa (esa vuelta va con bridge para que el guard no la lea como apertura nueva).
- `FocusBlockDialog` (`ui/FocusSessions.kt`): bloqueo firme durante sesión de foco; sin countdown ni escape.

**Toda pausa dice cuándo termina.** `FocusPauseDetails` (en `FocusSessions.kt`) muestra «Foco hasta las HH:MM», un anillo con lo que falta, el nombre de la sesión y «Hasta las HH:MM de hoy», a partir de `LauncherSettings.focusNow()` (`data/FocusGate.kt` → `FocusNow`: sesión programada primero, si no el foco manual; `manualFocusStart` se estampa al iniciar para poder dibujar el anillo). La usan `FocusBlockDialog` y la variante estricta de `FocusControlScreen`. Las pausas firmes (foco, límite, estricta) terminan en `PauseExits`: «Ver tu foco» (pastilla fantasma) + «Volver al inicio». «Ver tu foco» desde `BlockActivity` abre `MainActivity` con `EXTRA_OPEN_FOCUS` → `vm.openFocusRequest` (un `StateFlow`, no un evento, para que un arranque en frío no lo pierda). `BlockActivity` lee los settings del DataStore en vez de recibirlos por extra, así el servicio de accesibilidad y su intent no cambian. Las sesiones tienen `name` opcional (default `""`).

Se usan idénticas desde `LauncherRoot` (choke point) y `BlockActivity` (guard system-wide; el servicio pasa `totalTodayMs` por extra). `TimeLimitDialog` (picker de límite) sigue siendo un `MinimalDialog` común, pero con la misma pieza de elección que `FocusControlScreen`: número gigante (neutro: un límite no es foco) + `MinimalSlider`.

### Modo Foco — límites de tiempo (Fase 2, en progreso)

`ui/FocusLimit.kt` define `TimeLimitDialog` (elegir el límite diario por app, en minutos, desde el menú largo) y `LimitReachedDialog` (bloqueo firme: sin countdown ni "Abrir igual", no se puede reabrir hasta el día siguiente). El límite se verifica en dos momentos: **al abrir** (`onAppClick` de `LauncherRoot` comparando `usage.perAppToday[pkg]` contra `appLimits[pkg]`, con prioridad sobre la fricción; y la transición del guard) y **durante el uso** (watcher del servicio, ver más abajo). **Requiere el permiso de uso** (sin `perAppToday` el límite nunca dispara); la verificación en vivo además necesita el servicio de accesibilidad + `enforceBlocks`.

`data/FocusSession.kt` modela las **sesiones de foco programadas** (`FocusSession`: `start`/`end` en minutos del día, `days` = weekdays 1..7, `enabled`), serializadas como JSON en `focusSessions`. `ui/FocusSessions.kt` tiene el editor (`FocusSessionEditorDialog`, con steppers de ±15 min y chips de días) y `FocusBlockDialog` (firme, informativo).

**Bloqueo agresivo:** `LauncherRoot` tiene un tick por minuto (`nowTick`) y calcula la sesión activa (`activeFocusSession`), `blockedPackages` = las apps distractoras si hay sesión, y `focusUntil` (hora de fin). Ese set se pasa a `HomeScreen` y `AppDrawer`; `AppRow` con `blocked = true` se **grisa**, pero el **tap sí llega**: rutea por `onAppClick` y muestra el `FocusBlockDialog` (mensaje firme "en pausa a propósito", no abre) en vez de lanzar — así no parece un error. El long-press sigue gestionándola. El auto-launch de búsqueda ignora apps bloqueadas, y el acceso rápido se rutea por `onAppClick`. `onAppClick` es el único choke point: orden **sesión de foco (firme)** → límite diario → fricción → lanzar. Además, `HomeScreen` muestra un **chip de foco** (`showFocusOnHome`, default on): tappable para **iniciar foco manual** (25/50 min o indefinido, vía `FocusControlScreen`: **empezar** es una pantalla propia y positiva (`FocusStartScreen`, glow quieto, nombre, minutos con slider, «Hasta las HH:MM» en vivo y «Empezar»), no el scaffold de bloqueo; un foco **activo** sí va sobre `BlockScreen` con `FocusPauseDetails`, y **terminarlo antes de la hora de fin** pasa por la pausa de 15 s (`ReleaseAction.FocusEnd`). Un foco manual sin fin se apaga sin pausa) cuando está inactivo, para **reanudar** una sesión programada salteada, o para **salir** cuando está activo. Con `dndInFocus`, un `LaunchedEffect` pone **No molestar** (`util/Dnd.kt`, `setInterruptionFilter`) mientras el foco está activo y lo saca al terminar; requiere el acceso a No molestar (`ACCESS_NOTIFICATION_POLICY`, concedido por el usuario, sin adb). Con `strictFocus` (**modo estricto/hardcore**), un foco con **fin fijo** (temporizado o sesión programada; nunca indefinido) queda **bloqueado**: `focusLocked` oculta la opción de salir de la pantalla, se deshabilita la opción "hasta que lo apague" al iniciar, y el toggle de modo estricto en Ajustes queda deshabilitado mientras hay un foco bloqueado en curso (para no poder desactivarlo y escapar). El estado combinado se calcula en `LauncherRoot`: `focusActiveNow = scheduledActive || manualActive`, donde `manualActive = now < manualFocusUntil` (epoch; `Long.MAX_VALUE` = indefinido) y `scheduledActive = hay sesión && now >= focusSkipUntil`. "Salir" limpia `manualFocusUntil` y, si era una sesión programada, setea `focusSkipUntil` al fin de esa ventana (la saltea sin desactivar futuras sesiones). `manualFocusUntil`/`focusSkipUntil` son estado transitorio (no se restauran en el import de backup). La UI de Modo Foco vive en una única sección de Ajustes (sesiones + fricción + apps distractoras).

**Bloqueo en todo el sistema (`enforceBlocks`, default on).** La misma decisión de `onAppClick` se extrajo a `data/FocusGate.kt` (`decideBlock(...)` → `BlockDecision` = `Allow`/`FocusBlock`/`LimitReached`/`Friction`, con la prioridad **sesión → límite → fricción**), usada tanto por `LauncherRoot.onAppClick` como por el `NotificationAccessibilityService`. Con `enforceBlocks` y el servicio de accesibilidad activo, el servicio escucha `TYPE_WINDOW_STATE_CHANGED` (solo el **nombre de paquete**, `canRetrieveWindowContent=false`), cachea settings (Flow) + un snapshot de uso (refresco cada 60s), y al detectar la **transición** a una app distractora/limitada (no en navegación interna, vía `currentApp`) lanza `BlockActivity` por encima. `BlockActivity` (tarea propia, `taskAffinity=""`, `excludeFromRecents`) reusa `FocusBlockDialog`/`LimitReachedDialog`/`FrictionDialog`: "volver"/"ahora no" va al home; "abrir igual" (solo fricción) revela la app (el límite diario ya no ofrece esa salida). La coordinación va por `service/FocusGuard`. `showingFor` evita relanzar un bloqueo mientras uno está en pantalla. La **navegación interna** (mismo paquete) nunca dispara (`pkg == currentApp` corta antes). Ese tracker es frágil, así que hay que cuidar qué lo mueve: **el teclado no cuenta como cambio de app**. Tener entrada de launcher no alcanza para descartarlo (Gboard tiene una), así que se filtra contra `InputMethodManager.enabledInputMethodList` (refrescado junto al snapshot de uso). Si una ventana ajena desplaza a `currentApp`, la **siguiente pantalla interna** de la app deja de cumplir `pkg == currentApp` y se lee como apertura nueva — así aparecía fricción al abrir un perfil, escribir un tuit o cerrar una historia sin haber salido nunca de la app.

Para que la fricción sea **una vez por sentada** y no por cada evento de ventana, el guard modela **sesiones por app** (`FocusGuard`): pasar el gate abre una sesión (`openSession`) y mientras esté viva la app no vuelve a bloquear. Un **desvío a un paquete neutro** (una historia/link que abre una custom tab, cualquier app que abriste desde adentro) solo **aparca** la sesión (`parkSession`): sigue viva por `sessionIdleMinutes` (configurable en Ajustes → Modo Foco, default 5 min), así que seguir un link y volver es la misma sentada. **`sessionIdleMinutes` mide tiempo *fuera*, nunca tiempo de uso**: la sesión de la app en primer plano se guarda con vencimiento `IN_USE` (`Long.MAX_VALUE`) y sólo `parkSession` le pone fecha. Cuando `openSession` fijaba `now + idleMs`, la sentada se vencía sola a los 5 minutos de scrollear y era la otra mitad del bug de arriba: tracker desplazado + sesión vencida = fricción en pleno uso. En cambio, llegar al **home de Foco** o cambiar a **otra app vigilada** (distractora o con límite) **termina** la sesión (`endSession`) y la próxima apertura vuelve a friccionar. La decisión de a-dónde-vas se toma al recibir el nuevo paquete (`newIsWatched` → `endSession` del anterior; si no, `parkSession`). Aparte, un **bridge** de un solo uso (`grantBridge`/`consumeBridge`, `BRIDGE_MS = 12 s`) exime la apertura en sí cuando Foco lanza la app o el usuario elige "abrir igual", para que el guard no bloquee ese mismo arranque; al consumirlo (o al volver dentro de la sesión) se llama `openSession`. Al cerrarse el bloqueo, `BlockActivity` re-arma el tracker (`rearmTracker` → `currentApp=null`) para que reentrar cuente como entrada nueva. Sigue sin haber servicio persistente propio: el trabajo va sobre el `AccessibilityService` opcional que el usuario activa.

**Límite diario en vivo (corte durante el uso).** La decisión de arriba solo se toma en la **transición** hacia la app, así que una sentada que arranca por debajo del límite correría sin tope. Para eso el servicio mantiene un **watcher** (`restartLimitWatch`, un `Job` por app en primer plano, arrancado justo después de fijar `currentApp` y por eso común a todos los caminos: bridge, sesión viva o `Allow`): mientras la app con límite esté al frente, cada tick relee el uso real (`UsageStatsRepository.perAppToday()`, la versión barata de `snapshot()` sin el agregado semanal) y compara contra `appLimits[pkg]`. **No lleva un contador propio**: `UsageStatsManager` es la fuente de verdad y deja de acumular solo cuando la app se pausa. El delay es adaptativo y **apunta al próximo evento** (`restante - warnMs` si el aviso todavía no salió, si no `restante`, acotado a 10–60 s): consulta poco cuando falta mucho, pero aterriza *en* el aviso en vez de pisarlo — con un aviso de 1 min contra un tope de 60 s, dormir siempre hasta el corte hacía que el aviso saliera en un punto al azar entre 60 y 0 s antes del bloqueo. No mide con la pantalla apagada (`PowerManager.isInteractive`) ni mientras hay un bloqueo en pantalla. Al agotarse, `fireLimitBlock` llama a `FocusGuard.endSession(pkg)` —**imprescindible**: si la sentada siguiera viva, volver a entrar pasaría por `sessionAlive()` sin re-evaluar— y lanza `BlockActivity` con `LimitReached` (mismo bloqueo firme que al abrir). Cada tick refresca el cache `usageToday`, así que la siguiente apertura ya bloquea de entrada sin esperar el refresco de 60 s. Con `limitWarnMinutes > 0`, `warnOnce` muestra antes el aviso de cortesía (una vez por app por día) — **es una pantalla, no un Toast**: el sistema descarta los toasts de una app en segundo plano con las notificaciones desactivadas (`Suppressing toast from package … by user request`), que es cualquier instalación sin `POST_NOTIFICATIONS`; una pantalla no necesita permiso porque ya lanzamos `BlockActivity` desde ahí. `warnOnce` también toma `showingFor`, sin lo cual el evento de ventana de nuestra propia pantalla resetearía `currentApp` y mataría el watcher antes del corte.

**Aflojar una traba cuesta 15 s (`ui/ConfirmRelease.kt`).** Desmarcar una app o subirle el límite era un toque instantáneo, y nadie entra a Ajustes a desmarcar Instagram con la cabeza fría: entra cuando la quiere abrir. Era la misma puerta que la fricción ya frena, pero sin pausa. Ahora todo cambio que **afloja** pasa por `ConfirmReleaseScreen` —la pantalla de fricción con los roles cambiados (ver `BlockReveal`)—, y **apretar sigue siendo instantáneo y gratis**, porque es la decisión que queremos fácil. La regla: *si el cambio hace que algo se bloquee menos, espera; si bloquea más o igual, va directo.*

- `ReleaseAction` enumera lo que afloja (quitar "distractora", subir/borrar límite, apagar fricción, acortar sus segundos, apagar `enforceBlocks`, apagar `strictFocus`, apagar/borrar/acortar una sesión). **`enforceBlocks` es el que más importa**: sin pausa ahí, el candado sobre "distractora" es decorativo, porque todo se afloja de un toque desde un lugar más cómodo.
- `ReleaseGate` (uno solo, creado en `LauncherRoot`) guarda el cambio pendiente; `ReleaseGateHost` va **último en el Box** para quedar por encima de `SettingsScreen` y del resto de overlays. Su `BackHandler` gana por orden de composición, así que atrás cancela la pausa en vez de volver al hub — el gesto reflejo deja la traba puesta.
- **Quien muestra un diálogo tiene que cerrarlo antes de pedir la pausa**: la pantalla es fullscreen normal y quedaría *debajo* de un `Dialog` de Compose, que vive en su propia ventana. Aplica a `AppOptionsSheet`, el picker de límite y el editor de sesiones.
- Los **15 s no son configurables** a propósito: una espera que se puede bajar se baja a cero el primer día que molesta.
- **Nada se persiste**: es UI pura, sin clave nueva en DataStore, sin migración, sin nada que excluir del backup ni agregar al export. Por eso fue barato.
- El slider de segundos usa `GuardedSlider` (en `SettingsScreen.kt`) + el `onCommit` de `MinimalSlider`: escribe recién al soltar el dedo y sólo pide confirmación si el valor **bajó**. Confirmar en `onChange` preguntaría en cada píxel del arrastre; el `onCancel` del gate devuelve la perilla al valor que sigue guardado.
- Lo que esto **no** resuelve: quien decidió escapar espera 15 segundos. Frena el toqueteo impulsivo, no una decisión tomada. El paso siguiente, si hace falta, es el **cambio diferido** (aflojar se agenda para dentro de 24 h, cancelable en cualquier momento). Y apagar el servicio de accesibilidad desde Ajustes de Android sigue siendo una puerta que no podemos cerrar.
- Es complementario al lock que ya existía: mientras hay un foco activo, "distractora" **no se puede quitar** (`distractingLocked`, `settings_distracting_locked`). La pausa aplica cuando no hay foco corriendo.

### Gestos y accesibilidad

`NotificationAccessibilityService` (servicio de accesibilidad mínimo, activado por el usuario) habilita desplegar el panel de notificaciones (swipe hacia abajo en el inicio) y bloquear la pantalla (doble toque). Los gestos se detectan con `pointerInput` + `awaitEachGesture` en `HomeScreen` (swipe hacia abajo = notificaciones; el resto = acceso rápido si el gesto apunta a `quickLaunchDir`). **Importante:** el lado del acceso rápido no tiene página, así que el dedo se mueve en la dirección **opuesta** a la de revelar una página de ese lado — igual que el pager (una página a la izquierda se revela deslizando el dedo a la derecha), el acceso rápido a la derecha se dispara con dedo a la izquierda y viceversa. Si se invierte esta relación, el gesto de acceso rápido roba la dirección que el pager necesita para llegar a la página del lado opuesto y "se rompe" ese lado. Durante el swipe, el contenido del inicio acompaña el dedo (traslación amortiguada vía `graphicsLayer` + estado `Float`, eje según `quickLaunchDir`) y vuelve con un resorte al soltar. El cajón usa la fase `Initial` para volver al inicio con poca resistencia desde el tope sin robarle el gesto a la guía alfabética; ese volver-al-inicio por swipe solo se activa cuando el cajón está asignado "arriba" (`enableSwipeDownToHome`).

La **guía alfabética** (`AlphabetScrubber` en `AppDrawer.kt`) tiene ancho táctil configurable (`scrubberWidth`), resalta la letra de la sección actual (derivada de `firstVisibleItemIndex`) y muestra una burbuja flotante con la letra mientras se arrastra. El **encabezado del cajón** (`DrawerHeader`) muestra el título fijo localizado (`drawer_default_title`) sobre el offset base de las pantallas con título (`SCREEN_TOP_OFFSET_DP`), y se oculta al buscar. No es configurable: se quitaron el título editable, el toggle de mostrarlo y el espacio superior ajustable.

### Badges de notificaciones

`NotificationService` (`NotificationListenerService`, opcional, activado por el usuario) publica un `StateFlow<Map<String,Int>>` (`counts`) con la cantidad de notificaciones activas *clearables* por paquete — **solo cuenta, nunca contenido**. Con `showNotificationBadges`, `LauncherRoot` lo colecta y pasa `badgeCounts` a `HomeScreen`/`AppDrawer`; `AppRow` muestra un globo con el número (9+ máximo). Se concede en *Ajustes → acceso a notificaciones* (`ACTION_NOTIFICATION_LISTENER_SETTINGS`).

### Componentes de UI compartidos

`Components.kt` se dividió por componente: `AppRow.kt`, `AppOptionsSheet.kt`, `RenameDialog.kt`, `FrictionDialog.kt`, `BlockScreen.kt` y `ScreenHeader.kt`, todos en el paquete `ui`. `Modifiers.kt` expone `clickableText` (clickable sin ripple).

## Stack técnico

- **Kotlin** 2.0.21 · **Jetpack Compose BOM** 2024.12.01 · **Gradle** 8.9
- `compileSdk` 35 · `minSdk` 26 · `targetSdk` 35
- DataStore Preferences 1.1.1 · kotlinx.serialization 1.7.3
- El tema AMOLED dark/light se aplica en runtime sin reiniciar la Activity

## Dirección visual

**"Frío en reposo, cálido en foco."** La app es negro OLED monocromo y quieto; el estado de **foco** introduce una **luz cálida ámbar** (`FocusWarm`/`OnFocusWarm` en `theme/Theme.kt`), usada independientemente del acento elegido: el chip de foco se enciende en ámbar y `HomeScreen` dibuja un glow radial cálido desde arriba (`drawBehind`) mientras el foco está activo. El **ícono** (`ic_launcher_foreground.xml`, gradientes radiales + `ic_launcher_monochrome.xml`) es ese mismo foco encendido. Tipografía como interfaz (sin íconos): display fino y tight, etiquetas en mayúscula con tracking en las secciones de Ajustes. Grises "elegidos" (el modo claro tiene leve sesgo cálido hacia el ámbar). El ámbar **no** es una opción de acento: el preset parecido se cambió por salvia.

**El ámbar es solo foco.** `FocusWarm` se usa para estados de foco (sesión activa, pausas, glow, la marca «en foco» de `AppRow`) y nada más: la pastilla Full (`ProPill`) es neutra (borde `#4A4A4E`), la selección y los chips usan `primary`, el número del límite diario es neutro. En Ajustes lo único cálido es el estado «Activo» del modo foco en el hub. El preset de acento ámbar se reemplazó por salvia **en el mismo índice** (los índices se guardan, mover uno cambiaría el color de otros usuarios).

**Acento.** El setting `accentColor` es un único Int con doble lectura (`accentColorOf` en `theme/Theme.kt`): **≥ 0** indexa los presets de `AccentColors` (0 = monocromo), **< 0 es el color mismo**, un ARGB opaco. No se pisan porque el alfa lleno prende el bit de signo, así que el color libre no necesita segunda clave, ni migración, ni un extra aparte en los intents de `BlockActivity`. `ColorPickerDialog` (`ui/ColorPickerDialog.kt`) elige en toda la gama: campo saturación × brillo sobre una tira de tono, más el hex para valor exacto. `onPrimary` sale de la **luminancia** del acento (no un blanco fijo): con la gama completa, un acento claro necesita texto negro encima.
