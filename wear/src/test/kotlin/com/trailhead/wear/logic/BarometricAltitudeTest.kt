package com.trailhead.wear.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarometricAltitudeTest {
    @Test
    fun uncalibratedHasNoAltitude() {
        val baro = BarometricAltitude()
        assertFalse(baro.isCalibrated)
        assertNull(baro.altitudeM(1013.25))
    }

    @Test
    fun firstCalibrationRoundTripsExactly() {
        val baro = BarometricAltitude()
        baro.calibrate(900.0, 1000.0)
        assertTrue(baro.isCalibrated)
        assertEquals(1000.0, baro.altitudeM(900.0)!!, 0.01)
    }

    @Test
    fun lowerPressureMeansHigherAltitude() {
        val baro = BarometricAltitude()
        baro.calibrate(900.0, 1000.0)
        assertEquals(1092.0, baro.altitudeM(890.0)!!, 1.0)
    }

    @Test
    fun twelveHectopascalsIsAboutOneHundredMetersNearSeaLevel() {
        val baro = BarometricAltitude()
        baro.calibrate(1013.25, 0.0)
        assertEquals(100.4, baro.altitudeM(1001.25)!!, 1.0)
    }

    @Test
    fun laterCalibrationsMoveTheReferenceOnlySlightly() {
        val baro = BarometricAltitude()
        baro.calibrate(1013.25, 0.0)
        baro.calibrate(1013.25, 10.0) // a noisy GPS reading 10 m high
        assertEquals(0.1, baro.altitudeM(1013.25)!!, 0.2)
    }

    @Test
    fun invalidInputsAreIgnored() {
        val baro = BarometricAltitude()
        baro.calibrate(Double.NaN, 100.0)
        baro.calibrate(1000.0, Double.NaN)
        baro.calibrate(-5.0, 100.0)
        assertFalse(baro.isCalibrated)
        baro.calibrate(1000.0, 100.0)
        assertNull(baro.altitudeM(Double.NaN))
        assertNull(baro.altitudeM(0.0))
    }

    @Test
    fun resetForgetsCalibration() {
        val baro = BarometricAltitude()
        baro.calibrate(1000.0, 100.0)
        baro.reset()
        assertNull(baro.altitudeM(1000.0))
    }
}
