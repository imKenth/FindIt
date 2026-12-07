package com.findit.app.domain.model

import kotlinx.serialization.Serializable

enum class ItemStatus { LOST, FOUND, CLAIMED, RESOLVED, PENDING, APPROVED, REJECTED }
enum class ItemCategory { ELECTRONICS, IDS, BAGS, WALLETS, KEYS, BOOKS, CLOTHING, OTHER }
enum class ItemType { LOST, FOUND }

@Serializable
data class Item(
    val id: String = "",
    val name: String = "",
    val category: ItemCategory = ItemCategory.OTHER,
    val status: ItemStatus = ItemStatus.LOST,
    val location: String = "",
    /**
     * Legacy free-text date. Kept for older documents and human-readable display.
     * New reports also write [dateMillis].
     */
    val date: String = "",
    /**
     * UTC start-of-day timestamp for the report date. Null on legacy documents.
     */
    val dateMillis: Long? = null,
    val time: String? = null,
    val description: String = "",
    val imageUrl: String = "",
    val reportedBy: String = "",
    /**
     * Reporter email. Kept for legacy ownership checks and display.
     */
    val reportedById: String = "",
    /**
     * Firebase Auth UID of the reporter. New reports always set this; legacy
     * documents may only have [reportedById].
     */
    val reportedByUid: String = "",
    val activeClaimId: String = "",
    val type: ItemType = ItemType.LOST
)

enum class ClaimStatus { PENDING, APPROVED, REJECTED }

@Serializable
data class AppNotification(
    val id: String = "",
    val recipientUid: String = "",
    val type: String = "",
    val title: String = "",
    val message: String = "",
    /**
     * Legacy display value. New notifications use [createdAt].
     */
    val time: String = "",
    val createdAt: Long = 0L,
    val read: Boolean = false,
    val itemId: String? = null,
    val claimId: String? = null,
    val conversationId: String? = null,
    val messageId: String? = null
)

@Serializable
data class Claim(
    val id: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val itemImageUrl: String = "",
    val claimantUid: String = "",
    val claimantName: String = "",
    val claimantEmail: String = "",
    val reporterUid: String = "",
    val reporterName: String = "",
    val reporterEmail: String = "",
    val reason: String = "",
    val lostWhen: String = "",
    val privateDetail: String = "",
    val ownershipExplanation: String = "",
    val identifyingDetails: String = "",
    val distinguishingCharacteristics: String = "",
    val additionalAnswers: String = "",
    val status: ClaimStatus = ClaimStatus.PENDING,
    val previousItemStatus: String = "",
    val conversationId: String = "",
    val decisionNote: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val decidedAt: Long? = null,
    val handoverConfirmedAt: Long? = null
)

/**
 * A private one-to-one conversation between the claimant and the original
 * reporter. Conversation IDs intentionally match their claim IDs so the
 * notification/chat route is stable and easy to authorize.
 */
@Serializable
data class Conversation(
    val id: String = "",
    val claimId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val itemImageUrl: String = "",
    val claimantUid: String = "",
    val claimantName: String = "",
    val reporterUid: String = "",
    val reporterName: String = "",
    val participantUids: List<String> = emptyList(),
    val claimStatus: ClaimStatus = ClaimStatus.PENDING,
    val lastMessage: String = "",
    val lastMessageId: String = "",
    val lastMessageAt: Long = 0L,
    val lastSenderUid: String = "",
    val claimantUnreadCount: Int = 0,
    val reporterUnreadCount: Int = 0,
    val handoverConfirmedAt: Long? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    fun isParticipant(uid: String): Boolean = participantUids.contains(uid)

    fun otherParticipantUid(currentUid: String): String = when (currentUid) {
        claimantUid -> reporterUid
        reporterUid -> claimantUid
        else -> ""
    }

    fun otherParticipantName(currentUid: String): String = when (currentUid) {
        claimantUid -> reporterName
        reporterUid -> claimantName
        else -> ""
    }

    fun unreadCountFor(currentUid: String): Int = when (currentUid) {
        claimantUid -> claimantUnreadCount
        reporterUid -> reporterUnreadCount
        else -> 0
    }
}

@Serializable
data class Message(
    val id: String = "",
    val conversationId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val recipientUid: String = "",
    val text: String = "",
    val createdAt: Long = 0L
)

@Serializable
data class User(
    val id: String = "",
    val name: String = "",
    val email: String = "",
    val avatar: String = "",
    val reportsCount: Int = 0,
    val claimsCount: Int = 0,
    val resolvedCount: Int = 0
)

enum class Screen {
    SPLASH, LOGIN, REGISTER, HOME, SEARCH,
    REPORT_TYPE, REPORT_LOST, REPORT_FOUND,
    ITEM_DETAILS, CLAIM_ITEM, CLAIM_STATUS,
    MY_REPORTS, NOTIFICATIONS, PROFILE, ADMIN
}
