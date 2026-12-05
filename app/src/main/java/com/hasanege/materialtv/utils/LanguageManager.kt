package com.hasanege.materialtv.utils

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

object LanguageManager {
    internal const val APP_LANGUAGE_TAG = "pt-BR"

    // A interface do STARLINK IPTV é disponibilizada somente em Português (Brasil).
    // O código salvo de versões anteriores é ignorado para manter o idioma consistente.
    fun applyLanguage(@Suppress("UNUSED_PARAMETER") code: String) {
        AppCompatDelegate.setApplicationLocales(
            LocaleListCompat.forLanguageTags(APP_LANGUAGE_TAG)
        )
    }
}
