# Privacy Policy — Foco

_Last updated: 2026-08-03_

**Foco** is a minimalist Android launcher. This policy explains what it does with
your information. In short: **Foco collects nothing, stores everything on your
device, and sends nothing anywhere.**

## Data we collect

**None.** Foco has no accounts, no analytics, no ads, no trackers, and no network
calls of its own. It does not transmit any data off your device.

## Data stored on your device

All settings (favorites, hidden apps, renamed labels, gestures, focus sessions,
time limits, etc.) are stored **locally** on your device using Android's
DataStore. This data never leaves the device and is removed when you uninstall
the app.

## Permissions and why they are used

- **See installed apps (`QUERY_ALL_PACKAGES`)** — required for any home-screen
  launcher to list and open your apps. The list is used only on-device.
- **Usage access (`PACKAGE_USAGE_STATS`)** — optional. If you grant it, Foco
  shows your screen time and can enforce per-app daily limits. Usage data is read
  on-device and never stored or shared.
- **Accessibility service** — optional. If you enable it, Foco can (a) pull down
  the notification shade (swipe) and lock the screen (double tap), and (b) apply
  the focus blocks, daily limits and friction screens you configured to apps
  opened anywhere on the phone, not only from Foco. For (b) it reads the
  **package name of the app currently in the foreground** and nothing else. The
  service is configured with `canRetrieveWindowContent="false"`, so it is
  technically incapable of reading what is on your screen. Foreground app names
  are held in memory to make the block decision and are never written to disk,
  logged, or transmitted.

- **Notification access (`NotificationListenerService`)** — optional. If you
  enable it, Foco shows a small unread count next to your apps. It reads only
  **how many** clearable notifications each app has — never their title, text,
  sender, or any other content. Nothing is stored or transmitted.
- **Do Not Disturb access (`ACCESS_NOTIFICATION_POLICY`)** — optional. If you
  grant it, Foco can turn Do Not Disturb on during focus sessions and off
  afterwards. Nothing is read or transmitted.
- **Uninstall packages (`REQUEST_DELETE_PACKAGES`)** — lets you uninstall an app
  from the long-press menu, via the standard system dialog.

All permissions are optional except the app list, and the app remains usable
without granting the optional ones.

## Children

Foco is not directed at children and does not knowingly collect any data from
anyone.

## Changes

If this policy changes, the updated version will be posted here.

## Contact

Questions about privacy? Contact the developer at: **pmartin.izq@gmail.com**
