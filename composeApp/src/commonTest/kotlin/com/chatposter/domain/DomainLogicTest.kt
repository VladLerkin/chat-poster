package com.chatposter.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DomainLogicTest {

    @Test
    fun markdownConvertsPerPlatform() {
        val md = "Привет **мир**, это *тест* ~~удалено~~ и [ссылка](https://example.com)"

        assertEquals(
            """Привет <b>мир</b>, это <i>тест</i> <s>удалено</s> и <a href="https://example.com">ссылка</a>""",
            MarkdownConverter.convert(md, MessengerPlatform.TELEGRAM),
        )
        assertEquals(
            "Привет *мир*, это _тест_ ~удалено~ и ссылка (https://example.com)",
            MarkdownConverter.convert(md, MessengerPlatform.WHATSAPP),
        )
        assertEquals(
            md,
            MarkdownConverter.convert(md, MessengerPlatform.MAX),
        )
    }

    @Test
    fun deliveryPlannerDeduplicatesAndRespectsPreferences() {
        val prefMaxWa = PreferenceProfile(
            id = "pref-max-wa",
            name = "MAX + WhatsApp",
            platforms = listOf(MessengerPlatform.MAX, MessengerPlatform.WHATSAPP),
            updatedAt = 1L,
        )

        val ivan = Recipient(
            id = "r1",
            name = "Иван",
            phoneE164 = "+79991112233",
            isGroup = false,
            preferenceProfileId = prefMaxWa.id,
            notes = "",
            channels = mapOf(
                MessengerPlatform.TELEGRAM to RecipientChannel("c1", "r1", MessengerPlatform.TELEGRAM, "tg1", "@ivan", isAvailable = true, isEnabled = false, updatedAt = 1L),
                MessengerPlatform.WHATSAPP to RecipientChannel("c2", "r1", MessengerPlatform.WHATSAPP, "wa1", "+79991112233", isAvailable = true, isEnabled = true, updatedAt = 1L),
                MessengerPlatform.MAX to RecipientChannel("c3", "r1", MessengerPlatform.MAX, "max1", "", isAvailable = true, isEnabled = true, updatedAt = 1L),
            ),
            groupIds = setOf("g-friends", "g-family"),
            updatedAt = 1L,
        )

        val foreignContact = Recipient(
            id = "r2",
            name = "Alex (DE)",
            phoneE164 = "+491512345678",
            isGroup = false,
            preferenceProfileId = prefMaxWa.id,
            notes = "",
            channels = mapOf(
                MessengerPlatform.WHATSAPP to RecipientChannel("c4", "r2", MessengerPlatform.WHATSAPP, "wa2", "+491512345678", isAvailable = true, isEnabled = true, updatedAt = 1L),
                MessengerPlatform.MAX to RecipientChannel("c5", "r2", MessengerPlatform.MAX, "", "", isAvailable = false, isEnabled = false, updatedAt = 1L),
            ),
            groupIds = setOf("g-friends"),
            updatedAt = 1L,
        )

        assertTrue(ivan.isEligibleForMaxLookup())
        assertFalse(foreignContact.isEligibleForMaxLookup())

        // Both groups selected -> Ivan must only appear once (2 channels: WA + MAX, NOT TG)
        val plan = DeliveryPlanner.buildPlan(
            selectedGroupIds = setOf("g-friends", "g-family"),
            allRecipients = listOf(ivan, foreignContact),
            profilesById = mapOf(prefMaxWa.id to prefMaxWa),
        )

        assertEquals(2, plan.uniqueRecipientCount)
        assertEquals(3, plan.targets.size) // Ivan (WA + MAX) + Alex (WA)
        assertEquals(2, plan.countByPlatform[MessengerPlatform.WHATSAPP])
        assertEquals(1, plan.countByPlatform[MessengerPlatform.MAX])
        assertEquals(null, plan.countByPlatform[MessengerPlatform.TELEGRAM])
        assertTrue(plan.skippedRecipients.isEmpty())
    }
}
