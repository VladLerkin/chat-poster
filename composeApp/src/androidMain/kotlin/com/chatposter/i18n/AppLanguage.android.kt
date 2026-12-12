package com.chatposter.i18n

import java.util.Locale

actual fun detectSystemLanguageTag(): String = Locale.getDefault().language.orEmpty()
