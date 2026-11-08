package de.gebetszeiten.ui

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import de.gebetszeiten.prayer.QiblaMath

/**
 * Geräte-Azimut zu geografisch Nord und was über seine Verlässlichkeit bekannt ist.
 *
 * [measured]: ob schon eine Lage gemessen wurde.
 * [sensorAccuracy]: Kalibrierstand des Magnetometers, `SENSOR_STATUS_*`;
 * `null`, solange der Sensor noch nichts gemeldet hat.
 * [headingErrorDeg]: Fehlerschätzung des Rotationssensors in Grad, falls er eine liefert.
 * [flat]: ob das Telefon flach genug liegt, damit der Azimut stimmt.
 */
data class DeviceHeading(
    val azimuth: Float,
    val measured: Boolean = true,
    val sensorAccuracy: Int? = SensorManager.SENSOR_STATUS_ACCURACY_HIGH,
    val headingErrorDeg: Float? = null,
    val flat: Boolean = true,
)

/** Was die Qibla-Ansicht über die Genauigkeit sagt. */
enum class CompassAccuracy { WAITING, UNSURE, GOOD, POOR, TILTED }

/** Ab dieser geschätzten Abweichung gilt die Richtung als ungenau. */
internal const val MAX_HEADING_ERROR_DEG = 15f

/** Neigung, bis zu der das Telefon als flach gilt. cos 45° ≈ 0,707. */
internal const val FLAT_MIN_COS = 0.707f

/**
 * Android kalibriert den Magnetsensor selbst, laufend im Hintergrund; eine
 * App kann das weder auslösen noch abfragen, nur die Selbsteinschätzung des
 * Sensors lesen. Gelesen wird sie am Magnetometer, nicht am Rotationssensor:
 * Der fusionierte Rotationssensor meldet auf Qualcomm-Geräten fast immer
 * „hoch“, auch wenn das Magnetometer gar nicht kalibriert ist. So stand
 * „genau“ schon beim Öffnen da, während der Pfeil daneben lag.
 *
 * „genau“ erst bei hoher Genauigkeit, die Acht erst bei niedriger. Dazwischen
 * sagt die Ansicht nichts, damit die Anzeige nicht hin und her springt.
 */
internal fun compassAccuracy(heading: DeviceHeading?): CompassAccuracy? {
    if (heading == null) return null
    val acc = heading.sensorAccuracy
    val err = heading.headingErrorDeg
    return when {
        !heading.measured || acc == null -> CompassAccuracy.WAITING
        !heading.flat -> CompassAccuracy.TILTED
        err != null && err > MAX_HEADING_ERROR_DEG -> CompassAccuracy.POOR
        acc <= SensorManager.SENSOR_STATUS_ACCURACY_LOW -> CompassAccuracy.POOR
        acc >= SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> CompassAccuracy.GOOD
        else -> CompassAccuracy.UNSURE
    }
}

/** Ob das Telefon flach genug liegt: [cosTilt] ist der Kosinus des Winkels zwischen Bildschirmnormale und oben. */
internal fun isFlat(cosTilt: Float): Boolean = cosTilt >= FLAT_MIN_COS

/** Fehlerschätzung des Rotationssensors in Grad, `values[4]` in Radiant; `null`, wenn er keine liefert. */
internal fun headingErrorDegrees(values: FloatArray): Float? =
    if (values.size >= 5 && values[4] > 0f) Math.toDegrees(values[4].toDouble()).toFloat() else null

/**
 * Geräte-Azimut (0..360 von geografisch Nord, Missweisung für [lat]/[lng] eingerechnet),
 * geglättet; null wenn kein Rotationssensor.
 */
@Composable
fun rememberDeviceAzimuth(lat: Double, lng: Double): DeviceHeading? {
    val context = LocalContext.current
    val sensorManager = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val rotationSensor = remember { sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) }
    val magneticSensor = remember { sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    var azimuth by remember { mutableStateOf<Float?>(null) }
    var magAccuracy by remember { mutableStateOf<Int?>(null) }
    var rotationAccuracy by remember { mutableStateOf<Int?>(null) }
    var headingError by remember { mutableStateOf<Float?>(null) }
    var flat by remember { mutableStateOf(true) }

    DisposableEffect(rotationSensor, magneticSensor, lat, lng) {
        if (rotationSensor == null) {
            onDispose { }
        } else {
            // Missweisung (Ost positiv) einmal pro Effekt; Höhe 0 genügt für diese Genauigkeit.
            val declination = GeomagneticField(
                lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis(),
            ).declination
            val matrix = FloatArray(9)
            val remapped = FloatArray(9)
            val orientation = FloatArray(3)
            // Bildschirmdrehung einmal pro Effekt lesen, nicht bei jedem Ereignis.
            val (axisX, axisY) = when (displayRotation(context)) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            val rotationListener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    SensorManager.remapCoordinateSystem(matrix, axisX, axisY, remapped)
                    SensorManager.getOrientation(remapped, orientation)
                    val magnetic = QiblaMath.normalizeDegrees(Math.toDegrees(orientation[0].toDouble()).toFloat())
                    azimuth = lowPass(QiblaMath.trueAzimuth(magnetic, declination), azimuth)
                    // matrix[8]: z-Anteil der Bildschirmnormale in Weltkoordinaten.
                    flat = isFlat(matrix[8])
                    headingError = headingErrorDegrees(event.values)
                    rotationAccuracy = event.accuracy
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                    rotationAccuracy = accuracy
                }
            }
            // Das Magnetometer nur für seinen Kalibrierstand.
            val magneticListener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    magAccuracy = event.accuracy
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                    magAccuracy = accuracy
                }
            }
            sensorManager.registerListener(rotationListener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
            if (magneticSensor != null) {
                sensorManager.registerListener(magneticListener, magneticSensor, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose {
                sensorManager.unregisterListener(rotationListener)
                sensorManager.unregisterListener(magneticListener)
            }
        }
    }

    if (rotationSensor == null) return null
    // Ohne Magnetometer bleibt nur die Angabe des Rotationssensors.
    val accuracy = if (magneticSensor != null) magAccuracy else rotationAccuracy
    return DeviceHeading(
        azimuth = azimuth ?: 0f,
        measured = azimuth != null,
        sensorAccuracy = accuracy,
        headingErrorDeg = headingError,
        flat = flat,
    )
}

/** Zirkulärer Tiefpass (Wraparound-sicher) gegen Zittern. */
private fun lowPass(new: Float, old: Float?): Float {
    if (old == null) return new
    var delta = new - old
    if (delta > 180f) delta -= 360f
    if (delta < -180f) delta += 360f
    return QiblaMath.normalizeDegrees(old + 0.15f * delta)
}

@Suppress("DEPRECATION")
private fun displayRotation(context: Context): Int =
    (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
