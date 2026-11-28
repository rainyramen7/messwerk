package com.messwerk.app.data

import android.content.Context
import android.content.SharedPreferences
import com.messwerk.app.ruler.RulerMath

enum class SurfaceFinish(val badge: String) {
    ALUMINUM("ALU"),
    SLATE("SLT"),
    SYSTEM("SYS");

    fun next(): SurfaceFinish = when (this) {
        ALUMINUM -> SLATE
        SLATE -> SYSTEM
        SYSTEM -> ALUMINUM
    }
}

class MesswerkPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSurfaceFinish(): SurfaceFinish {
        val raw = prefs.getString(KEY_SURFACE_FINISH, SurfaceFinish.ALUMINUM.name)
        return SurfaceFinish.entries.firstOrNull { it.name == raw } ?: SurfaceFinish.ALUMINUM
    }

    fun setSurfaceFinish(finish: SurfaceFinish) {
        prefs.edit().putString(KEY_SURFACE_FINISH, finish.name).apply()
    }

    fun getRulerCalibrationFactor(): Float =
        prefs.getFloat(KEY_RULER_CAL_FACTOR, 1.0f)
            .coerceIn(RulerMath.MIN_CAL_FACTOR, RulerMath.MAX_CAL_FACTOR)

    fun setRulerCalibrationFactor(factor: Float) {
        prefs.edit()
            .putFloat(KEY_RULER_CAL_FACTOR, factor.coerceIn(RulerMath.MIN_CAL_FACTOR, RulerMath.MAX_CAL_FACTOR))
            .apply()
    }

    fun getRulerShowInches(): Boolean =
        prefs.getBoolean(KEY_RULER_INCHES, false)

    fun setRulerShowInches(show: Boolean) {
        prefs.edit().putBoolean(KEY_RULER_INCHES, show).apply()
    }

    fun getDbOffset(): Int =
        prefs.getInt(KEY_DB_OFFSET, 0).coerceIn(-12, 12)

    fun setDbOffset(offsetDb: Int) {
        prefs.edit().putInt(KEY_DB_OFFSET, offsetDb.coerceIn(-12, 12)).apply()
    }

    companion object {
        private const val PREFS_NAME = "messwerk_m1_prefs"
        private const val KEY_SURFACE_FINISH = "surface_finish"
        private const val KEY_RULER_CAL_FACTOR = "ruler_cal_factor"
        private const val KEY_RULER_INCHES = "ruler_show_inches"
        private const val KEY_DB_OFFSET = "db_offset"
    }
}
