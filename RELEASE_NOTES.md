# Signal Radar v1.7.0

Detection upgrades and a new Scanner hub. Installs over v1.6.2 and earlier (same package, same signing key). Saved signals, labels, tags, plates, photos and baseline are kept. Database upgrades from version 5 to version 6 (adds detection columns only).

**Download:** `SignalRadar-v1.7.0.apk` (versionCode 11, Android 8.0+, built for Samsung Galaxy S9+ / Android 10). Offline-first and fully passive: it only listens to advertisements the phone already receives.

## Detection upgrades
1. **Moving vs Stationary auto-classifier** - uses the GPS spread of each signal's sightings. Signals get a *Moving* or *Stationary* badge, and the Signals list has Moving / Stationary filter chips.
2. **Expanded passive signatures** - FAA Drone Remote ID (BLE service 0xFFFA), body-worn / in-car video (Axon company ID 0x034D and names, WatchGuard/Motorola, Getac, Digital Ally), Wi-Fi cameras and ESP32 modules, and OBD/GPS fleet trackers (Samsara, Geotab, Verizon Connect, Bouncie, Zubie). These are neutral labels. Generic Cradlepoint / Sierra Wireless / Peplink fleet routers are labelled "fleet router (neutral)" and are not treated as police.
3. **BLE advertisement fingerprinting** - parses company IDs, service UUIDs, appearance, TX power, Apple Continuity types and the AD structure to build a stable fingerprint, and shows when the same fingerprint appears under other (rotated) MAC addresses. Generic advertisements (Apple Nearby Info/Handoff/Find My, Microsoft, Google, flags-only) are marked "generic" and never used to link MACs.
4. **Multi-radio vehicle clustering** - groups moving BLE + Wi-Fi signals that are heard together at the same places over a sustained stretch (at least 3 minutes) into a "Vehicle cluster" badge.
5. **Smoothed RSSI and closing speed** - median-of-3 + EMA smoothing, with closing/opening rate in dB/s. Wi-Fi signals show their band (2.4 / 5 / 6 GHz), and Wi-Fi Direct (`DIRECT-*`) networks are flagged.

## Scanner hub (new bottom tab)
- **Hidden-Device Sweep (offline):** lock onto any live Bluetooth/Wi-Fi signal for a Geiger-style beep rate, RSSI bar and peak hold; magnetometer sweep with baseline zero and spike alert; camera lens finder with torch, contrast filter and bright-spot counter. (The S9+ camera has an IR-cut filter, so lens reflections are the reliable cue.)
- **Redding / Shasta police & fire radio:** lists the 12 public Broadcastify feeds for Shasta County and plays them through Broadcastify's official web player inside the tab. Broadcastify's direct audio links require a login/Premium account (checked with curl: HTTP 401 "Login required"), so in-app background playback uses a custom direct stream URL you provide. Custom streams play in the background through a media foreground service, duck while spoken alerts talk, and show a clear offline message.
- **USB RTL-SDR:** detects RTL2832U dongles over USB, Redding/Shasta frequency presets, and an rtl_tcp client with NFM/WFM demodulation and a signal meter. Requires an RTL2832U dongle, USB-C OTG adapter and an rtl_tcp driver app. Digital P25 (Redding P25) cannot be decoded.
- **License plate / VIN scanner (offline):** camera or gallery photo read by bundled on-device ML Kit OCR; VIN check-digit validation; save a detected plate onto a saved signal.

Dashcam Mode remains deferred.

## Verification
- 16 unit tests for the new logic, all passing.
- Migrations v1..v5 -> v6 checked: data preserved, schema matches a fresh v6 database for upgrades from v4 and v5.
- Android Lint: 0 errors.
- Signed with the existing release key (certificate SHA-256 c2d5a78d...db1f), same as v1.6.2.
