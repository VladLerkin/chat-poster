package com.chatposter.i18n

import com.chatposter.domain.MessengerPlatform
import com.chatposter.domain.PreferenceProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppLanguageTest {

    @Test
    fun systemLanguageDefaultsToRussianOnlyForRussianLocales() {
        assertEquals(AppLanguage.RU, AppLanguage.fromSystemLanguageTag("ru"))
        assertEquals(AppLanguage.RU, AppLanguage.fromSystemLanguageTag("RU"))
        assertEquals(AppLanguage.RU, AppLanguage.fromSystemLanguageTag("ru-RU"))
        assertEquals(AppLanguage.RU, AppLanguage.fromSystemLanguageTag("ru_RU"))
        assertEquals(AppLanguage.RU, AppLanguage.fromSystemLanguageTag("ru-KZ"))

        assertEquals(AppLanguage.EN, AppLanguage.fromSystemLanguageTag("en"))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystemLanguageTag("en-US"))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystemLanguageTag("de-DE"))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystemLanguageTag("fr"))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystemLanguageTag("uk-UA"))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystemLanguageTag(""))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystemLanguageTag(null))
    }

    @Test
    fun savedCodeParsingAndToggleWork() {
        assertEquals(AppLanguage.RU, AppLanguage.fromCodeOrNull("ru"))
        assertEquals(AppLanguage.EN, AppLanguage.fromCodeOrNull("EN"))
        assertNull(AppLanguage.fromCodeOrNull("de"))
        assertNull(AppLanguage.fromCodeOrNull(null))

        assertEquals(AppLanguage.EN, AppLanguage.RU.toggled())
        assertEquals(AppLanguage.RU, AppLanguage.EN.toggled())
    }

    @Test
    fun preferenceProfileNamesAreLocalized() {
        val tgOnly = PreferenceProfile("pref-tg", "Только Telegram", listOf(MessengerPlatform.TELEGRAM), 1L)
        val custom = PreferenceProfile("custom-1", "Work", listOf(MessengerPlatform.WHATSAPP), 1L)

        assertEquals("Только Telegram", AppStrings.Russian.preferenceProfileName(tgOnly))
        assertEquals("Telegram only", AppStrings.English.preferenceProfileName(tgOnly))
        assertEquals("Work", AppStrings.English.preferenceProfileName(custom))
    }
}
