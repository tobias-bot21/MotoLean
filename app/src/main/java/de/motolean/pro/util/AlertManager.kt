package de.motolean.pro.util

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class AlertManager(context: Context) {

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            mgr.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }.getOrNull()

    private val toneGenerator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
    }.getOrNull()

    private var lastAlertMs = 0L

    fun triggerLeanAlert(level: Int, audioEnabled: Boolean, hapticEnabled: Boolean) {
        val now = System.currentTimeMillis()
        val cooldown = if (level >= 2) 450L else 1100L
        if (now - lastAlertMs < cooldown) return
        lastAlertMs = now

        if (hapticEnabled) {
            runCatching {
                val duration = if (level >= 2) 110L else 45L
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            }
        }
        if (audioEnabled) {
            runCatching {
                val tone = if (level >= 2) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP
                toneGenerator?.startTone(tone, if (level >= 2) 160 else 80)
            }
        }
    }

    fun triggerCalibrationSuccess() {
        runCatching {
            vibrator?.vibrate(VibrationEffect.createOneShot(140L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
        runCatching {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 180)
        }
    }

    fun triggerShortTick() {
        runCatching {
            vibrator?.vibrate(VibrationEffect.createOneShot(28L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun release() {
        runCatching { toneGenerator?.release() }
    }
}
