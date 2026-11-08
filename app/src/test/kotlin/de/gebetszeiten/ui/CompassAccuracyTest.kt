package de.gebetszeiten.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Was die Qibla-Ansicht zur Genauigkeit sagt: nichts, „genau“, „ungenau“ samt Acht oder „flach halten“. */
class CompassAccuracyTest {

    private val high = 3
    private val medium = 2
    private val low = 1
    private val unreliable = 0

    @Test fun `ohne Sensor gibt es keine Genauigkeit`() {
        assertNull(compassAccuracy(null))
    }

    @Test fun `vor der ersten Messung wird nichts behauptet`() {
        // Sonst blitzte beim Öffnen „genau“ auf, bevor der Sensor etwas sagt.
        assertEquals(CompassAccuracy.WAITING, compassAccuracy(DeviceHeading(0f, measured = false, sensorAccuracy = high)))
        assertEquals(CompassAccuracy.WAITING, compassAccuracy(DeviceHeading(0f, measured = false, sensorAccuracy = low)))
    }

    @Test fun `ohne Meldung des Magnetometers wird nichts behauptet`() {
        // Der Fehler aus dem Gerätetest: Lage gemessen, Magnetometer still, und doch stand „genau“ da.
        assertEquals(CompassAccuracy.WAITING, compassAccuracy(DeviceHeading(120f, sensorAccuracy = null)))
    }

    @Test fun `hohe Genauigkeit heisst genau`() {
        assertEquals(CompassAccuracy.GOOD, compassAccuracy(DeviceHeading(120f, sensorAccuracy = high)))
    }

    @Test fun `mittlere Genauigkeit sagt nichts`() {
        assertEquals(CompassAccuracy.UNSURE, compassAccuracy(DeviceHeading(120f, sensorAccuracy = medium)))
    }

    @Test fun `niedrige Genauigkeit heisst ungenau`() {
        assertEquals(CompassAccuracy.POOR, compassAccuracy(DeviceHeading(120f, sensorAccuracy = low)))
        assertEquals(CompassAccuracy.POOR, compassAccuracy(DeviceHeading(120f, sensorAccuracy = unreliable)))
    }

    @Test fun `grosse Fehlerschaetzung schlaegt hohe Genauigkeit`() {
        assertEquals(CompassAccuracy.POOR, compassAccuracy(DeviceHeading(120f, sensorAccuracy = high, headingErrorDeg = 30f)))
        assertEquals(CompassAccuracy.GOOD, compassAccuracy(DeviceHeading(120f, sensorAccuracy = high, headingErrorDeg = 5f)))
    }

    @Test fun `aufrecht gehalten heisst flach halten`() {
        assertEquals(CompassAccuracy.TILTED, compassAccuracy(DeviceHeading(120f, sensorAccuracy = high, flat = false)))
    }

    @Test fun neigung() {
        assertTrue(isFlat(1f))
        assertTrue(isFlat(0.8f))
        assertFalse(isFlat(0.5f))
        assertFalse(isFlat(-1f))
    }

    @Test fun fehlerschaetzung() {
        assertNull(headingErrorDegrees(floatArrayOf(0f, 0f, 0f, 1f)))
        assertNull(headingErrorDegrees(floatArrayOf(0f, 0f, 0f, 1f, -1f)))
        assertEquals(30f, headingErrorDegrees(floatArrayOf(0f, 0f, 0f, 1f, Math.toRadians(30.0).toFloat()))!!, 0.01f)
    }
}
