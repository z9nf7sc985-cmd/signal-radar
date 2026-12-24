package com.meidaswell.signalradar

import com.meidaswell.signalradar.classify.BleFingerprint
import com.meidaswell.signalradar.classify.MotionClassifier
import com.meidaswell.signalradar.classify.PassiveSignatures
import com.meidaswell.signalradar.classify.RssiTracker
import com.meidaswell.signalradar.classify.VehicleClusterer
import com.meidaswell.signalradar.scanner.FmDemodulator
import com.meidaswell.signalradar.scanner.PlateVinParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class DetectionUpgradesTest {

    private fun obs(n: Int, stepM: Double, dtMs: Long, lat0: Double = 40.5865, lon0: Double = -122.3917): List<MotionClassifier.Obs> {
        val dLat = stepM / 111_320.0
        return (0 until n).map { MotionClassifier.Obs(it * dtMs, lat0 + it * dLat, lon0, -60 - (it % 5)) }
    }

    @Test fun movingDeviceAcrossLongTravel() {
        val r = MotionClassifier.classify(obs(10, 300.0, 20_000L), "BLE")
        assertEquals(MotionClassifier.MOVING, r.motion)
    }

    @Test fun stationaryRouterSmallSpread() {
        val r = MotionClassifier.classify(obs(8, 15.0, 20_000L), "WIFI")
        assertEquals(MotionClassifier.STATIONARY, r.motion)
    }

    @Test fun tooFewSightingsUnknown() {
        val r = MotionClassifier.classify(obs(2, 900.0, 20_000L), "BLE")
        assertEquals(MotionClassifier.UNKNOWN, r.motion)
    }

    @Test fun wifiNeedsWiderSpreadToBeMoving() {
        // 700 m spread: moving for BLE, not yet for longer-range Wi-Fi
        val o = obs(6, 140.0, 20_000L)
        assertEquals(MotionClassifier.MOVING, MotionClassifier.classify(o, "BLE").motion)
        assertTrue(MotionClassifier.classify(o, "WIFI").motion != MotionClassifier.MOVING)
    }

    @Test fun droneRemoteIdDetected() {
        val hits = PassiveSignatures.detect("BLE", null, null, serviceDataUuids16 = setOf(0xFFFA))
        assertTrue(hits.any { it.code == PassiveSignatures.DRONE })
    }

    @Test fun fleetTrackersAreNeutralTags() {
        for (n in listOf("Samsara VG", "GEOTAB GO9", "Verizon Connect", "Bouncie", "Zubie")) {
            val hits = PassiveSignatures.detect("BLE", n, null)
            assertTrue(n, hits.any { it.code == PassiveSignatures.FLEET_TRACKER })
        }
        val cp = PassiveSignatures.detect("WIFI", "Cradlepoint-XYZ", "Cradlepoint")
        assertTrue(cp.any { it.code == PassiveSignatures.FLEET_ROUTER && it.label.contains("neutral") })
    }

    @Test fun bodycamAndCameraSignatures() {
        assertTrue(PassiveSignatures.detect("BLE", "AB3", null, companyIds = setOf(0x034D)).any { it.code == PassiveSignatures.BODYCAM })
        assertTrue(PassiveSignatures.detect("BLE", "WatchGuard 4RE", null).any { it.code == PassiveSignatures.BODYCAM })
        assertTrue(PassiveSignatures.detect("WIFI", "ESP32-CAM", null).any { it.code == PassiveSignatures.CAMERA })
        assertTrue(PassiveSignatures.detect("WIFI", "DIRECT-ab-HP OfficeJet", null).any { it.code == PassiveSignatures.WIFI_DIRECT })
        assertTrue(PassiveSignatures.detect("WIFI", "HomeNetwork", "NETGEAR").isEmpty())
    }

    private fun ad(type: Int, data: ByteArray): ByteArray = byteArrayOf((data.size + 1).toByte(), type.toByte()) + data

    @Test fun genericAppleNearbyInfoNotLinkable() {
        val raw = ad(0x01, byteArrayOf(0x1A)) + ad(0xFF, byteArrayOf(0x4C, 0x00, 0x10, 0x05, 0x01, 0x02, 0x03, 0x04, 0x05))
        val fp = BleFingerprint.build(raw)
        assertNotNull(fp)
        assertFalse(fp!!.linkable)
        assertTrue(fp.appleContinuityTypes.contains(0x10))
    }

    @Test fun namedDeviceIsLinkableAndStableAcrossCalls() {
        val raw = ad(0x01, byteArrayOf(0x06)) + ad(0x09, "Tile".toByteArray()) + ad(0x0A, byteArrayOf(-8))
        val a = BleFingerprint.build(raw)!!
        val b = BleFingerprint.build(raw.copyOf())!!
        assertTrue(a.linkable)
        assertEquals(a.hash, b.hash)
        assertEquals(-8, a.txPower)
    }

    @Test fun ibeaconFingerprintUsesStableUuid() {
        val uuid = ByteArray(16) { it.toByte() }
        val body = byteArrayOf(0x4C, 0x00, 0x02, 0x15) + uuid + byteArrayOf(0, 1, 0, 2, -60)
        val fp = BleFingerprint.build(ad(0xFF, body))!!
        assertTrue(fp.linkable)
    }

    @Test fun rssiSmoothingAndClosing() {
        val tr = RssiTracker()
        var t = 0L
        var r = -90
        repeat(12) {
            tr.add(r, t)
            r += 2
            t += 1000
        }
        val c = tr.closingDbPerSec()
        assertNotNull(c)
        assertTrue("closing " + c, c!! > 0.5)
        assertTrue(tr.smoothedInt()!! in -90..-60)
        assertEquals(-70.0, RssiTracker.median(listOf(-80, -70, -60))!!, 0.001)
    }

    @Test fun wifiBandAndDirect() {
        assertEquals("2.4 GHz", RssiTracker.wifiBand(2437))
        assertEquals("5 GHz", RssiTracker.wifiBand(5180))
        assertEquals("6 GHz", RssiTracker.wifiBand(6115))
        assertTrue(RssiTracker.isWifiDirect("DIRECT-12-Printer"))
        assertFalse(RssiTracker.isWifiDirect("HomeDirect"))
        assertTrue(RssiTracker.geigerIntervalMs(-40) < RssiTracker.geigerIntervalMs(-95))
    }

    @Test fun vehicleClusterNeedsBothRadiosAndRepeatedEncounters() {
        fun track(id: String, type: String, offset: Double) = VehicleClusterer.Track(
            id, type,
            (0 until 12).map { i ->
                val dLat = (i * 250.0 + offset) / 111_320.0
                MotionClassifier.Obs(i * 60_000L, 40.5 + dLat, -122.39, -60)
            },
            MotionClassifier.MOVING
        )
        val clusters = VehicleClusterer.cluster(listOf(track("BLE:A", "BLE", 0.0), track("WIFI:b", "WIFI", 10.0)))
        assertEquals(1, clusters.size)
        assertEquals(listOf("BLE:A", "WIFI:b"), clusters[0].members)

        val bleOnly = VehicleClusterer.cluster(listOf(track("BLE:A", "BLE", 0.0), track("BLE:B", "BLE", 10.0)))
        assertTrue(bleOnly.isEmpty())

        val stationary = VehicleClusterer.cluster(
            listOf(track("BLE:A", "BLE", 0.0).copy(motion = MotionClassifier.STATIONARY), track("WIFI:b", "WIFI", 10.0))
        )
        assertTrue(stationary.isEmpty())
    }

    @Test fun vinCheckDigit() {
        assertTrue(PlateVinParser.isValidVin("1HGCM82633A004352"))
        assertTrue(PlateVinParser.isValidVin("11111111111111111"))
        assertFalse(PlateVinParser.isValidVin("1HGCM82633A004353"))
        assertFalse(PlateVinParser.isValidVin("1HGCM82633A00435"))
        assertEquals('3', PlateVinParser.vinCheckDigit("1HGCM82633A004352"))
    }

    @Test fun parseOcrText() {
        val p = PlateVinParser.parse("CALIFORNIA\n7ABC123\nVIN 1HGCM82633A004352")
        assertTrue(p.vins.any { it.first == "1HGCM82633A004352" && it.second })
        assertTrue(p.plates.contains("7ABC123"))
    }

    @Test fun fmDemodProducesAudio() {
        val sr = 1_024_000
        val n = sr / 10
        val iq = ByteArray(n * 2)
        var phase = 0.0
        for (k in 0 until n) {
            val tone = sin(2 * PI * 1000.0 * k / sr)
            phase += 2 * PI * (20_000.0 + 3_000.0 * tone) / sr
            iq[2 * k] = (127.5 + 100 * kotlin.math.cos(phase)).toInt().toByte()
            iq[2 * k + 1] = (127.5 + 100 * sin(phase)).toInt().toByte()
        }
        val d = FmDemodulator(sr, 32_000, false)
        val pcm = d.process(iq)
        assertTrue(pcm.size in 3000..3400)
        assertTrue(pcm.any { kotlin.math.abs(it.toInt()) > 500 })
    }
}
