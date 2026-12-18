# Signal Radar v1.4.1

Installs over v1.4.0 / v1.3.0 / v1.2.0 / v1.1.0 / v1.0.0 (same package, same signing key). No database change (DB version 3), so saved signals, labels, plates and photos are kept.

**Download:** `SignalRadar-v1.4.1.apk` (versionCode 6, Android 8.0+).

### New: Auto-fade & auto-clear stale signals
Leftover signals that dropped off no longer clutter the Radar and Map, so active police hits stand out.

**Settings › Stale Signals (Radar & Map)**
- **Auto-clear stale signals** (default ON): signals disappear from the Radar and Map once they haven't been seen for the stale timeout.
- **Stale signal timeout**: 1 min, **2 min** (default), 5 min or 10 min.
- **Keep manually tagged pins on Map** (default ON): pins you labeled, categorized, grouped, or gave a plate or photo stay on the Map even when stale. Police signals tagged automatically by Police Detection Mode still clear unless you renamed them.

**Radar**
- A signal stays at full opacity for the first half of the timeout, then fades smoothly down to about 25% opacity by the timeout.
- With Auto-clear ON, it disappears from the Radar once past the timeout. With Auto-clear OFF, old signals stay on the Radar at 25% opacity.
- The Radar clock refreshes every 2 seconds, so fading and clearing happen on time even when no new scan arrives.

**Map**
- Same fade, and with Auto-clear ON the same hiding of stale pins, except: pins you tagged yourself stay if "Keep manually tagged pins on Map" is on, and the signal you're navigating to is never hidden.
- New chip next to Search: **Active** (only recent pins, plus kept manual pins) or **All history** (every logged pin, stale ones faded). While showing All history, a **Clear stale** chip switches back to Active in one tap.
- The map refreshes every 2 seconds so pins fade and disappear on time.

**Signals list**
- New **Active only** chip hides signals not seen within the stale timeout (live signals always show).

**Database safety:** auto-clear only changes what is drawn. Nothing is deleted from the database; older signals stay in the Signals list and history.

### Changed: Cradlepoint and other generic fleet routers are neutral (Police Detection Mode)
- A **solo Cradlepoint** (Cradlepoint hardware address, `Cradlepoint`, `IBR...`, `CP-...`) or similar generic fleet router (Sierra Wireless / AirLink, Peplink / Pepwave, FirstNet) is treated as a neutral **Fleet / General Emergency** signal, not police. Fire, EMS, utility vans and commercial fleets use these routers too.
- On its own it scores at most **45%** police confidence, below the lowest Police Detection Mode threshold (60%), so it never triggers police detections, approach beeps or police auto-tagging by itself.
- It is raised to police (85%) only when corroborated by:
  1. a **police device seen with it**: a saved correlation link (60%+ link confidence, which needs the strict repeated co-sighting rule) to a police device, or a police device live at the same moment at a similar signal strength (within 12 dBm), such as Axon, WatchGuard, Motorola APX, Stalker/Kustom radar or a Toughbook / Getac;
  2. an **explicit law-enforcement name** of its own, such as POLICE, SHERIFF, CHP, RPD, SCSO, PATROL or K9 (RPD, SCSO and K9 are newly recognized);
  3. your own **manual Police tag**.
- Toughbook / Getac MDTs keep their previous scoring.

### New: Self-Audit / Auto-Review (Settings › Self-Audit / Auto-Review)
- **Auto-review & self-audit** toggle (default ON), a **Run Self-Audit Now** button, and a **Last Audit Report** showing when it last ran, how many signals were checked, how many were reclassified, how many auto-tagged Police were demoted, and how many broken links / bad entries were fixed, or "All clean".
- Runs on app launch and every 10 minutes while the app is active (when enabled), fully offline on the saved database.
- **Rule re-verification:** re-checks signals you didn't categorize yourself against the current classifier, fixing Building / Facility false positives, and demotes solo Cradlepoint / generic fleet routers that were auto-tagged as Police back to neutral Fleet.
- **Stationary check:** an auto-tagged Police signal seen at the same spot (within ~25 m) across more than 30 minutes is treated as a fixed building / utility router and downgraded; it won't be auto-tagged again.
- **Data hygiene:** clears broken correlation links (parent missing, or parent no longer a police device), clears invalid (0.0, 0.0) GPS locations, and clears photo paths whose file no longer exists.
- Never overwrites your manual tags, notes, license plates or valid vehicle photos, and never deletes signals.

### From v1.4.0
Get Directions (signal pins, address search, long-press pin, and from the tag dialog on the Signals list / Radar), in-app Navigation Mode with turn-by-turn banner, rerouting and offline direct guidance, and Direction-of-Travel Filtering in Police Detection Mode.
