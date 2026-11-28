package com.messwerk.app.sensor

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticController(context: Context) {
    private val vibrator: Vibrator? = run {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private val hasHardwareVibrator: Boolean = vibrator?.hasVibrator() == true

    private val lockEffect: VibrationEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
    } else {
        VibrationEffect.createOneShot(14L, 180)
    }

    private val tickEffect: VibrationEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
    } else {
        VibrationEffect.createOneShot(8L, 110)
    }

    /** Crisp single mechanical detent for 0° / 45° / 90° alignment locks. */
    fun alignmentLockClick() {
        if (!hasHardwareVibrator) return
        runCatching { vibrator?.vibrate(lockEffect) }
    }

    /** Ultra-subtle micro-tick for ET 66 hardware buttons and 10mm ruler detents. */
    fun subtleTick() {
        if (!hasHardwareVibrator) return
        runCatching { vibrator?.vibrate(tickEffect) }
    }
}
