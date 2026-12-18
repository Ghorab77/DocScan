package com.docscan.app

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The app's own language choice: "" (phone language), "en" or "ar".
 * Android 13+ keeps it as the per-app language (also shown in the phone's settings);
 * older versions keep it in the app's preferences and apply it to every screen.
 * Arabic also turns every screen right-to-left.
 */
object AppLanguage {
    private const val PREFS = "settings"
    private const val KEY = "language"

    val choices = listOf("", "en", "ar")

    fun current(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            return if (locales.isEmpty) "" else locales[0].language
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
    }

    /** Switches the language; the screen is rebuilt in the new language and direction. */
    fun set(activity: Activity, language: String) {
        if (language == current(activity)) return
        if (Build.VERSION.SDK_INT >= 33) {
            // The system saves it and rebuilds the screen itself.
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                if (language.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language)
        } else {
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language).commit()
            applyToApp(activity.applicationContext)
            activity.recreate()
        }
    }

    /** Context in the chosen language, for Activity.attachBaseContext (Android 12 and older). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val config = configFor(base) ?: return base
        return base.createConfigurationContext(config)
    }

    /** Also used for text made outside a screen (document titles, export page labels). */
    @Suppress("DEPRECATION")
    fun applyToApp(app: Context) {
        if (Build.VERSION.SDK_INT >= 33) return
        val phone = android.content.res.Resources.getSystem().configuration.locales[0]
        val config = configFor(app) ?: Configuration(app.resources.configuration).apply {
            setLocale(phone); setLayoutDirection(phone)
        }
        // Dates, name sorting and new titles follow the default locale, not the resources.
        Locale.setDefault(config.locales[0])
        app.resources.updateConfiguration(config, app.resources.displayMetrics)
    }

    private fun configFor(context: Context): Configuration? {
        val language = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
        if (language.isEmpty()) return null
        val locale = Locale(language)
        return Configuration(context.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
    }
}
