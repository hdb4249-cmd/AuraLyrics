package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.compose.ui.graphics.Color
import com.example.data.UserSettingsEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import kotlin.math.sqrt

data class DeviceAodCapability(
    val isHardwareSupported: Boolean,
    val isSystemAodEnabled: Boolean,
    val detectionType: String,
    val hardwareInfo: String
)

data class AodLaunchDecision(
    val canLaunch: Boolean,
    val reason: String
)

/**
 * Deterministic motion/stillness evaluator for OLED Power Saver mode.
 * Marks the device as stationary once linear acceleration stays below [motionThresholdMs2]
 * continuously for [stationaryHoldMs] milliseconds, and immediately clears stationary state
 * when meaningful movement resumes.
 */
class MotionStationaryEvaluator(
    private val stationaryHoldMs: Long = 5_000L,
    private val motionThresholdMs2: Float = 0.40f
) {
    private var initialized = false
    private var lastMovementTimeMs = 0L
    private var stationary = false

    @Synchronized
    fun onMotionSample(deltaMagnitudeMs2: Float, timestampMs: Long): Boolean {
        val safeDelta = if (deltaMagnitudeMs2.isFinite()) deltaMagnitudeMs2 else 0f
        if (!initialized) {
            initialized = true
            lastMovementTimeMs = timestampMs
            stationary = false
            return stationary
        }
        if (safeDelta >= motionThresholdMs2) {
            lastMovementTimeMs = timestampMs
            stationary = false
        } else if (timestampMs - lastMovementTimeMs >= stationaryHoldMs) {
            stationary = true
        }
        return stationary
    }

    @Synchronized
    fun evaluateIdleAt(timestampMs: Long): Boolean {
        if (!initialized) {
            initialized = true
            lastMovementTimeMs = timestampMs
            stationary = false
            return false
        }
        if (timestampMs - lastMovementTimeMs >= stationaryHoldMs) {
            stationary = true
        }
        return stationary
    }

    @Synchronized
    fun isStationary(): Boolean = stationary

    @Synchronized
    fun reset() {
        initialized = false
        lastMovementTimeMs = 0L
        stationary = false
    }
}

/**
 * System Always-On Display (AOD) & Power Synchronization Manager.
 *
 * Responsibilities:
 * 1. Synchronizes AOD screen brightness with device-configured AOD / ambient display brightness.
 * 2. Synchronizes with system power configs: automatically respects Android Battery Saver
 *    (which shuts off system AOD) and Android Device AOD toggles.
 * 3. Detects if device lacks native AOD hardware (e.g. LCD displays, budget devices) and
 *    provides an independent, in-app configurable AOD engine with custom brightness and power policies.
 * 4. Monitors device motion sensors so OLED Power Saver dims lyrics to 30% and disables
 *    complex background animations whenever the device is stationary.
 */
object SystemAodSyncManager {

    const val OLED_POWER_SAVER_TEXT_BRIGHTNESS = 0.30f
    private const val STATIONARY_DELAY_MS = 5_000L

    private val syncScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _batterySaverActiveFlow = MutableStateFlow(false)
    val batterySaverActiveFlow: StateFlow<Boolean> = _batterySaverActiveFlow.asStateFlow()

    private val _deviceAodCapabilityFlow = MutableStateFlow(
        DeviceAodCapability(
            isHardwareSupported = true,
            isSystemAodEnabled = true,
            detectionType = "Detecting...",
            hardwareInfo = "Analyzing display & system firmware..."
        )
    )
    val deviceAodCapabilityFlow: StateFlow<DeviceAodCapability> = _deviceAodCapabilityFlow.asStateFlow()

    private val _currentAmbientLuxFlow = MutableStateFlow(50f)
    val currentAmbientLuxFlow: StateFlow<Float> = _currentAmbientLuxFlow.asStateFlow()

    private val _isDeviceStationaryFlow = MutableStateFlow(false)
    val isDeviceStationaryFlow: StateFlow<Boolean> = _isDeviceStationaryFlow.asStateFlow()

    private val _hasMotionSensorFlow = MutableStateFlow(false)
    val hasMotionSensorFlow: StateFlow<Boolean> = _hasMotionSensorFlow.asStateFlow()

