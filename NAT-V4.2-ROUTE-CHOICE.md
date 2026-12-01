# NAT Maps Automotive V4.2 — Route Decision / Stop Manager

Status: specification + acceptance criteria; **not yet an implemented patch or verified APK**. Preserve package `app.morphe.android.apps.maps.automotive` and the native Google Maps renderer, offline behavior, battery/Arrival overlay, and existing route unless the user explicitly chooses a change.

## Problem / expected behavior

When NAT Maps is already navigating to destination A, selecting or opening location B must **never automatically append B as a stop**. Prompt the user with a clear, large, Thai-language decision:

- **เริ่มนำทางใหม่ไป B** (Replace Route): B becomes the final destination; the old route/waypoints are cleared only once new navigation is confirmed.
- **เพิ่ม B เป็นจุดแวะถัดไป** (Add Next Stop): preserve original destination A and the remaining route; insert B directly after the current vehicle position/before existing upcoming stops, not as a new final destination.
- **ยกเลิก**: preserve the current route and current navigation state without side effects.

If no active route is verified, opening B should offer **เริ่มนำทางไป B**; do not show misleading "add stop" choices.

**Stop manager:** show the entire route as current position → upcoming stops → final destination. At any time when safe, the user may remove any upcoming stop, change stop order, skip next stop, or replace the final destination (with confirmation). Distinguish a stop from the final destination. Never remove the vehicle's current location or claim that a stop was removed until native navigation confirms it.

## Configurable conditions (Settings → Route Decision)
- Default: `ASK_EVERY_TIME`, including successive shared locations, Favorites, charging stations, pins, direct searches, or Send to Car.
- Optional: `DEFAULT_NEW_ROUTE`, `DEFAULT_ADD_NEXT_STOP`; show a brief reversible confirmation when route mutation is proposed, never silently mutate an unverified native route.
- `remember_last_choice` is OFF initially.
- "Only ask if actively navigating" = ON; unrelated map browsing does not alter navigation.
- Optional guard "new route always confirm even when default set" = ON.

## Source coverage
1. NAT Favorites, EV Stations and other NAT-owned deep-link entry points.
2. External shared intents / Send to Car.
3. Native Google Maps internal search result and map-pin selection: **must hook native destination dispatch after mapping and before mutation**, not just Android ACTION_VIEW. This is currently an integration requirement, not proven implemented.
4. Any native Maps UI cannot be safely controlled until the patch has a verified route-state/destination/stop snapshot. If missing, show a nondestructive message/route editor, do not fake success.

## Navigation integration
- Decode and verify route state (active, final destination identity, ordered upcoming waypoints) from real native Maps state; no parsing random visible text as a route command.
- Replacement and insertion should use supported in-app handlers when available. Android Automotive supports `google.navigation:q=...&waypoints=...` for constructing a new route, but an externally supplied intent does **not** automatically mean native route replacement or add-next-stop and must not be presented as proof of success.
- Keep original route until new route is acknowledged by native Maps. De-duplicate rapid taps and guard stale intents.
- Recalculate ETA, distance, Arrival Battery, charging stops and estimated remaining energy on successful route change; use actual car SOC and previously validated energy model; no mock telemetry.
- Keep trip history segmented but continuous when route changes; record route change decisions in the local Black Box with timestamp and outcome (without unnecessary personal destination details in logs).
- Preserve Send to Car, native map, 75:25 split, and clean mode. Do not force-stop Maps or clear Maps data to change route.

## Safety / UI
- Large two-action prompt, minimal taps, non-blocking location preview. If car is moving, obey distraction restrictions and prefer a safe limited flow/voice support. Stop management should be available while parked.
- Must not auto-replace when route unknown or GPS has No Fix.
- Show explicit rejection/unsupported state rather than changing a route silently.
- Thai labels; visually emphasize **เริ่มนำทางใหม่** vs **เพิ่มจุดแวะ**.

## Acceptance tests
1. Active route to A + open B → ask (default); no mutation before selection.
2. Select New → native route final B; old A removed; Arrival Battery recalculates.
3. Select Add Stop → next stop B and final A; correct ordering even when existing stops C/D.
4. Cancel/dismiss → route unchanged, no new waypoint.
5. Delete any stop, reorder, skip next stop → native route and UI synchronized, Arrival Battery correct.
6. Search Maps directly, choose Favorite, choose charging station, Send to Car, incoming Maps link → same decision behavior for each route entry point.
7. No active route → start B, no ghost former stops.
8. Rapid duplicate clicks, offline/No Fix, navigation app recreation → no duplicate stops or lost route.
9. Every route mutation validated against actual native state and gracefully refused if incompatible.
10. 4-8h live test, split and full map, record no regression of GPS, regen, TPMS and large arrival battery.
