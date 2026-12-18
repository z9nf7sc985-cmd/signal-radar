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

### Notes
- Routing and address search need internet; tiles are cached by osmdroid as before.
- ETA and remaining distance are estimated from the route total scaled by how close you are.
