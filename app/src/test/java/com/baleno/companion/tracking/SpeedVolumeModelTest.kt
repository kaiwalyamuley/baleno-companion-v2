package com.baleno.companion.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Speed-adaptive volume, tested like a drive: each speed reading is applied to the volume the
 * way the head unit would, and we check what you'd hear.
 * Head unit used here: 30 volume levels (so one "step" = 2 levels), parked volume 10.
 */
class SpeedVolumeModelTest {
    private lateinit var m: SpeedVolumeModel
    private var volume = 10
    private val max = 30

    @Before fun setUp() { m = SpeedVolumeModel(); volume = 10 }

    /** Feeds one speed reading and applies the result like the real head unit. */
    private fun drive(kmh: Int, level: String = "medium"): Int {
        m.onSpeed(kmh.toDouble(), level, volume, max)?.let { volume = it }
        return volume
    }

    @Test fun parked_leavesVolumeAlone() {
        assertNull(m.onSpeed(0.0, "medium", 10, max))
        assertEquals(10, drive(0))
        assertEquals(10, drive(25))           // below the first step (32 km/h)
    }

    @Test fun speedingUp_raisesVolumeStepByStep() {
        assertEquals(10, drive(20))
        assertEquals(12, drive(32))           // +1 step
        assertEquals(12, drive(50))
        assertEquals(14, drive(64))           // +2 steps
        assertEquals(16, drive(96))           // +3 steps (Medium's maximum)
        assertEquals(16, drive(130))          // never more than 3 steps on Medium
    }

    @Test fun slowingDown_lowersVolume_withHysteresis() {
        drive(70)                              // +2 steps → 14
        assertEquals(14, drive(60))           // still above 64 − 8 km/h: no hunting
        assertEquals(12, drive(55))           // below 56 → back to +1
        assertEquals(12, drive(28))           // above 32 − 8 = 24 → still +1
        assertEquals(10, drive(20))           // back to your parked volume
        assertEquals(10, drive(0))
    }

    @Test fun yourOwnVolumeChange_becomesTheNewBase() {
        drive(70)                              // 14 (base 10 + 2 steps)
        volume = 20                            // you turn it up while driving
        assertEquals(20, drive(70))           // kept as is (new base 16 + 2 steps)
        assertEquals(16, m.base)
        assertEquals(16, drive(0))            // stopping returns to *your* new level
    }

    @Test fun zeroOrMuted_isNeverBoosted() {
        volume = 0
        assertEquals(0, drive(40))
        assertEquals(0, drive(120))
    }

    @Test fun turningItOff_givesYourVolumeBack() {
        drive(64)                              // 14
        assertEquals(10, m.onSpeed(64.0, "off", volume, max))
    }

    @Test fun turningItOff_afterYouChangedVolume_leavesYourChoice() {
        drive(64)                              // 14
        volume = 22                            // your own change
        assertNull(m.onSpeed(64.0, "off", volume, max))
    }

    @Test fun tripEnd_restoresParkedVolume() {
        drive(100)                             // 16
        assertEquals(10, m.restore(volume))
    }

    @Test fun lowLevel_isGentle() {
        assertEquals(10, drive(40, "low"))
        assertEquals(12, drive(45, "low"))
        assertEquals(14, drive(90, "low"))
        assertEquals(14, drive(140, "low"))   // Low stops at +2 steps
    }

    @Test fun highLevel_onA15StepHeadUnit() {
        val small = SpeedVolumeModel()
        var v = 6
        fun go(kmh: Int) { small.onSpeed(kmh.toDouble(), "high", v, 15)?.let { v = it } }
        go(24); assertEquals(7, v)            // 1 level per step on a 15-level unit
        go(130); assertEquals(11, v)          // +5 steps (High's maximum)
    }

    // ── Digital boost steps (used when Android's volume is fixed at maximum) ──

    @Test fun boostSteps_followSpeedWithHysteresis() {
        var s = 0
        s = SpeedVolumeModel.nextSteps(20.0, "medium", s); assertEquals(0, s)
        s = SpeedVolumeModel.nextSteps(40.0, "medium", s); assertEquals(1, s)
        s = SpeedVolumeModel.nextSteps(100.0, "medium", s); assertEquals(3, s)
        s = SpeedVolumeModel.nextSteps(90.0, "medium", s); assertEquals(3, s)   // 90 ≥ 96 − 8
        s = SpeedVolumeModel.nextSteps(85.0, "medium", s); assertEquals(2, s)
        s = SpeedVolumeModel.nextSteps(0.0, "medium", s); assertEquals(0, s)
    }

    @Test fun boostSteps_offIsZero() {
        assertEquals(0, SpeedVolumeModel.nextSteps(120.0, "off", 3))
    }

    @Test fun boostSteps_highMaxesAtFive() {
        assertEquals(5, SpeedVolumeModel.nextSteps(140.0, "high", 0))
    }

    @Test fun neverGoesAboveMaximum() {
        volume = 29
        assertEquals(30, drive(100))
    }
}
