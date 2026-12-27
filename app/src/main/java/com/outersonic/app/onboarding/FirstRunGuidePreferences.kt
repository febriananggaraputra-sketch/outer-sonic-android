package com.outersonic.app.onboarding

import android.content.Context
import android.content.SharedPreferences

/** Stores first-run guide completion independently of playback and DSP settings. */
class FirstRunGuidePreferences(context: Context) {
    private val preferences: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun isComplete(): Boolean = preferences.getBoolean(KEY_COMPLETED, false)

    fun setCompleted(completed: Boolean) {
        preferences.edit().putBoolean(KEY_COMPLETED, completed).apply()
    }

    companion object {
        private const val PREFERENCES_NAME = "outer_sonic_first_run_guide"
        private const val KEY_COMPLETED = "first_run_guide_completed_v1"
    }
}
