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

### From v1.4.0
Get Directions (signal pins, address search, long-press pin, and from the tag dialog on the Signals list / Radar), in-app Navigation Mode with turn-by-turn banner, rerouting and offline direct guidance, and Direction-of-Travel Filtering in Police Detection Mode.
