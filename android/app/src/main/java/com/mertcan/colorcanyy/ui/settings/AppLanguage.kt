package com.mertcan.colorcanyy.ui.settings

import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.mertcan.colorcanyy.R

/**
 * The languages of the app. Which one is chosen is not in [Settings]: from Android 13 Android keeps it, where the phone's own
 * settings change it too, and before that AppCompat does (see the manifest).
 */
enum class AppLanguage(private val tag: String, @StringRes val label: Int) {
    System("", R.string.theme_system),
    English("en", R.string.language_english),
    Turkish("tr", R.string.language_turkish);

    /** Shows the activity again in this language, with everything it had. */
    fun choose() = AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))

    companion object {
        /** Only while there is an activity: before that Android is not asked. */
        fun chosen(): AppLanguage {
            val language = AppCompatDelegate.getApplicationLocales()[0]?.language
            return entries.firstOrNull { it.tag == language } ?: System
        }
    }
}
