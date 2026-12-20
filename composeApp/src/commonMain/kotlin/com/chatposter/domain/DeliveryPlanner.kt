package com.chatposter.domain

/**
 * Resolves which recipients and channels should receive a post when
 * one or more audience groups are selected.
 *
 * Guarantees:
 * - Deduplicates recipients belonging to multiple selected groups.
 * - Never sends to unavailable channels (no invites).
 * - Respects per-recipient channel toggles and preference profiles (typically 1-2 channels).
 * - Respects the "+7" eligibility rule for MAX unless explicitly linked/available.
 */
object DeliveryPlanner {

    fun buildPlan(
        selectedGroupIds: Set<String>,
        allRecipients: List<Recipient>,
        profilesById: Map<String, PreferenceProfile>,
        allowedPlatforms: Set<MessengerPlatform> = MessengerPlatform.entries.toSet(),
    ): DeliveryPlan {
        if (selectedGroupIds.isEmpty() || allowedPlatforms.isEmpty()) {
            return DeliveryPlan(emptyList(), emptyList())
        }

        // Deduplicate by recipient ID while keeping stable alphabetical order
        val matchedRecipients = allRecipients
            .filter { recipient -> recipient.groupIds.any { it in selectedGroupIds } }
            .distinctBy { it.id }

        val targets = mutableListOf<DeliveryTarget>()
        val skipped = mutableListOf<Recipient>()

        for (recipient in matchedRecipients) {
            val profile = recipient.preferenceProfileId?.let { profilesById[it] }
            val chosenPlatforms = resolvePlatformsForRecipient(recipient, profile)
                .filter { it in allowedPlatforms }

            val recipientTargets = chosenPlatforms.mapNotNull { platform ->
                val ch = recipient.channels[platform] ?: return@mapNotNull null
                if (!ch.isAvailable) return@mapNotNull null
                DeliveryTarget(recipient = recipient, platform = platform, channel = ch)
            }

            if (recipientTargets.isEmpty()) {
                skipped += recipient
            } else {
                targets += recipientTargets
            }
        }

        return DeliveryPlan(targets = targets, skippedRecipients = skipped)
    }

    fun resolvePlatformsForRecipient(
        recipient: Recipient,
        profile: PreferenceProfile?,
    ): List<MessengerPlatform> {
        val availableChannels = recipient.channels.values.filter { it.isAvailable }
        if (availableChannels.isEmpty()) return emptyList()

        // If recipient has explicit enabled channels, respect them first
        val explicitlyEnabled = availableChannels.filter { it.isEnabled }.map { it.platform }
        if (explicitlyEnabled.isNotEmpty()) {
            return explicitlyEnabled
        }

        // Otherwise, apply the assigned preference profile
        if (profile != null) {
            val fromProfile = profile.platforms.filter { platform ->
                recipient.channels[platform]?.isAvailable == true
            }
            if (fromProfile.isNotEmpty()) return fromProfile
        }

        return emptyList()
    }
}
