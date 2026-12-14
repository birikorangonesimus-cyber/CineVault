package com.onel.bazooka.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/**
 * The anonymous profile: just a nickname that other people see in a room.
 * No account, no sign-up, nothing leaves the phone. Starts as "Guest-1234".
 */
class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("bazooka_profile", Context.MODE_PRIVATE)

    private val _nickname = MutableStateFlow(
        prefs.getString("nickname", null) ?: "Guest-${Random.nextInt(1000, 10000)}".also {
            prefs.edit().putString("nickname", it).apply()
        }
    )
    val nickname: StateFlow<String> = _nickname.asStateFlow()

    /** False until the welcome screen has been finished once. */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(value) = prefs.edit().putBoolean("onboarded", value).apply()

    fun setNickname(value: String) {
        val v = value.take(24)
        _nickname.value = v
        prefs.edit().putString("nickname", v).apply()
    }
}
