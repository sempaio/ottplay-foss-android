package com.hasanege.materialtv.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageManagerTest {

    @Test
    fun savedEnglishPreferenceStillResolvesToBrazilianPortuguese() {
        assertEquals("pt-BR", LanguageManager.resolveLanguageTag("en"))
    }

    @Test
    fun systemPreferenceStillResolvesToBrazilianPortuguese() {
        assertEquals("pt-BR", LanguageManager.resolveLanguageTag("system"))
    }

    @Test
    fun anyLegacyLanguagePreferenceResolvesToBrazilianPortuguese() {
        assertEquals("pt-BR", LanguageManager.resolveLanguageTag("ru"))
    }
}
