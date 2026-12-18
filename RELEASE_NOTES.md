Signal Radar **v1.1.0** — upgrade in place over v1.0.0 (same package ID, same signing key, and automatic Room database migration v1→v2 so your existing marked signals stay intact).

**Download:** `SignalRadar-v1.1.0.apk` below (self-signed, version 1.1.0, versionCode 2, Android 8.0+).

### What's New in v1.1.0
- **Live Radar Dots + Tap-to-Tag + Display Toggles:**
  - Live nearby signals now always plot on the Radar using RSSI distance rings (true GPS bearing when a signal is ≥5 m away; deterministic ring angle when stationary/same-GPS so dots never vanish or stack at center).
  - Tap any dot on the Radar (or in the bottom live strip) to open the quick-tag sheet immediately.
  - Defaults to **Show All** with one-tap toggles for **Marked Only**, **Emergency**, **Personal**, **Other**, **BT/Wi-Fi**, and **Emergency-Only Mode** (persisted in Settings).
- **Automatic Device Categorization (`DeviceClassifier`):**
  - Classifies BLE & Wi-Fi signals using Apple Continuity payload bytes, BLE manufacturer IDs, BLE service UUIDs, Bluetooth Class of Device, IEEE OUI vendor prefixes, and name/SSID keywords into 11 categories: **Emergency / Fleet**, **iPhone / Apple**, **Android / Phone**, **Vehicle / Car**, **Audio / Earbuds**, **Wearable**, **Tracker / Tag**, **Router / Hotspot**, **Computer / Laptop**, **Smart Home / IoT**, and **Unknown**.
- **4 Distinct Custom Emergency Icons (Radar & Map):**
  - **Police:** blue/red shield badge
  - **Fire:** red/orange flame
  - **EMS / Ambulance:** red/white medical cross
  - **General Emergency / Fleet:** amber/red warning beacon
- **Quick Manual Tagging & Presets:**
  - Tap any signal to quick-tag as **Police**, **Fire**, **EMS**, **Fleet / Tow**, **My Phone**, **My Car**, **Personal**, or **Other**. Manual tags are preserved across future scans.
- **Emergency Cluster ("Major Incident Ahead") Banner & Priority Alerts:**
  - Detects when 2+ emergency/fleet signals cluster together (within 150 m or simultaneously live) and shows a glanceable red top banner across the app (e.g., `3 Emergency Signals Ahead · ~120 m`).
  - Dedicated **Emergency / Fleet Priority Alerts** settings: auto-alert toggle (default ON), separate high-importance notification channel with urgent double-pulse vibration and sound toggle, RSSI sensitivity slider, cooldown, cluster threshold (default 3), and cluster radius.
- **Emergency-Only Mode:**
  - Quick toggle on Radar, Map, and Settings: focuses Radar/Map exclusively on emergency signals and skips logging non-emergency devices to the database while ON.
- **Powerful Signals Screen Sorting & Filtering:**
  - Sort by **Distance** (closest/farthest), **Times Seen** (highest/lowest), **Last Seen**, **RSSI**, or **Category**, each with an **Asc / Desc** direction toggle.
  - Combinable filters: Transport (All / Bluetooth / Wi-Fi), Tag Status (All / Marked / Unmarked / Emergency / Personal), Time Window (All / Live Now / 5m / 1h), and Device Category chips, plus matching count and one-tap Reset.

### Practical Caveats
- Passive Bluetooth/Wi-Fi heuristics **cannot detect every emergency vehicle** and may occasionally flag commercial fleet equipment (e.g., Cradlepoint routers or Panasonic Toughbooks).
- Android limits apps to ~4 Wi-Fi scans per 2 minutes unless Developer Options › "Wi-Fi scan throttling" is disabled.
- Many phones/watches/earbuds randomize their BLE MAC address periodically; fixed hardware (vehicle head units, dashcams, mobile routers, bodycam/fleet gear) is much more consistent.
- Distance estimates from RSSI are rough approximations.
