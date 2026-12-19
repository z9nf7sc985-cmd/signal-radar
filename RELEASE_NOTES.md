# Signal Radar v1.6.1

Audit, bugfix, reliability and cleanup release, plus upgrades to existing features. Installs over v1.6.0 and earlier (same package, same signing key). Saved signals, labels, tags, plates and photos are kept. The database moves from version 4 to 5 with a migration that only adds an optional GPS heading to sighting rows.

**Download:** `SignalRadar-v1.6.1.apk` (versionCode 9, Android 8.0+).

## Bug fixes
- **Watchdog vs Pause:** Pause is now remembered. If Samsung killed the app while you had paused scanning, the watchdog no longer restarts it scanning; a system restart of the service also stays paused.
- **Stop button vs watchdog:** The in-app Stop button only stopped the service without recording that you stopped it, so the watchdog could restart scanning within ~15 minutes. Stop now records it.
- **Stationary Follow Score text:** Signals capped low because they are stationary (or only seen in one small area) no longer show misleading "seen after N turns" text.
- **Saved details could be overwritten:** Each new scan reading rewrote the whole signal row from an earlier snapshot, which could undo a label, notes, plate, photo, link, follow score or baseline flag saved at the same moment. Scan readings now update only scan fields.
- **Writes not fully serialized:** The scan service, the screens and self-audit/prune each used their own write lock. They now share one lock.
- **Direct Boot safety:** Before the first unlock after a reboot, startup no longer reads locked settings/database storage, and boot auto-start waits until unlock (BOOT_COMPLETED then starts scanning).
- **Pause now also stops Wi-Fi result recording** from scans already in flight.
- Lint permission errors fixed (explicit permission/SecurityException handling when stopping BLE scans and changing location update rate). Unused variables removed; Kotlin warnings reduced to the two unavoidable deprecated Wi-Fi APIs.

## Upgrades to existing features
- **Baseline & Sweep:** **Replace Baseline**, **Add to Baseline** (adds the devices around you now without wiping the saved baseline) and **Clear Baseline**.
- **Navigation Mode:** Remaining distance and ETA are computed from the route ahead of your current position along the route line, instead of straight-line scaling.
- **Cradlepoint corroboration:** Live proximity alone now needs at least 2 close co-sightings with the same police device, at least 8 s apart and within 12 dBm, before a solo generic fleet router is treated as Police. A saved correlation link still corroborates as before.
- **Incident Log Export:** New **Export** button on the Signals screen. Direction of travel uses the GPS bearing recorded with each sighting when available (older sightings keep the estimate from consecutive positions).
- **S9+ portrait layout:** The Map chip row and the Baseline buttons scroll sideways instead of being squeezed or clipped.

Dashcam Mode is not included.
