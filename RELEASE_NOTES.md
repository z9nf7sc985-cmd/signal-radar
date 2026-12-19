# Signal Radar v1.6.0

Installs over v1.5.0 and earlier (same package, same signing key). No database change (DB version 4), so saved signals, labels, tags, plates and photos are kept.

**Download:** `SignalRadar-v1.6.0.apk` (versionCode 8, Android 8.0+).

### 1. Duty-cycle scanning (Driving vs. Parked) — Settings, default ON
- **Driving · Full:** while moving (~3 mph / 1.3 m/s or faster) or moved within the last ~2 minutes: continuous BLE scan and normal Wi-Fi and GPS cadence.
- **Parked · Pulse:** after ~2 minutes without movement: low-power BLE scan for 10 s about every 55 s, Wi-Fi scans 3× less often, GPS updates every 15 s.
- Returns to full power immediately when movement resumes.

### 2. Auto-start on boot — Settings, default ON
- Starts the scanning service after the phone restarts (BOOT_COMPLETED, LOCKED_BOOT_COMPLETED, QUICKBOOT_POWERON).

### 3. Auto-prune raw signals — Settings, default ON
- Retention: 12h, **24h** (default), 3d, 7d. **Prune Now** button and a status line with last prune time and rows removed.
- Runs on startup and about hourly alongside Self-Audit.
- Never deletes signals with a label, manual category or group, notes, plate, photo or alert; signals in a correlation link (child or parent); Emergency/Fleet (Police, Fire, EMS), Scanner/Radio, Tracker, Riding-Along or Baseline signals; or Follow Score 40+.
- Only old raw background signals past the retention window are removed, with their sighting rows.

### 4. Spoken voice alerts — Settings, default ON
- Speaks "Police closing ahead", "Tracker riding along", "Unknown device riding along", "Tracker away from owner nearby" and "High follow score" using navigation audio with music ducking.
- At most once per signal and phrase every ~50 s.

### 5. Boost scan when plugged in — Settings, default ON
- While plugged into USB/AC power, stays in full scan mode (**Charging · Full**) even when parked, unless thermally throttled.

### 6. Battery Protection + watchdog
- Settings › Battery Protection shows whether Signal Radar is exempt from battery optimization, with a one-tap button to request the exemption (falls back to battery settings).
- A watchdog checks about every 15 minutes and restarts scanning if it was killed while you hadn't stopped it.

### 7. Lock-screen live status notification
- The ongoing notification is visible on the lock screen and shows the scan mode, nearby count, active Police count and Tracker/Riding-Along count, with **Pause / Resume** and Stop actions.

### 8. Thermal throttle guard — Settings, default ON
- At battery temperature ≥ 42°C (107.6°F), drops to slow pulse scanning even while driving or charging (**Thermal Throttle**), and returns to normal below 39°C (102.2°F). Temperature is shown in the notification and HUD while throttled.

The current scan state (Driving · Full, Charging · Full, Parked · Pulse, Thermal Throttle or Paused) is shown in the notification and as a chip on the Radar and Map.
