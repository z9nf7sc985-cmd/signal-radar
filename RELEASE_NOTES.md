# Signal Radar v1.4.0

Installs over v1.3.0 / v1.2.0 / v1.1.0 / v1.0.0 (same package, same signing key). No database change (DB version 3), so saved signals, labels and tags are kept.

**Download:** `SignalRadar-v1.4.0.apk` (versionCode 5, Android 8.0+).

### New: Get Directions
- **Tap a signal pin on the Map:** a card shows the signal's icon, distance, plate (if saved), and **Get Directions**, **Tag / Edit** and **Maps ↗** (opens Google Maps navigation).
- **Search bar on the Map:** "Search address or place…" looks up addresses and places (OpenStreetMap Nominatim, biased near your GPS or Redding) and routes to the one you pick.
- **Long-press anywhere on the Map** to drop a pin, then tap **Get Directions**.
- **Any spotted sighting from the Signals list or Radar:** tap it to open its tag dialog, which now has a **Get Directions** button at the top (shown when the signal has a saved GPS location). Tapping it jumps to the **Map** tab and starts navigation to that sighting's estimated location.

### New: Navigation Mode (in the Map tab)
- Driving route from the free public OSRM router (router.project-osrm.org) drawn as a blue line, with a destination marker.
- **Top banner** with the next turn arrow, instruction and distance to the maneuver; it advances as you pass each turn.
- **Auto-reroute** when you stay more than ~80 m off the route for ~6 s.
- **Bottom bar** with ETA, remaining distance, destination name, Heading-up / North-up toggle, **Maps ↗** and a red **End** button.
- **Heading-up driving camera** (zoom ~17) that follows you; dragging the map pauses following and shows a **Recenter** pill.
- **No internet?** Falls back to a dashed cyan direct line to the destination with straight-line distance and compass bearing, plus a **Retry** button.
- "Arrived" is shown within ~30 m of the destination.
- Signal pins, emergency icons, cluster halos and police mode indicators keep working while navigating.

### New: Direction-of-Travel Filtering (Settings › Police Detection Mode, default ON)
Only applies while Police Detection Mode is on and you're moving (~3 mph / 1.3 m/s or faster). It compares your driving heading with the direction to each confirmed police signal, plus that signal's RSSI trend:
- **CLOSING:** the signal is within ±45° ahead of you, or its signal strength is rising by 4 dBm or more. Full confidence, plus a small +5% approach boost (capped at 100%).
- **CROSS-STREET:** the signal is about 55°–125° off your heading (to the side) with flat or falling strength. Confidence −12%, and its approach beeps are silenced so cross-street traffic doesn't false-alarm.
- **PASSING:** the signal is more than 125° off your heading (behind you) and not getting stronger. Confidence −18%, and its approach beeps are silenced.
- The Police HUD on the Radar (and the police indicator on the Map) shows the motion tag, e.g. `POLICE DETECTED · ~24 m · 90% · CLOSING`.
- When you're stopped, when the toggle is off, or when there's no direction to the signal, detection behaves as before.

### Notes
- Routing and address search need internet; tiles are cached by osmdroid as before.
- ETA and remaining distance are estimated from the route total scaled by how close you are.
