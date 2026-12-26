package de.motolean.pro.data

import android.content.Context
import de.motolean.pro.model.AppSettings
import de.motolean.pro.model.CalibrationData
import de.motolean.pro.model.CockpitWidgetMode
import de.motolean.pro.model.FusionAlgorithm
import de.motolean.pro.model.MountOrientation
import de.motolean.pro.model.OrientationLock
import de.motolean.pro.model.SensorRateMode
import de.motolean.pro.model.SensorSourceType
import de.motolean.pro.model.SpeedUnit

class PreferencesRepository(context: Context) {

    private val prefs = context.getSharedPreferences("motolean_pro_prefs", Context.MODE_PRIVATE)

    fun loadCalibration(): CalibrationData {
        val orientName = prefs.getString("cal_orient", MountOrientation.PORTRAIT.name)
        val orient = runCatching { MountOrientation.valueOf(orientName ?: "") }
            .getOrDefault(MountOrientation.PORTRAIT)
        return CalibrationData(
            isCalibrated = prefs.getBoolean("cal_done", false) &&
                (orient != MountOrientation.AUTO || prefs.contains("cal_display_rotation")),
            upX = prefs.getFloat("cal_ux", 0f),
            upY = prefs.getFloat("cal_uy", 0.7071068f),
            upZ = prefs.getFloat("cal_uz", 0.7071068f),
            mountTiltDeg = prefs.getFloat("cal_tilt", 45f),
            mountOrientation = orient,
            rollTrimDeg = prefs.getFloat("cal_roll_trim", 0f),
            pitchTrimDeg = prefs.getFloat("cal_pitch_trim", 0f),
            yawOffsetDeg = prefs.getFloat("cal_yaw_offset", 0f),
            calibratedAtMillis = prefs.getLong("cal_time", 0L),
            calibratedDisplayRotationDeg = prefs.getInt("cal_display_rotation", 0)
        )
    }

    fun saveCalibration(cal: CalibrationData) {
        prefs.edit()
            .putBoolean("cal_done", cal.isCalibrated)
            .putFloat("cal_ux", cal.upX)
            .putFloat("cal_uy", cal.upY)
            .putFloat("cal_uz", cal.upZ)
            .putFloat("cal_tilt", cal.mountTiltDeg)
            .putString("cal_orient", cal.mountOrientation.name)
            .putFloat("cal_roll_trim", cal.rollTrimDeg)
            .putFloat("cal_pitch_trim", cal.pitchTrimDeg)
            .putFloat("cal_yaw_offset", cal.yawOffsetDeg)
            .putLong("cal_time", cal.calibratedAtMillis)
            .putInt("cal_display_rotation", cal.calibratedDisplayRotationDeg)
            .apply()
    }

    fun loadSettings(): AppSettings {
        fun <T : Enum<T>> readEnum(key: String, default: T, parser: (String) -> T): T {
            val raw = prefs.getString(key, null) ?: return default
            return runCatching { parser(raw) }.getOrDefault(default)
        }
        return AppSettings(
            sensorSource = readEnum("set_sensor_src", SensorSourceType.GAME_ROTATION_VECTOR, SensorSourceType::valueOf),
            fusionAlgorithm = readEnum("set_fusion", FusionAlgorithm.COMPLEMENTARY_GPS, FusionAlgorithm::valueOf),
            sensorRateMode = readEnum("set_rate", SensorRateMode.GAME, SensorRateMode::valueOf),
            filterAlpha = prefs.getFloat("set_alpha", 0.22f).coerceIn(0.05f, 0.65f),
            centripetalMinSpeedKmh = prefs.getFloat("set_min_spd", 15f).coerceIn(10f, 45f),
            cornerThresholdDeg = prefs.getFloat("set_corner_thr", 15f).coerceIn(8f, 30f),
            maxGaugeAngleDeg = prefs.getInt("set_max_gauge", 55).coerceIn(45, 65),
            warningAngleDeg = prefs.getFloat("set_warn_ang", 42f).coerceIn(25f, 60f),
            alarmAngleDeg = prefs.getFloat("set_alarm_ang", 48f).coerceIn(30f, 65f),
            showDecimals = prefs.getBoolean("set_decimals", false),
            speedUnit = readEnum("set_unit", SpeedUnit.KMH, SpeedUnit::valueOf),
            audioAlertEnabled = prefs.getBoolean("set_audio", true),
            hapticAlertEnabled = prefs.getBoolean("set_haptic", true),
            keepScreenOn = prefs.getBoolean("set_keep_on", true),
            highContrastSunlight = prefs.getBoolean("set_sunlight", false),
            swapLeftRight = prefs.getBoolean("set_swap_lr", false),
            autoResetPeaksOnStart = prefs.getBoolean("set_auto_reset", true),
            cockpitWidgetMode = readEnum("set_widget", CockpitWidgetMode.KAMM_CIRCLE, CockpitWidgetMode::valueOf),
            orientationLock = readEnum("set_orient_lock", OrientationLock.FREE, OrientationLock::valueOf),
            loggingRateHz = prefs.getInt("set_log_hz", 10).coerceIn(5, 20),
            demoModeEnabled = prefs.getBoolean("set_demo", false)
        )
    }

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString("set_sensor_src", s.sensorSource.name)
            .putString("set_fusion", s.fusionAlgorithm.name)
            .putString("set_rate", s.sensorRateMode.name)
            .putFloat("set_alpha", s.filterAlpha)
            .putFloat("set_min_spd", s.centripetalMinSpeedKmh)
            .putFloat("set_corner_thr", s.cornerThresholdDeg)
            .putInt("set_max_gauge", s.maxGaugeAngleDeg)
            .putFloat("set_warn_ang", s.warningAngleDeg)
            .putFloat("set_alarm_ang", s.alarmAngleDeg)
            .putBoolean("set_decimals", s.showDecimals)
            .putString("set_unit", s.speedUnit.name)
            .putBoolean("set_audio", s.audioAlertEnabled)
            .putBoolean("set_haptic", s.hapticAlertEnabled)
            .putBoolean("set_keep_on", s.keepScreenOn)
            .putBoolean("set_sunlight", s.highContrastSunlight)
            .putBoolean("set_swap_lr", s.swapLeftRight)
            .putBoolean("set_auto_reset", s.autoResetPeaksOnStart)
            .putString("set_widget", s.cockpitWidgetMode.name)
            .putString("set_orient_lock", s.orientationLock.name)
            .putInt("set_log_hz", s.loggingRateHz)
            .putBoolean("set_demo", s.demoModeEnabled)
            .apply()
    }
}
