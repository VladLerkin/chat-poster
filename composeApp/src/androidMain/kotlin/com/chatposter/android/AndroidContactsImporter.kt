package com.chatposter.android

import android.content.Context
import android.provider.ContactsContract
import com.chatposter.db.ChatPosterRepository

object AndroidContactsImporter {

    fun importFromAddressBook(context: Context, repository: ChatPosterRepository): Int {
        val resolver = context.contentResolver
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )

        val entries = mutableListOf<Pair<String, String>>()
        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC",
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                val rawPhone = if (phoneIdx >= 0) cursor.getString(phoneIdx).orEmpty().trim() else ""
                val normalized = normalizePhone(rawPhone)
                if (name.isNotEmpty() && normalized != null) {
                    entries += name to normalized
                }
            }
        }

        if (entries.isEmpty()) return 0
        return repository.importPhoneBookEntries(entries)
    }

    private fun normalizePhone(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        if (digits.length < 7) return null
        return when {
            digits.length == 11 && digits.startsWith("8") -> "+7" + digits.substring(1)
            digits.length == 10 -> "+7$digits"
            else -> "+$digits"
        }
    }
}
