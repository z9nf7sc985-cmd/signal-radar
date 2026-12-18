Signal Radar **v1.2.0** — installs over v1.1.0 / v1.0.0 (same package, same signing key, no database wipe).

**Download:** `SignalRadar-v1.2.0.apk` (versionCode 3, Android 8.0+).

### Why buildings showed up as Emergency in v1.1.0
The app sees **Wi-Fi networks and Bluetooth devices by name**. "Shasta Regional Medical Center" and "Shasta College" were the buildings' Wi-Fi network names. v1.1.0 had the plain word `shasta` in its emergency keyword list, so any network with "Shasta" in its name was flagged Emergency. It was not detecting a vehicle.

### Fixes & new in v1.2.0
- **Removed `shasta`** from emergency keywords; replaced broad `sierra` with `sierra wireless`; `medic` now matches only the standalone word (not "medical"/"medicine"). Added specific agency names: shasta sheriff, shascom, redding pd, redding fire, anderson pd, cal fire.
- **New Building / Facility category** for fixed-location Wi-Fi (hospitals, medical centers, colleges, schools, guest/public Wi-Fi, hotels, stores, offices, eduroam, xfinitywifi, etc.). These can no longer be auto-classified as Emergency unless the name also has a vehicle-hardware or scanner/radio signature.
- **Panasonic hardware addresses** no longer auto-flag Emergency unless the name suggests a Toughbook / mobile unit.
- **Police scanner / radio detection:** Uniden (BCD536HP, BCD436HP, SDS100/200), Whistler, HomePatrol, Broadcastify, LMR/P25/ham Bluetooth radio gear (Kenwood, Icom, Yaesu, Harris, BTECH, AnyTone, ...), and Bluetooth/Wi-Fi radar detectors (Valentine One, Escort, Radenso). These count as Emergency and show a distinct **purple radio + antenna icon** on the Radar and Map, with a **Scanner / Radio** quick-tag preset. No scanner audio player was added.
- **Auto re-classify on upgrade:** the first launch of v1.2.0 re-runs the classifier on every signal you did not manually categorize, so previously mis-flagged buildings move to Building / Facility. Your labels, tags, alert settings and manual categories are kept.

### Caveats
- Name-based detection only works when a device broadcasts a recognizable name/SSID; unnamed devices are judged by hardware vendor address or Bluetooth metadata.
- Some scanner/radio keywords (e.g. Kenwood, Escort) can occasionally match unrelated consumer devices.
- Commercial fleet routers (Cradlepoint, Peplink, Sierra Wireless) can still be flagged as Emergency / Fleet.
