# Signal Radar v1.5.0

Installs over v1.4.1 and earlier (same package, same signing key). Database upgrade 3 → 4 only adds new columns (tracker type, away-from-owner, tracker fingerprint, follow score, riding-along and baseline flags), so saved signals, labels, tags, plates and photos are kept.

**Download:** `SignalRadar-v1.5.0.apk` (versionCode 7, Android 8.0+).

### 1. Bluetooth tracker detection (service data + away-from-owner)
- BLE scanning now reads the full advertisement: all manufacturer data and all service data.
- Recognized trackers:
  - **Apple AirTag / Find My:** Apple manufacturer data, Find My frame (type 0x12, length 0x19). Away from owner when the status "maintained" bit (owner connected recently) is clear. Key bytes are kept as a short-term fingerprint so the tag stays trackable across MAC rotation.
  - **Samsung SmartTag:** 0xFD5A (0xFD59 = unconfigured).
  - **Tile:** 0xFEED / 0xFEEC. **Chipolo:** 0xFE33. **Pebblebee:** 0xFCE2.
  - **Google Find My Device network:** 0xFEAA, frame 0x41 = away from owner, 0x40 = near owner. Google Fast Pair (0xFE2C, earbuds/phones) is not treated as a tracker.
  - **DULT unwanted-tracker standard:** 0xFCB2, away from owner when the near-owner bit is clear.
- Tracker type and an **AWAY FROM OWNER** badge show on the Signals list, the Radar labels, the Map pin card and the tag dialog.
- Follow scoring combines sightings from different MAC addresses that share the same tracker fingerprint.

### 2. Baseline & "Riding With You" sweep
- Open the panel with the **Sweep** button in the top bar or **Settings › Open Baseline & Sweep**.
- **Save Baseline** marks devices seen in the last 3 minutes as known. Anything tagged Personal is always treated as known.
- **Start / Stop Sweep:** flags any non-baseline Bluetooth or Wi-Fi signal that stays present across at least 0.5 km of travel and at least 2 stops or turns. A signal that disappears for more than 90 s starts over.
- Flagged signals are labeled **"Unknown device riding along"**, or with the tracker type and away-from-owner status when a verified tracker signature matches.

### 3. Follow / Tail score and "Check for a tail"
- Each signal gets a 0–100 Follow Score from its GPS sighting history. It rises when the signal is seen at distinct places 400 m or more apart, after turns of 60° or more, after a U-turn or loop, before and after a stop, and across separate days or trips.
- It is capped low for Personal-tagged devices, for stationary signals (seen only around one spot while you move), and for signals seen only along one straight shared stretch of road.
- Badge with plain-English summary, e.g. "Follow 78 — seen after 3 turns, 2.1 km, 2 days", plus the reasons, on the Signals list, tag dialog and Map pin card (shown from 40; highlighted from 60).
- **Check for a tail:** notes the signals around you, guides you through two normal turns or a loop, and lists which signals stayed with you.

### 4. PI field-notes incident log export (CSV + JSON)
- **Settings › Export Incident Log (CSV + JSON)** shares both files through the Android share sheet, fully offline.
- Includes signals with Follow Score 60+, Riding With You hits, tracker hits and Police/scanner hits.
- Observed facts (times with timezone offset, GPS sightings where it reappeared, RSSI, saved label, plate, notes, photo SHA-256) are kept separate from app-computed values (tracker type, follow score and reasons, riding-along, category). Direction of travel is estimated from consecutive GPS sightings.

All tracker, follow, sweep and tail results are app estimates, not proof that a device is following you.
