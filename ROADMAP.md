# Roadmap — Foco

**North Star:** Foco no es "otro launcher minimalista", es un **launcher de uso intencional / enfoque**, ético (todo local, sin ads, sin tracking) y pulido. El minimalismo es el medio; el bienestar digital es el diferenciador.

## Fase 0 — Listo para publicar (técnico)
- [x] Rebrand a **Foco** (nombre + ícono de foco minimalista)
- [x] Asignación libre de gestos (widgets / acceso rápido / drawer)
- [x] Mejoras del cajón (encabezado, scrubber configurable, auto-launch)
- [x] Settings reorganizados (secciones colapsables)
- [x] Firma de release (via `keystore.properties`) + R8/`shrinkResources` activados
- [x] **Keystore de release generado** (`foco-release.jks`, git-ignored) — hay que respaldarlo
- [x] Gradle wrapper commiteado (`gradlew` + `gradle-wrapper.jar`)
- [x] `compileSdk`/`targetSdk` **36** (el corte de Play para apps nuevas es el 31-ago-2026)
- [x] **Privacy policy** completa (`PRIVACY.md`, incluye el notification listener) — falta hostearla y poner la URL
- [x] Textos de la ficha en EN/ES + checklist de la Consola (`store-listing/`)
- [ ] Producir los gráficos de la ficha (ícono 512, feature graphic, screenshots)
- [ ] Probar el AAB firmado y minificado en un dispositivo real
- [ ] Subir AAB a la Consola + testing cerrado (12 testers / 14 días)
- [ ] **Data safety** ("no se recopilan datos") + declarar `QUERY_ALL_PACKAGES` y accesibilidad en la Consola
- [ ] **Decidir monetización para 1.0**: liberar todo (sacar el gating) o integrar Play Billing.
      Hoy el CTA del upsell es un no-op fuera de debug — no puede salir así.

## Fase 1 — Retención inmediata: Onboarding
Wizard de primer arranque: bienvenida, poner como launcher por defecto, permisos
opcionales explicados (uso / accesibilidad), tips de uso.
- Flag `onboarded` en settings; deep-links a los ajustes de permisos.
- *Alto impacto, bajo esfuerzo — evita la desinstalación en el primer minuto.*

## Fase 2 — Diferenciador: Modo Foco ⭐
El corazón de la marca, sobre la base de la pantalla de fricción:
- [x] **Límites de tiempo por app** (UsageStats): al superar X min → bloqueo suave.
- [x] **Sesiones programadas** (franjas horarias) que **bloquean** apps distractoras (grisadas + no clickeables).
- [x] **Foco manual** rápido desde el inicio (chip): iniciar 25/50 min o indefinido, y salir (incluso de una sesión programada en curso).
- [x] **No molestar** (DND) durante el foco (permiso concedido por el usuario, sin adb).
- [x] **Modo estricto/hardcore**: un foco con tiempo fijo no se puede cortar hasta terminar.
- ~~Escala de grises~~: descartada — Android no permite forzarla sin `WRITE_SECURE_SETTINGS` (adb), así que no hay forma 100% sin adb.
- Nota: el enforcement es solo-al-lanzar-desde-Foco (sin servicio en background → cero batería). Un bloqueo "duro" (recientes/notificaciones) requeriría un servicio → evaluar batería y política de Play.

## Fase 3 — Paridad: Notificaciones mínimas
- [x] **Badges de no-leídas** en favoritos y cajón (`NotificationService`,
  `NotificationListenerService`; permiso especial concedido por el usuario).
- [ ] Lista/superficie de notificaciones (opcional, más adelante).

## Fase 4 — Búsqueda universal
- [x] Buscar en la **web** y en **Play Store** cuando no hay app que matchee.
- [ ] Contactos (requiere `READ_CONTACTS`) y ajustes.

## Fase 5 — Monetización ética
Tip jar / "supporter" con perk cosmético (temas/acentos, estilos de ícono) vía
Play Billing. Flag `isSupporter`, pantalla de apoyo no invasiva. Sin quitar nada
funcional. Sin ads, sin suscripción agresiva.

## Fase 6 — Pulido / extra
- [x] **Backup/restore** de settings (export/import JSON vía SAF).
- [x] **Colores de acento** (paleta que tiñe primary: badges, resaltados…).
- [ ] Gestos configurables extra.

## Transversal — Reducir riesgo en Play
Minimizar la dependencia del **servicio de accesibilidad** (mayor riesgo de
política) y dejar todos los permisos justificados.

---

**Orden recomendado:** Fase 0 → Fase 1 (onboarding) → Fase 2 (Modo Foco).
