package app.fittrack.smarttrainer

import app.fittrack.shared.ble.CadenceCalculator
import app.fittrack.shared.ble.CrankData
import app.fittrack.shared.ble.CscMeasurement
import app.fittrack.shared.ble.CyclingPowerMeasurement
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.smarttrainer.ble.FtmsCommand
import app.fittrack.smarttrainer.ble.FtmsFeatures
import app.fittrack.smarttrainer.ble.FtmsResponse
import app.fittrack.smarttrainer.ble.FtmsStatus
import app.fittrack.shared.ble.GattUuids
import app.fittrack.shared.ble.HeartRateMeasurement
import app.fittrack.smarttrainer.ble.IndoorBikeData
import app.fittrack.shared.ble.MalformedPacket
import app.fittrack.smarttrainer.ble.PowerRange
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

class ProtocolTest {
    @Test fun indoorBikeData_speedCadencePower() {
        val d = IndoorBikeData.decode(bytes(0x44, 0x00, 0x28, 0x0A, 0xB4, 0x00, 0xC8, 0x00))
        assertEquals(26.0, d.speedKmh!!, 1e-9)
        assertEquals(90.0, d.cadenceRpm!!, 1e-9)
        assertEquals(200, d.powerW)
        assertNull(d.heartRateBpm)
    }

    @Test fun indoorBikeData_moreDataBitMeansNoSpeed() {
        // flags: more data (bit0) + power (bit6) + heart rate (bit9)
        val d = IndoorBikeData.decode(bytes(0x41, 0x02, 0xFA, 0x00, 0x8C))
        assertNull(d.speedKmh)
        assertEquals(250, d.powerW)
        assertEquals(140, d.heartRateBpm)
    }

    @Test fun indoorBikeData_allFieldsInOrder() {
        // speed, avg speed, cadence, avg cadence, distance, resistance, power, avg power, energy, hr, met, elapsed, remaining
        val d = IndoorBikeData.decode(
            bytes(
                0xFE, 0x1F,
                0x10, 0x27, 0x88, 0x13, 0xB4, 0x00, 0xA0, 0x00,
                0x10, 0x27, 0x00, 0x05, 0x00, 0x2C, 0x01, 0x96, 0x00,
                0x64, 0x00, 0xFF, 0xFF, 0xFF, 0x96, 0x32, 0x3C, 0x00, 0x78, 0x00,
            ),
        )
        assertEquals(100.0, d.speedKmh!!, 1e-9)
        assertEquals(50.0, d.avgSpeedKmh!!, 1e-9)
        assertEquals(80.0, d.avgCadenceRpm!!, 1e-9)
        assertEquals(10000, d.totalDistanceM)
        assertEquals(5, d.resistanceLevel)
        assertEquals(300, d.powerW)
        assertEquals(150, d.avgPowerW)
        assertEquals(100, d.totalEnergyKcal)
        assertNull(d.energyPerHourKcal)
        assertEquals(150, d.heartRateBpm)
        assertEquals(5.0, d.metabolicEquivalent!!, 1e-9)
        assertEquals(60, d.elapsedTimeS)
        assertEquals(120, d.remainingTimeS)
    }

    @Test fun negativePowerIsSigned() {
        val d = IndoorBikeData.decode(bytes(0x41, 0x00, 0xF6, 0xFF))
        assertEquals(-10, d.powerW)
    }

    @Test(expected = MalformedPacket::class) fun truncatedPacketThrows() {
        IndoorBikeData.decode(bytes(0x44, 0x00, 0x28))
    }

    @Test fun controlPointEncoding() {
        assertArrayEquals(bytes(0x00), FtmsCommand.RequestControl.encode())
        assertArrayEquals(bytes(0x07), FtmsCommand.StartOrResume.encode())
        assertArrayEquals(bytes(0x05, 0xFA, 0x00), FtmsCommand.SetTargetPower(250).encode())
        assertArrayEquals(bytes(0x05, 0x2C, 0x01), FtmsCommand.SetTargetPower(300).encode())
        assertArrayEquals(bytes(0x08, 0x02), FtmsCommand.Pause.encode())
        // 2.5% grade, no wind, crr 0.004, cw 0.51
        assertArrayEquals(bytes(0x11, 0x00, 0x00, 0xFA, 0x00, 0x28, 0x33), FtmsCommand.SetSimulation(2.5).encode())
        // -1% grade is a signed int16
        assertArrayEquals(bytes(0x11, 0x00, 0x00, 0x9C, 0xFF, 0x28, 0x33), FtmsCommand.SetSimulation(-1.0).encode())
    }

