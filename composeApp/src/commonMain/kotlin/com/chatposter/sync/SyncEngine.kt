package com.chatposter.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SyncPreferenceProfile(
    val id: String,
    val name: String,
    val platformsCsv: String,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class SyncAudienceGroup(
    val id: String,
    val name: String,
    val colorHex: String,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class SyncRecipient(
    val id: String,
    val name: String,
    val phoneE164: String? = null,
    val isGroup: Boolean = false,
    val preferenceProfileId: String? = null,
    val notes: String = "",
    val textOnly: Boolean = false,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class SyncRecipientChannel(
    val id: String,
    val recipientId: String,
    val platform: String,
    val externalChatId: String = "",
    val displayHandle: String = "",
    val isAvailable: Boolean = false,
    val isEnabled: Boolean = false,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

@Serializable
data class SyncRecipientGroupLink(
    val recipientId: String,
    val groupId: String,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)

/**
 * Full portable snapshot stored in `sync_data.json` (e.g. on Google Drive).
 * Messenger sessions and large media files are intentionally excluded.
 */
@Serializable
data class SyncSnapshot(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val preferenceProfiles: List<SyncPreferenceProfile> = emptyList(),
    val audienceGroups: List<SyncAudienceGroup> = emptyList(),
    val recipients: List<SyncRecipient> = emptyList(),
    val recipientChannels: List<SyncRecipientChannel> = emptyList(),
    val recipientGroupLinks: List<SyncRecipientGroupLink> = emptyList(),
)

data class MergeStats(
    val profilesUpdated: Int,
    val groupsUpdated: Int,
    val recipientsUpdated: Int,
    val channelsUpdated: Int,
    val linksUpdated: Int,
) {
    val totalChanges: Int
        get() = profilesUpdated + groupsUpdated + recipientsUpdated + channelsUpdated + linksUpdated
}

data class MergeOutcome(
    val merged: SyncSnapshot,
    val stats: MergeStats,
)

/**
 * Deterministic Last-Write-Wins (LWW) merge engine using UUID primary keys,
 * `updatedAt` timestamps, and `deletedAt` tombstones.
 */
object SyncEngine {

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: SyncSnapshot): String =
        json.encodeToString(SyncSnapshot.serializer(), snapshot)

    fun decode(rawJson: String): SyncSnapshot =
        json.decodeFromString(SyncSnapshot.serializer(), rawJson)

    fun merge(local: SyncSnapshot, remote: SyncSnapshot, nowMillis: Long): MergeOutcome {
        val (profiles, profilesChanged) = mergeByKey(
            local = local.preferenceProfiles,
            remote = remote.preferenceProfiles,
            keyOf = { it.id },
            updatedAtOf = { it.updatedAt },
        )
        val (groups, groupsChanged) = mergeByKey(
            local = local.audienceGroups,
            remote = remote.audienceGroups,
            keyOf = { it.id },
            updatedAtOf = { it.updatedAt },
        )
        val (recipients, recipientsChanged) = mergeByKey(
            local = local.recipients,
            remote = remote.recipients,
            keyOf = { it.id },
            updatedAtOf = { it.updatedAt },
        )
        val (channels, channelsChanged) = mergeByKey(
            local = local.recipientChannels,
            remote = remote.recipientChannels,
            keyOf = { "${it.recipientId}:${it.platform}" },
            updatedAtOf = { it.updatedAt },
        )
        val (links, linksChanged) = mergeByKey(
            local = local.recipientGroupLinks,
            remote = remote.recipientGroupLinks,
            keyOf = { "${it.recipientId}:${it.groupId}" },
            updatedAtOf = { it.updatedAt },
        )

        return MergeOutcome(
            merged = SyncSnapshot(
                schemaVersion = maxOf(local.schemaVersion, remote.schemaVersion),
                exportedAt = nowMillis,
                preferenceProfiles = profiles,
                audienceGroups = groups,
                recipients = recipients,
                recipientChannels = channels,
                recipientGroupLinks = links,
            ),
            stats = MergeStats(
                profilesUpdated = profilesChanged,
                groupsUpdated = groupsChanged,
                recipientsUpdated = recipientsChanged,
                channelsUpdated = channelsChanged,
                linksUpdated = linksChanged,
            ),
        )
    }

    private fun <T, K> mergeByKey(
        local: List<T>,
        remote: List<T>,
        keyOf: (T) -> K,
        updatedAtOf: (T) -> Long,
    ): Pair<List<T>, Int> {
        val result = LinkedHashMap<K, T>(local.size + remote.size)
        for (item in local) {
            result[keyOf(item)] = item
        }
        var remoteWins = 0
        for (rItem in remote) {
            val key = keyOf(rItem)
            val lItem = result[key]
            if (lItem == null || updatedAtOf(rItem) > updatedAtOf(lItem)) {
                result[key] = rItem
                remoteWins++
            }
        }
        return result.values.toList() to remoteWins
    }
}
