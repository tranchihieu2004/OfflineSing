package com.tranchihieu.offlinesing.feature.player

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToneArmTest {

    private val degrees = 100f

    @Test
    fun liftingLeavesThePivotWhereItIs() {
        assertEquals(armPoint(0f, degrees, lift = 0f), armPoint(0f, degrees, lift = 1f))
    }

    @Test
    fun liftingRaisesTheNeedleEndTheMost() {
        fun rise(distance: Float) =
            armPoint(distance, degrees, lift = 0f).y - armPoint(distance, degrees, lift = 1f).y

        assertTrue(rise(ARM_LENGTH) > rise(ARM_LENGTH / 2))
        assertTrue(rise(ARM_LENGTH / 2) > 0f)
        assertTrue(armPoint(ARM_LENGTH, degrees, lift = 1f).scale > 1f)
    }

    @Test
    fun theCounterweightDipsAsTheNeedleRises() {
        assertTrue(armPoint(-0.09f, degrees, lift = 1f).y > armPoint(-0.09f, degrees, lift = 0f).y)
    }

    @Test
    fun theShadowTouchesALoweredArmAndFallsAwayFromARaisedOne() {
        val down = armPoint(ARM_LENGTH, degrees, lift = 0f)
        val up = armPoint(ARM_LENGTH, degrees, lift = 1f)

        assertEquals(down.x, down.shadowX, 0f)
        assertEquals(down.y, down.shadowY, 0f)
        assertTrue(abs(up.shadowX - up.x) > 0.05f)
    }

    @Test
    fun theShadowOfTheRaisedNeedleFallsOnTheRecord() {
        for (progress in listOf(0f, 0.5f, 1f)) {
            val tip = armPoint(ARM_LENGTH, armDegrees(progress), lift = 1f)

            assertTrue(hypot(tip.shadowX - RECORD_X, tip.shadowY - RECORD_Y) < RECORD_RADIUS)
        }
    }
}
