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
    val type: ItemType = ItemType.LOST
)

@Serializable
data class AppNotification(
    val id: String = "",
    val type: String = "",
    val title: String = "",
    val message: String = "",
    val time: String = "",
    val read: Boolean = false,
    val itemId: String? = null
)

@Serializable
data class Claim(
    val id: String = "",
    val itemId: String = "",
    val claimant: String = "",
    val reason: String = "",
    val lostWhen: String = "",
    val privateDetail: String = "",
    val status: ItemStatus = ItemStatus.PENDING,
    val submittedDate: String = ""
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
