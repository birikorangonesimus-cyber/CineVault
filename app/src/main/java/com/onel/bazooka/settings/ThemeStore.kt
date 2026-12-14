package com.onel.bazooka.settings

import android.content.Context
import com.onel.bazooka.ui.theme.AppTheme
import com.onel.bazooka.ui.theme.AppearanceMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Remembers the look (theme), whether it's light or dark, and the animated backdrop switch. */
class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("bazooka_settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        prefs.getString(KEY, null)
            ?.let { runCatching { AppTheme.valueOf(it) }.getOrNull() }
            ?: AppTheme.BAZOOKA
    )
    val theme: StateFlow<AppTheme> = _theme.asStateFlow()

    fun set(value: AppTheme) {
        _theme.value = value
        prefs.edit().putString(KEY, value.name).apply()
    }

    private val _mode = MutableStateFlow(
        prefs.getString(MODE_KEY, null)
            ?.let { runCatching { AppearanceMode.valueOf(it) }.getOrNull() }
            ?: AppearanceMode.DARK        // the app has always been dark, so keep that until the person changes it
    )
    val mode: StateFlow<AppearanceMode> = _mode.asStateFlow()

    fun setMode(value: AppearanceMode) {
        _mode.value = value
        prefs.edit().putString(MODE_KEY, value.name).apply()
    }

    private val _ambient = MutableStateFlow(prefs.getBoolean(AMBIENT_KEY, true))
    /** Slowly drifting colored glows behind the screens. Off saves a little battery. */
    val ambient: StateFlow<Boolean> = _ambient.asStateFlow()

    fun setAmbient(value: Boolean) {
        _ambient.value = value
        prefs.edit().putBoolean(AMBIENT_KEY, value).apply()
    }

    private companion object {
        const val KEY = "app_theme"
        const val MODE_KEY = "appearance_mode"
        const val AMBIENT_KEY = "ambient_backdrop"
    }
}
