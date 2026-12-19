# Signal Radar v1.6.2

Second-pass audit release: bug fixes and reliability improvements. Installs over v1.6.1 and earlier (same package, same signing key). Saved signals, labels, tags, plates, photos and baseline are kept. No database change (still version 5).

**Download:** `SignalRadar-v1.6.2.apk` (versionCode 10, Android 8.0+).

## Bug fixes
- **BLE could stay wrong for up to 10 minutes after Resume or when parking:** While scanning at full power, the Bluetooth loop slept up to 10 minutes between checks. If you paused and then resumed, Bluetooth scanning stayed off until that sleep ended; when you parked, full-power Bluetooth scanning kept running instead of switching to the parked pulse. The loop now checks every second, so Pause/Resume and parked/thermal changes apply within about 1 second.
- **Bluetooth scan-start limit:** Every Bluetooth scan start now goes through a budget of at most 4 starts per 30 seconds (Android ignores an app's scans if it starts more than 5 times in 30 seconds), and if Android reports "scanning too frequently" the app waits 30 seconds before trying again.
- **Pause left GPS running:** Pausing stopped Bluetooth and Wi-Fi but left GPS/network location updates running every 2–15 s. Location updates now stop while paused and restart on Resume.
- **Boot auto-start ignored Pause:** If you had paused scanning and the phone rebooted, auto-start on boot started scanning again. Boot auto-start now stays paused. Tapping **Start** in the app still resumes normally.
- **Stop then quick Start:** Stop cancelled the foreground state but left the background loops running and unregistered the Wi-Fi results receiver. If scanning was started again before Android destroyed the service, loops could pile up and Wi-Fi results from the receiver were missed. Stop now cancels every loop, and starting again re-registers the Wi-Fi receiver.
- **Self-Audit could untag a corroborated Cradlepoint:** A generic fleet router (Cradlepoint etc.) raised to Police by 2+ repeated live co-sightings with a police device had no saved link, and Self-Audit only checked saved links, so it could remove that valid auto-tag at the next audit. The live corroboration is now saved as a link, and Self-Audit also honors the "corroborated by" note.
- **Remaining save races:** Label/category saves, plate/photo saves, baseline changes, clearing Riding-Along, police auto-tag, correlation links, follow-score updates and Self-Audit writes now all use the same shared database lock as scan writes, so a scan or audit that read a row just before your edit can't write back the old category/color.
- **Navigation on loops / out-and-back routes:** Remaining distance/ETA picked the closest route segment, which on a route that passes the same road twice (out-and-back, loop) could latch onto the other pass and show the wrong remaining distance. It now tracks forward progress along the route. In a simulated out-and-back drive the old method was off by up to the full route length; the new one stayed within 80 m.
- **Baseline count:** The Baseline panel counted saved baseline devices and Personal-tagged devices together, so the number didn't match what Replace/Add reported. It now shows "N saved" plus "+ M Personal" separately.
- **Spoken alerts:** Audio focus is now released when the service stops mid-announcement.
- **Memory:** Police RSSI/distance trend histories no longer keep entries for signals that are gone.

## Checks
- Real SQLite migration tests from database versions 1, 2, 3 and 4 to version 5: all existing signal and sighting data (labels, notes, tag groups, plates, photos, sightings) preserved, integrity check ok, schema matches a fresh version 5 database (Room accepts the default values left by added columns).
- Release build successful; Android Lint: 0 errors.

Dashcam Mode is not included.