    private val receiverLock = Any()
    @Volatile
    private var isReceiverRegistered = false
    private val sensorLock = Any()
    private var activeSensorClients = 0
    private var sensorsRegistered = false
    private var sensorManager: SensorManager? = null
    private var lightSensor: Sensor? = null
    private var motionSensor: Sensor? = null
    private var usingLinearAcceleration = false
    private var gravityInitialized = false
    private val gravityVector = FloatArray(3)
    private val motionEvaluator = MotionStationaryEvaluator(stationaryHoldMs = STATIONARY_DELAY_MS)
    private var idleWatchdogJob: Job? = null
    private var capabilityRefreshJob: Job? = null

    private fun scheduleStationaryWatchdog() {
        idleWatchdogJob?.cancel()
        idleWatchdogJob = syncScope.launch {
            delay(STATIONARY_DELAY_MS + 150L)
            val now = try {
                SystemClock.elapsedRealtime()
            } catch (_: Throwable) {
                System.currentTimeMillis()
            }
            val nowStationary = motionEvaluator.evaluateIdleAt(now)
            _isDeviceStationaryFlow.value = nowStationary
        }
    }

    private val lightSensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event?.sensor?.type == Sensor.TYPE_LIGHT) {
                val lux = event.values.firstOrNull() ?: return
                if (lux.isFinite() && lux >= 0f) {
                    _currentAmbientLuxFlow.value = lux
                }
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val motionSensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.values.size < 3) return
            val nowMs = try {
                SystemClock.elapsedRealtime()
            } catch (_: Throwable) {
                System.currentTimeMillis()
            }

            val deltaMagnitude = if (usingLinearAcceleration || event.sensor?.type == Sensor.TYPE_LINEAR_ACCELERATION) {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]
                sqrt(ax * ax + ay * ay + az * az)
            } else {
                // High-pass filter over gravity for standard accelerometer
                if (!gravityInitialized) {
                    gravityVector[0] = event.values[0]
                    gravityVector[1] = event.values[1]
                    gravityVector[2] = event.values[2]
                    gravityInitialized = true
                    0f
                } else {
                    val alpha = 0.8f
                    gravityVector[0] = alpha * gravityVector[0] + (1f - alpha) * event.values[0]
                    gravityVector[1] = alpha * gravityVector[1] + (1f - alpha) * event.values[1]
                    gravityVector[2] = alpha * gravityVector[2] + (1f - alpha) * event.values[2]

                    val lx = event.values[0] - gravityVector[0]
                    val ly = event.values[1] - gravityVector[1]
                    val lz = event.values[2] - gravityVector[2]
                    sqrt(lx * lx + ly * ly + lz * lz)
                }
            }

            val wasStationary = _isDeviceStationaryFlow.value
            val isNowStationary = motionEvaluator.onMotionSample(deltaMagnitude, nowMs)
            _isDeviceStationaryFlow.value = isNowStationary
            if (!isNowStationary && (wasStationary || idleWatchdogJob?.isActive != true)) {
                scheduleStationaryWatchdog()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context == null) return
            updateSystemStates(context)
        }
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        updateSystemStates(appCtx)

        synchronized(receiverLock) {
            if (!isReceiverRegistered) {
                val filter = IntentFilter().apply {
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                    addAction(Intent.ACTION_BATTERY_CHANGED)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                }
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        appCtx.registerReceiver(systemStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                    } else {
                        appCtx.registerReceiver(systemStateReceiver, filter)
                    }
                    isReceiverRegistered = true
                } catch (_: Exception) {
                }
            }
        }

        // Probe motion sensor capability without holding an active listener outside AOD
        synchronized(sensorLock) {
            if (sensorManager == null) {
                try {
                    val sm = appCtx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                    sensorManager = sm
                    lightSensor = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
                    val linearAccel = sm?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
                    if (linearAccel != null) {
                        motionSensor = linearAccel
                        usingLinearAcceleration = true
                    } else {
                        motionSensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                        usingLinearAcceleration = false
                    }
                    _hasMotionSensorFlow.value = motionSensor != null
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Reference-counted sensor acquisition for active Always-On Display surfaces.
     * Registers light & motion sensors only while AOD is visible, preventing 24/7 background battery drain.
     */
    fun acquireAodSensors(context: Context) {
        val appCtx = context.applicationContext
        init(appCtx)
        synchronized(sensorLock) {
            activeSensorClients++
            if (sensorsRegistered) return
            val sm = sensorManager ?: (appCtx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager).also {
                sensorManager = it
            } ?: return
            try {
                if (lightSensor == null) {
                    lightSensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
                }
                lightSensor?.let {
                    sm.registerListener(lightSensorListener, it, SensorManager.SENSOR_DELAY_NORMAL)
                }
                if (motionSensor == null) {
                    val linearAccel = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
                    if (linearAccel != null) {
                        motionSensor = linearAccel
                        usingLinearAcceleration = true
                    } else {
                        motionSensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                        usingLinearAcceleration = false
                    }
                    _hasMotionSensorFlow.value = motionSensor != null
                }
                motionSensor?.let {
                    gravityInitialized = false
                    motionEvaluator.reset()
                    _isDeviceStationaryFlow.value = false
                    val startMs = try {
                        SystemClock.elapsedRealtime()
                    } catch (_: Throwable) {
                        System.currentTimeMillis()
                    }
                    motionEvaluator.onMotionSample(0f, startMs)
                    sm.registerListener(motionSensorListener, it, SensorManager.SENSOR_DELAY_NORMAL)
                    scheduleStationaryWatchdog()
                }
                sensorsRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Releases an AOD sensor hold and unregisters hardware sensors as soon as no AOD surface remains active.
     */
    fun releaseAodSensors() {
        synchronized(sensorLock) {
            if (activeSensorClients > 0) {
                activeSensorClients--
            }
            if (activeSensorClients == 0 && sensorsRegistered) {
                try {
                    sensorManager?.unregisterListener(lightSensorListener)
                    sensorManager?.unregisterListener(motionSensorListener)
                } catch (_: Exception) {
                }
                idleWatchdogJob?.cancel()
                idleWatchdogJob = null
                motionEvaluator.reset()
                gravityInitialized = false
                _isDeviceStationaryFlow.value = false
                sensorsRegistered = false
            }
        }
    }

    internal fun isSensorsActiveForTest(): Boolean = synchronized(sensorLock) { sensorsRegistered }

    fun ambientLuxTier(lux: Float): Int = when {
        lux < 5f -> 0
        lux < 25f -> 1
        lux < 100f -> 2
        lux < 400f -> 3
        else -> 4
    }

    fun isOledPowerSaverEngaged(oledPowerSaverEnabled: Boolean, isStationary: Boolean): Boolean {
        return oledPowerSaverEnabled && isStationary
    }

    fun resolveAodLyricsBrightnessMultiplier(oledPowerSaverEnabled: Boolean, isStationary: Boolean): Float {
        return if (isOledPowerSaverEngaged(oledPowerSaverEnabled, isStationary)) {
            OLED_POWER_SAVER_TEXT_BRIGHTNESS
        } else {
            1.0f
        }
    }

    fun shouldRenderAodComplexAnimations(
        aodEffectsEnabled: Boolean,
        oledPowerSaverEnabled: Boolean,
        isStationary: Boolean
    ): Boolean {
        return aodEffectsEnabled && !isOledPowerSaverEngaged(oledPowerSaverEnabled, isStationary)
    }

    fun scaleOledTextBrightness(color: Color, brightnessMultiplier: Float): Color {
        val m = brightnessMultiplier.coerceIn(0f, 1f)
        if (m >= 0.999f) return color
        return color.copy(
            red = color.red * m,
            green = color.green * m,
            blue = color.blue * m
        )
    }

    fun updateSystemStates(context: Context) {
        val appCtx = context.applicationContext
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = pm?.isPowerSaveMode == true
        _batterySaverActiveFlow.value = isPowerSave

        if (capabilityRefreshJob?.isActive == true) return
        capabilityRefreshJob = syncScope.launch(Dispatchers.IO) {
            try {
                val capability = detectDeviceAodCapability(appCtx)
                _deviceAodCapabilityFlow.value = capability
            } catch (_: Throwable) {}
        }
    }

    /**
     * Determines whether the current device hardware and OS firmware natively support
     * Always-On Display / Ambient Display, and whether it is currently turned ON in system settings.
     */
    fun detectDeviceAodCapability(context: Context): DeviceAodCapability {
        val resolver = context.contentResolver

        fun readSetting(name: String): Int {
            return try {
                val s1 = Settings.Secure.getInt(resolver, name, -1)
                if (s1 != -1) return s1
                Settings.System.getInt(resolver, name, -1)
            } catch (_: Exception) {
                -1
            }
        }

        val aospDoze = readSetting("doze_always_on")
        val oemAodMode = readSetting("aod_mode")
        val oppoAod = readSetting("ambient_display_custom")
        val genericDoze = readSetting("doze_enabled")
        val ambientWake = readSetting("ambient_wake_screen")

        val manufacturer = Build.MANUFACTURER.uppercase()
        val model = Build.MODEL

        val isAnyAodKeyEnabled = (aospDoze == 1 || oemAodMode == 1 || oppoAod == 1 || genericDoze == 1 || ambientWake == 1)
        val hasAnyAodKey = (aospDoze != -1 || oemAodMode != -1 || oppoAod != -1 || genericDoze != -1 || ambientWake != -1)

        return when {
            isAnyAodKeyEnabled -> {
                DeviceAodCapability(
                    isHardwareSupported = true,
                    isSystemAodEnabled = true,
                    detectionType = "Device Ambient / AOD Active",
                    hardwareInfo = "$manufacturer $model (System AOD: ON)"
                )
            }
            hasAnyAodKey -> {
                DeviceAodCapability(
                    isHardwareSupported = true,
                    isSystemAodEnabled = false,
                    detectionType = "Device AOD Hardware Detected",
                    hardwareInfo = "$manufacturer $model (System AOD: OFF in Settings)"
                )
            }
            else -> {
                // Device does not expose native AOD keys or running on standard Android
                // Standalone configurable OLED AOD engine is active!
                DeviceAodCapability(
                    isHardwareSupported = true,
                    isSystemAodEnabled = true,
                    detectionType = "AuraLyrics In-App OLED AOD Engine",
                    hardwareInfo = "$manufacturer $model (In-App Engine Active)"
                )
            }
        }
    }

    /**
     * Checks if Always-On Display should be launched or stay active,
     * taking into account Battery Saver and system AOD settings.
     */
    fun shouldAodLaunch(context: Context, settings: UserSettingsEntity, isManualLaunch: Boolean = false): AodLaunchDecision {
        if (isManualLaunch) {
            return AodLaunchDecision(canLaunch = true, reason = "Manual Preview Launched")
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isBatterySaver = pm?.isPowerSaveMode == true

        // 1. If battery saver is active AND user explicitly turned ON "Respect Battery Saver":
        if (isBatterySaver && settings.aodRespectBatterySaver) {
            return AodLaunchDecision(
                canLaunch = false,
                reason = "Suppressed: Device Battery Saver is ON (policy enabled)"
            )
        }

        // 2. If user allowed in-app engine override, always allow launch regardless of system AOD state
        if (settings.aodForceWhenNoSystemAod) {
            return AodLaunchDecision(
                canLaunch = true,
                reason = "In-App AOD Engine Active"
            )
        }

        // 3. Check Device AOD capability: only suppress if user specifically opted to sync with device AOD and battery saver didn't force it off
        if (settings.aodRespectSystemAod && !isBatterySaver) {
            val capability = detectDeviceAodCapability(context)
            if (capability.isHardwareSupported && !capability.isSystemAodEnabled) {
                return AodLaunchDecision(
                    canLaunch = false,
                    reason = "Suppressed: Device Always-On Display is turned OFF in Android Settings"
                )
            }
        }

        return AodLaunchDecision(
            canLaunch = true,
            reason = "Ready"
        )
    }

    /**
     * Calculates the exact screen brightness float (0.01f to 1.0f)
     * either by syncing with device AOD/ambient brightness or using in-app settings.
     */
    fun resolveAodBrightness(context: Context, settings: UserSettingsEntity): Float {
        val resolver = context.contentResolver
        val safeManual = if (settings.aodManualBrightness.isFinite()) {
            settings.aodManualBrightness.coerceIn(0.01f, 1.0f)
        } else {
            0.15f
        }

        return when (settings.aodBrightnessMode) {
            "Manual" -> safeManual
            "Auto Ambient" -> {
                val rawLux = _currentAmbientLuxFlow.value
                val lux = if (rawLux.isFinite() && rawLux >= 0f) rawLux else 50f
                when {
                    lux < 5f -> 0.02f // Pitch dark / bedside: ultra-dim 2%
                    lux < 25f -> 0.06f // Dim night room: 6%
                    lux < 100f -> 0.15f // Indoor moderate lighting: 15%
                    lux < 400f -> 0.35f // Well-lit office: 35%
                    else -> 0.70f // Bright daylight: 70%
                }
            }
            else -> {
                // "System Sync" - In sync with cached device AOD capability
                val capability = _deviceAodCapabilityFlow.value

                // Try to read device AOD-specific brightness keys
                var aodBrightnessFloat: Float? = null

                // 1. Android standard doze_brightness_float
                try {
                    val dozeFloat = Settings.Secure.getFloat(resolver, "doze_brightness_float", -1f)
                    if (dozeFloat in 0.01f..1.0f) {
                        aodBrightnessFloat = dozeFloat
                    }
                } catch (_: Exception) {}

                // 2. Check aod_brightness in Secure/System (0..255)
                if (aodBrightnessFloat == null) {
                    try {
                        val intVal = Settings.Secure.getInt(resolver, "aod_brightness", -1)
                        if (intVal in 1..255) {
                            aodBrightnessFloat = intVal / 255f
                        }
                    } catch (_: Exception) {}
                }

                if (aodBrightnessFloat == null) {
                    try {
                        val intVal = Settings.System.getInt(resolver, "aod_brightness", -1)
                        if (intVal in 1..255) {
                            aodBrightnessFloat = intVal / 255f
                        }
                    } catch (_: Exception) {}
                }

                // 3. Fallback: if device has no explicit AOD brightness key, scale system screen brightness
                // On standard AMOLED devices, AOD brightness is calibrated between 2% and 25% of active display
                if (aodBrightnessFloat == null) {
                    if (capability.isHardwareSupported) {
                        val sysBrightness = try {
                            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 100)
                        } catch (_: Exception) {
                            100
                        }
                        // Scale 0..255 to a safe, low-power ambient range (0.02f to 0.35f)
                        val scaled = (sysBrightness / 255f) * 0.22f
                        aodBrightnessFloat = scaled.coerceIn(0.02f, 0.35f)
                    } else {
                        // Hardware AOD not supported on this device -> use in-app configured brightness!
                        aodBrightnessFloat = settings.aodManualBrightness.coerceIn(0.01f, 1.0f)
                    }
                }

                aodBrightnessFloat.coerceIn(0.01f, 1.0f)
            }
        }
    }

    /**
     * Applies the computed brightness to an Activity or DreamService Window.
     */
    fun applyBrightnessToWindow(window: Window, brightness: Float) {
        try {
            val safeBrightness = if (brightness.isFinite()) brightness.coerceIn(0.01f, 1.0f) else 0.15f
            val lp = window.attributes
            lp.screenBrightness = safeBrightness
            window.attributes = lp
        } catch (_: Exception) {
        }
    }

    /**
     * Opens device-level Android AOD, Lockscreen, or Display Settings so user can
     * toggle native AOD on or off or configure OEM ambient display.
     */
    fun openDeviceAodSettings(context: Context) {
        val attempts = listOf(
            // Samsung AOD Settings
            Intent("com.samsung.android.app.aodservice.AODSettingsActivity"),
            // Pixel / AOSP Ambient Display
            Intent("android.settings.DOZE_SETTINGS"),
            // Lockscreen & Display Settings
            Intent(Settings.ACTION_DISPLAY_SETTINGS)
        )

        for (intent in attempts) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }
}
