package com.chatposter.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SyncEngineTest {

    @Test
    fun mergeHandlesAdditionsEditsAndSoftDeletes() {
        val local = SyncSnapshot(
            exportedAt = 1000L,
            audienceGroups = listOf(
                SyncAudienceGroup("g1", "Семья (Mac)", "#2563EB", updatedAt = 200L),
                SyncAudienceGroup("g2", "Работа", "#10B981", updatedAt = 100L),
            ),
            recipients = listOf(
                SyncRecipient("r1", "Иван (старое имя)", "+79991112233", updatedAt = 100L),
                SyncRecipient("r2", "Удалён на Android", "+79990000000", updatedAt = 100L),
            ),
            recipientGroupLinks = listOf(
                SyncRecipientGroupLink("r1", "g1", updatedAt = 100L),
            ),
        )

        val remote = SyncSnapshot(
            exportedAt = 1500L,
            audienceGroups = listOf(
                // Older edit on remote -> local must win
                SyncAudienceGroup("g1", "Семья (старое)", "#2563EB", updatedAt = 150L),
                // Brand new group created on Android -> must be added
                SyncAudienceGroup("g3", "Друзья", "#F59E0B", updatedAt = 300L),
            ),
            recipients = listOf(
                // Newer edit on Android -> remote must win (including textOnly flag)
                SyncRecipient("r1", "Иван Петров", "+79991112233", textOnly = true, updatedAt = 250L),
                // Soft-deleted on Android -> deletion must propagate
                SyncRecipient("r2", "Удалён на Android", "+79990000000", updatedAt = 300L, deletedAt = 300L),
                // New contact added on Android
                SyncRecipient("r3", "Мария", "+79995556677", updatedAt = 350L),
            ),
            recipientGroupLinks = listOf(
                SyncRecipientGroupLink("r3", "g3", updatedAt = 350L),
            ),
        )

        val outcome = SyncEngine.merge(local, remote, nowMillis = 2000L)
        val merged = outcome.merged

        // Groups: g1 kept local (newer), g2 kept local, g3 added from remote
        assertEquals(3, merged.audienceGroups.size)
        assertEquals("Семья (Mac)", merged.audienceGroups.first { it.id == "g1" }.name)
        assertEquals("Друзья", merged.audienceGroups.first { it.id == "g3" }.name)

        // Recipients: r1 updated from remote, r2 soft-deleted, r3 added
        assertEquals(3, merged.recipients.size)
        assertEquals("Иван Петров", merged.recipients.first { it.id == "r1" }.name)
        assertEquals(true, merged.recipients.first { it.id == "r1" }.textOnly)
        assertEquals(false, merged.recipients.first { it.id == "r3" }.textOnly)
        assertNotNull(merged.recipients.first { it.id == "r2" }.deletedAt)
        assertNull(merged.recipients.first { it.id == "r3" }.deletedAt)

        // JSON round-trip works cleanly
        val encoded = SyncEngine.encode(merged)
        val decoded = SyncEngine.decode(encoded)
        assertEquals(merged, decoded)
    }
}
