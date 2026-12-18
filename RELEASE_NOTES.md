Signal Radar **v1.3.0** — installs over v1.2.0 / v1.1.0 / v1.0.0 (same package, same signing key). Database upgrade 2 → 3 only adds two link columns, so saved signals and tags are kept.

**Download:** `SignalRadar-v1.3.0.apk` (versionCode 4, Android 8.0+).

### New: Police Detection Mode (Settings › Police Detection Mode)
Separate from Emergency-Only Mode, and off until you turn it on. A **Police Mode** chip on the Radar screen toggles it too.
- **Confidence scoring:** manual Police / Scanner tags = 100%; strong law-enforcement signatures (Axon, WatchGuard, APX, sheriff, CHP, Redding PD, Stalker, Whelen, Axon/Motorola Solutions hardware addresses) = 90–95%; police scanner/radio gear = 85%; generic fleet routers/MDTs (Cradlepoint, Peplink, Sierra Wireless, Toughbook, Getac, FirstNet) start at 72% and rise with repeated sightings or a strong signal. Fire, EMS, Building / Facility and consumer devices are excluded unless you tag them Police.
- **Confidence threshold** slider (60–95%, default 80%) and **Require repeated sightings** (1–5, default 2) for fleet routers.
- **Beep on Approach:** radar-detector style chirps that speed up as a confirmed police signal gets closer. It only beeps when the distance is closing: either you're moving (~3 mph or more) with the signal ahead (within ±65°) and the GPS distance shrinking, or the signal's strength is rising by about 5 dBm or more over the last ~15 s (for example a patrol car driving toward you while you're stopped). If you're both parked and the signal is steady, or you're moving apart or have passed it, it stays silent while the Radar HUD still shows the detection. The **Beep on Approach** toggle is in Settings and on the Radar HUD.
- **Radar HUD:** "POLICE MODE · CLEAR" in blue, or "POLICE DETECTED · ~24 m (~79 ft) · 95%" flashing red/blue with the device and match reason. The sweep turns blue in police mode and red when a police signal is detected, with pulsing red/blue rings around confirmed police dots.
- **Auto-tag confirmed police vehicles** (default ON): marks confirmed signals as "Police Vehicle (Axon)" etc., sets the Police tag and turns on alerts. Never changes a signal you labeled, categorized or grouped yourself.

### New: Signal Correlation (co-movement linking)
- While Police Detection Mode is on, other live signals seen together with a confirmed police signal are tracked. A link needs at least **4 consistent co-sightings** (setting: 4–10) within ~12 dBm of each other. One overlap never links. Staying together while moving 30 m or more raises confidence.
- Linked signals show "Linked to <police signal> · 84%" on the Signals screen, and the police signal shows how many signals are linked to it. On the Radar, a dashed line connects a confirmed police dot to its live linked companions (60%+).
- Signals tagged Personal and Building / Facility networks are never linked.
- Links are saved in the database.

### New: License Plate + Vehicle Photo
- The tag dialog has a **License Plate** field and **Take Photo**, **Choose Photo** and **Remove Photo** buttons, with a thumbnail preview of the saved photo.
- Signals list cards show a "PLATE: 8ABC123" badge and a small photo thumbnail.
- Photos are stored privately in the app's own storage. License plates are included in the CSV export.

### Caveats
- Detection relies on names, hardware addresses and Bluetooth details that police equipment broadcasts. It can't detect every police vehicle, and fleet routers used by non-police vehicles can still match after repeated sightings.
- Distance is estimated from signal strength, so it's rough.
- Beeps use the notification volume.
