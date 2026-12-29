package com.bankscope.settings

import android.content.Context

/** User preferences for privacy and appearance. Plain prefs: none of these values are secret. */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    /** Ask for fingerprint/face/PIN when the app opens. */
    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(value) { prefs.edit().putBoolean("app_lock", value).apply() }

    /** Blank the app in the recent-apps screen and block screenshots. On by default. */
    var secureScreen: Boolean
        get() = prefs.getBoolean("secure_screen", true)
        set(value) { prefs.edit().putBoolean("secure_screen", value).apply() }

    /** Show •••• instead of amounts, in the app and on widgets. */
    var hideAmounts: Boolean
        get() = prefs.getBoolean("hide_amounts", false)
        set(value) { prefs.edit().putBoolean("hide_amounts", value).apply() }

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) { prefs.edit().putBoolean("onboarding_done", value).apply() }

    /** The optional banking-app prompt on the home screen was dismissed; it stays available in Settings. */
    var notificationTipDismissed: Boolean
        get() = prefs.getBoolean("notification_tip_dismissed", false)
        set(value) { prefs.edit().putBoolean("notification_tip_dismissed", value).apply() }

    companion object {
        const val MASK = "••••••"
        /** Re-lock after the app has been in the background this long. */
        const val RELOCK_AFTER_MILLIS = 30_000L
    }
}
