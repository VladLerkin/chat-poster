package com.chatposter.i18n

enum class AppLanguage(
    val code: String,
    val shortLabel: String,
    val nativeName: String,
) {
    RU("ru", "RU", "Русский"),
    EN("en", "EN", "English"),
    ;

    fun toggled(): AppLanguage = when (this) {
        RU -> EN
        EN -> RU
    }

    companion object {
        fun fromCodeOrNull(code: String?): AppLanguage? = when (code?.trim()?.lowercase()) {
            "ru" -> RU
            "en" -> EN
            else -> null
        }

        /**
         * Resolves initial language from a system locale / language tag.
         * Uses Russian if the system language is Russian ("ru", "ru-RU", "ru_RU", ...),
         * and English in all other cases.
         */
        fun fromSystemLanguageTag(languageTag: String?): AppLanguage {
            val primary = languageTag
                ?.trim()
                ?.lowercase()
                ?.substringBefore('-')
                ?.substringBefore('_')
            return if (primary == "ru") RU else EN
        }
    }
}

expect fun detectSystemLanguageTag(): String

object AppLocalization {
    @kotlin.concurrent.Volatile
    var currentLanguage: AppLanguage = AppLanguage.fromSystemLanguageTag(detectSystemLanguageTag())
        private set

    val strings: AppStrings
        get() = AppStrings.forLanguage(currentLanguage)

    fun setLanguage(language: AppLanguage) {
        currentLanguage = language
    }
}
