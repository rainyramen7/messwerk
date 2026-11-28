package com.messwerk.app.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

class LevelSensorManager(context: Context) : SensorEventListener {
    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val resolvedSensor: Sensor?
    private val sensorSourceLabel: String

    init {
        val mgr = sensorManager
        var label = "FUSION"
        resolvedSensor = mgr?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?.also { label = "GYRO+ACC" }
            ?: mgr?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
                ?.also { label = "ROT-VEC" }
            ?: mgr?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?.also { label = "GRAVITY" }
            ?: mgr?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                ?.also { label = "ACCEL" }
        sensorSourceLabel = label
    }

    private val _sample = MutableStateFlow(RawLevelSample(sensorSource = sensorSourceLabel))
    val sample: StateFlow<RawLevelSample> = _sample.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private var sensorThread: HandlerThread? = null
    private var sensorHandler: Handler? = null
    private var isRegistered = false

    private var smoothUx = 0f
    private var smoothUy = 0f
    private var smoothUz = 1f
    private var initialized = false
    private var lastTimestampNs = 0L
    private var wasFlat = true

    @Synchronized
    fun start() {
        if (isRegistered) return
        val mgr = sensorManager ?: return
        val sensor = resolvedSensor ?: return

        val thread = sensorThread?.takeIf { it.isAlive } ?: HandlerThread("messwerk-sensor").also {
            it.start()
            sensorThread = it
            sensorHandler = Handler(it.looper)
        }
        val handler = sensorHandler ?: Handler(thread.looper).also { sensorHandler = it }

        initialized = false
        lastTimestampNs = 0L
        isRegistered = mgr.registerListener(this, sensor, SAMPLING_PERIOD_US, handler)
    }

    @Synchronized
    fun stop() {
        if (!isRegistered) return
        sensorManager?.unregisterListener(this)
        isRegistered = false
    }

    @Synchronized
    fun release() {
        stop()
        sensorThread?.quitSafely()
        sensorThread = null
        sensorHandler = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rawUx: Float
        val rawUy: Float
        val rawUz: Float

        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR,
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                rawUx = rotationMatrix[6]
                rawUy = rotationMatrix[7]
                rawUz = rotationMatrix[8]
            }

            Sensor.TYPE_GRAVITY,
            Sensor.TYPE_ACCELEROMETER -> {
                rawUx = event.values[0]
                rawUy = event.values[1]
                rawUz = event.values[2]
            }

            else -> return
        }

        // Normalize to unit vector BEFORE adaptive smoothing so accel/gravity (9.81 m/s^2)
        // and rotation-vector (1.0) share identical velocity thresholds.
        val mag = sqrt((rawUx * rawUx + rawUy * rawUy + rawUz * rawUz).toDouble()).toFloat()
        if (mag < 1e-4f) return
        val nx = rawUx / mag
        val ny = rawUy / mag
        val nz = rawUz / mag

        if (!initialized) {
            smoothUx = nx
            smoothUy = ny
            smoothUz = nz
            lastTimestampNs = event.timestamp
            initialized = true
        } else {
            val dtSec = ((event.timestamp - lastTimestampNs) * 1e-9).coerceIn(0.002, 0.2)
            lastTimestampNs = event.timestamp

            val delta = abs(nx - smoothUx) + abs(ny - smoothUy) + abs(nz - smoothUz)
            val isRawAccel = event.sensor.type == Sensor.TYPE_ACCELEROMETER
            // Time-constant tau (seconds): snappy on deliberate movement, rock-steady near zero
            val tauSec = when {
                delta > 0.12f -> if (isRawAccel) 0.055 else 0.030
                else -> if (isRawAccel) 0.140 else 0.075
            }
            val alpha = (1.0 - exp(-dtSec / tauSec)).toFloat().coerceIn(0.05f, 0.75f)

            smoothUx += alpha * (nx - smoothUx)
            smoothUy += alpha * (ny - smoothUy)
            smoothUz += alpha * (nz - smoothUz)
        }

        val computed = LevelMath.fromUpVector(
            ux = smoothUx,
            uy = smoothUy,
            uz = smoothUz,
            wasFlat = wasFlat,
            sensorSource = sensorSourceLabel
        )
        wasFlat = computed.isFlatPosture
        _sample.value = computed
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        // 50 Hz explicit cap (avoids OEM-variable 200 Hz drain from SENSOR_DELAY_GAME)
        private const val SAMPLING_PERIOD_US = 20_000
    }
}