    @Test fun controlPointResponse() {
        assertEquals(FtmsResponse(0x05, FtmsResponse.Result.SUCCESS), FtmsResponse.decode(bytes(0x80, 0x05, 0x01)))
        assertEquals(FtmsResponse.Result.CONTROL_NOT_PERMITTED, FtmsResponse.decode(bytes(0x80, 0x05, 0x05))!!.result)
        assertNull(FtmsResponse.decode(bytes(0x05, 0x01)))
    }

    @Test fun featuresAndRange() {
        // machine: cadence (bit1) + power (bit14); targets: power (bit3) + simulation (bit13)
        val f = FtmsFeatures.decode(bytes(0x02, 0x40, 0x00, 0x00, 0x08, 0x20, 0x00, 0x00))
        assertTrue(f.supportsCadence && f.supportsPowerMeasurement && f.supportsTargetPower && f.supportsSimulation)
        val r = PowerRange.decode(bytes(0x00, 0x00, 0xD0, 0x07, 0x05, 0x00))
        assertEquals(PowerRange(0, 2000, 5), r)
        assertEquals(245, r.clamp(247))
        assertEquals(2000, r.clamp(5000))
    }

    @Test fun status() {
        assertEquals(FtmsStatus.TargetPowerChanged(180), FtmsStatus.decode(bytes(0x08, 0xB4, 0x00)))
        assertEquals(FtmsStatus.ControlLost, FtmsStatus.decode(bytes(0xFF)))
    }

    @Test fun heartRate_uint8_and_uint16_with_rr() {
        assertEquals(72, HeartRateMeasurement.decode(bytes(0x00, 0x48)).bpm)
        val m = HeartRateMeasurement.decode(bytes(0x1F, 0x2C, 0x01, 0x0A, 0x00, 0x00, 0x04, 0x00, 0x02))
        assertEquals(300, m.bpm)
        assertEquals(true, m.sensorContact)
        assertEquals(10, m.energyExpendedKj)
        assertEquals(listOf(1000.0, 500.0), m.rrIntervalsMs)
    }

    @Test fun cyclingPower_withCrank() {
        // flags: crank data (bit5); power 230 W; crank revs 100, time 2048 (2 s)
        val m = CyclingPowerMeasurement.decode(bytes(0x20, 0x00, 0xE6, 0x00, 0x64, 0x00, 0x00, 0x08))
        assertEquals(230, m.powerW)
        assertEquals(CrankData(100, 2048), m.crank)
        assertNull(m.wheel)
    }

    @Test fun cyclingPower_skipsOptionalFields() {
        // balance (bit0), torque (bit2), wheel (bit4), crank (bit5), energy (bit11)
        val m = CyclingPowerMeasurement.decode(
            bytes(0x35, 0x08, 0x64, 0x00, 0x64, 0x10, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x08, 0x05, 0x00, 0x00, 0x04, 0x07, 0x00),
        )
        assertEquals(100, m.powerW)
        assertEquals(50.0, m.pedalBalancePercent!!, 1e-9)
        assertEquals(1L, m.wheel!!.revolutions)
        assertEquals(CrankData(5, 1024), m.crank)
        assertEquals(7, m.accumulatedEnergyKj)
    }

    @Test fun csc() {
        val m = CscMeasurement.decode(bytes(0x02, 0x0A, 0x00, 0x00, 0x04))
        assertEquals(CrankData(10, 1024), m.crank)
    }

    @Test fun cadence_fromCrankDeltas_withWrapAndStale() {
        val c = CadenceCalculator(staleAfterMs = 3000)
        assertEquals(0.0, c.update(CrankData(65534, 64512), 0), 1e-9)
        // 2 revs (wrapping) in 1024+... ticks: time 64512 -> 1536 wraps to 2560 ticks = 2.5 s -> 48 rpm
        assertEquals(48.0, c.update(CrankData(0, 1536), 1000), 1e-9)
        // same reading resent: hold
        assertEquals(48.0, c.update(CrankData(0, 1536), 2000), 1e-9)
        // still nothing after > 3 s: zero
        assertEquals(0.0, c.update(CrankData(0, 1536), 4500), 1e-9)
    }

    @Test fun rolesFromServices() {
        assertEquals(
            setOf(DeviceRole.TRAINER, DeviceRole.POWER_METER),
            DeviceRole.fromServices(listOf(GattUuids.FITNESS_MACHINE, GattUuids.CYCLING_POWER, GattUuids.BATTERY)),
        )
        assertEquals("00001826-0000-1000-8000-00805f9b34fb", GattUuids.FITNESS_MACHINE.toString())
    }
}
