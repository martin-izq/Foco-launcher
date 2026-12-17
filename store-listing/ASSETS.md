# Store assets & Console declarations — checklist

The copy lives in [en-US.md](en-US.md) and [es-ES.md](es-ES.md). This file covers what still
has to be produced by hand (graphics) and answered in the Play Console (declarations).

---

## 1. Graphics to produce

| Asset | Spec | Notes |
|---|---|---|
| **App icon** | 512 × 512 PNG, 32-bit, **no transparency**, ≤ 1 MB | Render the existing adaptive icon on the black background. Android Studio: right-click `res` → *New → Image Asset*, or export `ic_launcher_foreground.xml` over `#000000` at 512 px. The Play icon must be the full square — Play applies its own rounding. |
| **Feature graphic** | 1024 × 500 PNG/JPG, **no transparency** | Shown at the top of the listing. Keep it in brand: OLED black, the warm amber glow, "Foco" in the display face. Assume the middle can be covered by a play button — keep text off-centre. |
| **Phone screenshots** | 2–8, PNG/JPG, each side 320–3840 px, 9:16 portrait | See the shot list below. Upload at least 4. |
| **Tablet screenshots** | 7" and 10", optional | Only if you declare tablet support. See the orientation note in §3. |
| **Promo video** | YouTube URL, optional | Skip for 1.0. |

### Suggested shot list (in this order)

1. **Home** — clock large, 4–5 favourites, focus chip visible. The whole pitch in one image.
2. **Friction screen** — the amber countdown over "Instagram", with today's usage. This is the
   differentiator; it should be shot 2.
3. **Focus control** — the giant minutes number with the slider.
4. **App drawer** — search open, a couple of letters typed, results filtered.
5. **Screen Time** — the 7-day chart plus the per-app ranking.
6. **Widgets screen** — two or three real widgets sized well.
7. **Settings hub** — shows the depth without looking cluttered.

Shoot them on a real device in dark theme with a clean status bar (silence notifications,
full battery, a round time like 9:41). Don't add marketing frames or captions for 1.0 —
plain screenshots suit the product's whole argument better.

---

## 2. Console declarations

- [ ] **Privacy policy URL** — host [PRIVACY.md](../PRIVACY.md) and paste the URL. GitHub Pages
      on this repo is enough.
- [ ] **Data safety** — "No data collected", "No data shared". Foco has no `INTERNET`
      permission, which is the cleanest possible answer here. Say **no** to data collection,
      and answer that data is encrypted in transit / can be deleted → not applicable.
- [ ] **`QUERY_ALL_PACKAGES` declaration** — the permitted use case is
      **"Device search / launcher"**. A launcher must enumerate launchable apps to list and
      open them; there is no narrower API that works.
- [ ] **Accessibility API declaration** — the highest-risk item. See §4.
- [ ] **Content rating questionnaire** — no violence, no user content, no purchases (unless
      billing ships), no data sharing. Should come out "Everyone" / PEGI 3.
- [ ] **Target audience** — 18+ (or 13+). Do **not** include under-13 age bands: that pulls in
      the Families policy and Foco's block features would be read as parental controls.
- [ ] **Ads** — no.
- [ ] **In-app purchases** — depends on whether the Full unlock ships in 1.0.
- [ ] **App category** — *Personalisation*. (Not *Productivity*, and definitely not
      *Parenting* — see the warning below.)
- [ ] **Contact email** — same one as in the privacy policy.

> **Framing warning.** Nothing in the listing should read as *parental control* or
> *monitoring someone else*. Foco restricts the phone of the person holding it, by their own
> choice. Words like "restrict", "monitor" or "control" near the word "child" would move the
> app into a policy category with its own requirements. The copy in `en-US.md` / `es-ES.md`
> is already written to stay clear of this — keep it that way if you edit.

---

## 3. Behaviour to verify before submitting (targetSdk 36)

- [ ] **Orientation on large screens.** Android 16 ignores `android:screenOrientation` on
      displays wider than 600 dp. On a tablet or unfolded foldable, Foco can now be rendered in
      landscape even though the manifest asks for portrait. Check that home, the drawer and the
      block screens survive it — otherwise don't declare tablet support.
- [ ] **Edge-to-edge.** Enforced with no opt-out at target 36. `enableEdgeToEdge()` is already
      called, but confirm nothing sits under the status or navigation bar.
- [ ] **Predictive back**, on by default at target 36. `MainActivity` intercepts back with an
      always-enabled callback, so there should be no system animation — confirm it still just
      returns home rather than showing a peek of the wallpaper.

---

## 4. The accessibility declaration

This is what most likely gets the app rejected, so it deserves care rather than a one-liner.

**What to say.** The service does two things, both triggered by the user, neither of which has
a non-accessibility API available to a launcher:

1. `performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)` and `GLOBAL_ACTION_LOCK_SCREEN`, bound to
   a swipe and a double tap on the home screen. There is no public API for either.
2. Reading the **package name** of the foreground app (`TYPE_WINDOW_STATE_CHANGED`) to apply
   the blocks, limits and pauses the user configured for their own apps.

**What to emphasise.**

- `canRetrieveWindowContent="false"` in
  [`accessibility_service_config.xml`](../app/src/main/res/xml/accessibility_service_config.xml) —
  the service is *technically incapable* of reading screen content, not merely promising not to.
- It subscribes to a single event type.
- The app is fully usable with the service off; it is offered, not required.
- Nothing is logged, stored or transmitted; the app has no network permission at all.

**Also prepare:** a short screen recording showing the user enabling the service and both
features working. Google usually asks for one, and having it ready avoids a review round trip.

**If it is rejected anyway,** the fallback is to ship without the service: the gestures go away
and blocking reverts to "only when launched from Foco". That is a real product, just a smaller
one — worth deciding in advance so a rejection doesn't turn into a scramble.
