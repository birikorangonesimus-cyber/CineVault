package com.onel.bazooka.settings

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class HapticsLevel(val label: String, val blurb: String) {
    FULL("Full", "Every recoil, clink and lock-on"),
    SUBTLE("Subtle", "Only key moments: play, seek, someone joining"),
    OFF("Off", "No vibration at all"),
}

/** [major] events still fire on SUBTLE; minor ones only on FULL. */
enum class HapticEvent(val major: Boolean, val constant: Int) {
    PLAY_PAUSE(true, HapticFeedbackConstants.CONFIRM),
    SEEK(true, HapticFeedbackConstants.CONTEXT_CLICK),
    PARTY_JOIN(true, HapticFeedbackConstants.CONFIRM),
    TAP(false, HapticFeedbackConstants.VIRTUAL_KEY),
    TICK(false, HapticFeedbackConstants.CLOCK_TICK),
}

/**
 * Single gate every haptic in the app goes through.
 *
 * Follows the phone's system setting automatically: View.performHapticFeedback
 * does nothing when the user turned touch feedback off in Android settings,
 * because we never pass FLAG_IGNORE_GLOBAL_SETTING.
 */
class Haptics(context: Context) {
    private val prefs = context.getSharedPreferences("bazooka_settings", Context.MODE_PRIVATE)

    private val _level = MutableStateFlow(
        prefs.getString(KEY, null)
            ?.let { runCatching { HapticsLevel.valueOf(it) }.getOrNull() }
            ?: HapticsLevel.FULL
    )
    val level: StateFlow<HapticsLevel> = _level.asStateFlow()

    fun setLevel(value: HapticsLevel) {
        _level.value = value
        prefs.edit().putString(KEY, value.name).apply()
    }

    fun perform(view: View, event: HapticEvent) {
        val allowed = when (_level.value) {
            HapticsLevel.FULL -> true
            HapticsLevel.SUBTLE -> event.major
            HapticsLevel.OFF -> false
        }
        if (allowed) view.performHapticFeedback(event.constant)
    }

    private companion object { const val KEY = "haptics_level" }
}
