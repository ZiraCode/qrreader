package com.ziracode.qrreader

import android.content.Context

/**
 * User preferences: vibration and sound when a code is detected.
 *
 * Stored in the app's preferences (private to the device), like the history:
 * no data ever leaves the phone.
 */
object Settings {

    // stored name kept for data compatibility
    private const val PREFS_NAME = "ajustes"
    // stored name kept for data compatibility
    private const val KEY_VIBRATE = "vibrar"
    // stored name kept for data compatibility
    private const val KEY_SOUND = "sonido"

    /** Vibration when a code is detected. Enabled by default. */
    fun vibrationEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_VIBRATE, true)

    /** Beep when a code is detected. Enabled by default. */
    fun soundEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SOUND, true)

    fun setVibrationEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_VIBRATE, enabled)
            .apply()
    }

    fun setSoundEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SOUND, enabled)
            .apply()
    }
}
