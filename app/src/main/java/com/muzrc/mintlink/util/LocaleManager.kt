package com.muzrc.mintlink.util

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

object LocaleManager {
    const val LANG_SYSTEM = "system"
    const val LANG_EN = "en"
    const val LANG_MS = "ms"

    fun applyLanguage(langCode: String) {
        val locales = when (langCode) {
            LANG_EN -> LocaleListCompat.forLanguageTags("en")
            LANG_MS -> LocaleListCompat.forLanguageTags("ms")
            else -> LocaleListCompat.getEmptyLocaleList()
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun getCurrentLanguageTag(): String {
        val current = AppCompatDelegate.getApplicationLocales()
        if (current.isEmpty) return LANG_SYSTEM
        val tag = current[0]?.language?.lowercase() ?: return LANG_SYSTEM
        return when {
            tag.startsWith("ms") || tag.startsWith("id") -> LANG_MS
            tag.startsWith("en") -> LANG_EN
            else -> LANG_SYSTEM
        }
    }
}
