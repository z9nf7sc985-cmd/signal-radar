# Signal Radar

Android app (Kotlin + Jetpack Compose) that scans nearby BLE and Wi-Fi signals, lets you label them, shows them on a radar and an OpenStreetMap map, and alerts you when a labeled signal is nearby or you're heading toward it.

APKs are published in **GitHub Releases**.

## Build

```bash
base64 -d keystore/signal-radar.jks.b64 > keystore/signal-radar.jks
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle assembleRelease   # Gradle 8.7, JDK 17
```

The keystore is a self-signed key for sideloading only. Its passwords are in app/build.gradle.kts.

## Install
1. Download the APK on your phone and open it. Allow "Install unknown apps" for your browser or Files app when asked.
2. Open Signal Radar and go through the permission steps:
   - Location: **While using the app**, then on the background step choose **Allow all the time**
   - **Nearby devices** (Bluetooth scan/connect, Android 12+) and **Nearby Wi-Fi devices** (Android 13+)
   - **Notifications** (Android 13+)
3. Optional: set battery to **Unrestricted** for Signal Radar so it keeps scanning while you drive.
4. Tap **Start**. A "Scanning" notification stays up while it runs. Use its Stop button to end it.

## Features
- Foreground service that keeps scanning BLE adverts and Wi-Fi access points, with GPS logging
- Each signal records its MAC/BSSID, name/SSID, BLE manufacturer, RSSI, time and location (Room database)
- Location estimates use RSSI-weighted averages of where each signal was heard
- Signals list: sort by recent or strongest, search, filter by labeled/BLE/Wi-Fi, and **RANDOM MAC** badges
- Labels: name, color, notes, and an **Alert me** toggle
- Radar: heading-up while driving and north-up when stopped, with 100 m, 500 m and 2 km ranges and live RSSI pulses
- Dark OpenStreetMap map (no API key) showing labeled signals, alert-radius circles and your position
- Alerts with vibration when an alert signal is detected live, or when you're within the alert radius (default 300 m), heading within ±30° of it and getting closer. Each alert has a cooldown.
- Settings: scan interval, alert radius, cooldown, retention, battery saver, CSV export, and clear unlabeled

## Known limitations
- Android limits Wi-Fi scans to about **4 per 2 minutes** for apps. Turning off Developer options › "Wi-Fi scan throttling" makes them faster.
- Many phones, watches and earbuds **randomize their BLE MAC** every few minutes, so labels on those won't stick. Fixed devices like car head units, dashcams and hotspots work best.
- Location estimates are rough, often tens of meters off. They get better the more places a signal is heard from.
- Some phones (Samsung especially) slow down BLE scanning when the screen is off.
- Built for finding your own or known vehicles and devices. Don't use it to track people.

## License
MIT
