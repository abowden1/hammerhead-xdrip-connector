package io.github.abowden1.karooxdripconnector

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Shared by the app screen and the extension, which run in the same process. */
class Settings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _limits = MutableStateFlow(
        Limits(
            low = prefs.getFloat("low", DEFAULT_LOW.toFloat()).toDouble(),
            high = prefs.getFloat("high", DEFAULT_HIGH.toFloat()).toDouble(),
        ),
    )
    val limits: StateFlow<Limits> = _limits

    private val _units = MutableStateFlow(if (prefs.getBoolean("mmol", false)) Units.MMOL else Units.MGDL)

    /** The last units xDrip reported */
    val units: StateFlow<Units> = _units

    fun setLimits(limits: Limits) {
        _limits.value = limits
        prefs.edit().putFloat("low", limits.low.toFloat()).putFloat("high", limits.high.toFloat()).apply()
    }

    fun setUnits(units: Units) {
        if (units == _units.value) return
        _units.value = units
        prefs.edit().putBoolean("mmol", units == Units.MMOL).apply()
    }

    companion object {
        @Volatile private var instance: Settings? = null

        fun get(context: Context): Settings = instance ?: synchronized(this) {
            instance ?: Settings(context.applicationContext).also { instance = it }
        }
    }
}
