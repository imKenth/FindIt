package com.findit.app

import com.findit.app.domain.matching.ItemMatcher
import com.findit.app.domain.model.Item
import com.findit.app.domain.model.ItemCategory
import com.findit.app.domain.model.ItemStatus
import com.findit.app.domain.model.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemMatcherTest {

    @Test
    fun ranksRelevantOppositeTypeItemsAndExcludesInactiveOrSameTypeItems() {
        val strongMatch = item(
            id = "found-backpack",
            name = "Blue Backpack",
            type = ItemType.FOUND,
            status = ItemStatus.FOUND,
            category = ItemCategory.BAGS,
            location = "Library",
            date = "11/02/2026",
            description = "Blue canvas backpack with a front pocket"
        )
        val claimedItem = strongMatch.copy(id = "claimed", status = ItemStatus.CLAIMED)
        val sameTypeItem = strongMatch.copy(id = "lost", type = ItemType.LOST)

        val matches = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "11/03/2026",
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(claimedItem, sameTypeItem, strongMatch)
        )

        assertEquals(listOf(strongMatch), matches.map { it.item })
        assertTrue(matches.single().reasons.contains("Same category"))
        assertTrue(matches.single().reasons.contains("Close report dates"))
    }

    @Test
    fun doesNotSuggestItemsWithoutNameOrDescriptionEvidence() {
        val unrelatedItem = item(
            id = "unrelated",
            name = "Phone",
            type = ItemType.FOUND,
            status = ItemStatus.FOUND,
            category = ItemCategory.WALLETS,
            location = "Gym",
            date = "11/02/2026",
            description = "A phone was turned in"
        )

        val matches = ItemMatcher.findMatches(
            name = "Wallet",
            category = ItemCategory.WALLETS,
            location = "Gym",
            date = "11/03/2026",
            description = "Leather card holder",
            type = ItemType.LOST,
            candidates = listOf(unrelatedItem)
        )

        assertTrue(matches.isEmpty())
    }

    @Test
    fun excludesLostToLostAndFoundToFoundComparisons() {
        val lostCandidate = item(
            id = "lost-1",
            name = "iPhone 14",
            type = ItemType.LOST,
            status = ItemStatus.LOST,
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "11/02/2026",
            description = "Black iPhone 14"
        )

        val foundCandidate = item(
            id = "found-1",
            name = "iPhone 14",
            type = ItemType.FOUND,
            status = ItemStatus.FOUND,
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "11/02/2026",
            description = "Black iPhone 14"
        )

        // Querying with LOST item should match FOUND candidate, but NOT another LOST candidate
        val matchesForLost = ItemMatcher.findMatches(
            name = "iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "11/02/2026",
            description = "Black iPhone 14",
            type = ItemType.LOST,
            candidates = listOf(lostCandidate, foundCandidate)
        )

        assertEquals(1, matchesForLost.size)
        assertEquals("found-1", matchesForLost.first().item.id)
    }

    @Test
    fun handlesColorBrandAndPartialWordingEvidence() {
        val itemFound = item(
            id = "found-iphone",
            name = "Apple iPhone",
            type = ItemType.FOUND,
            status = ItemStatus.FOUND,
            category = ItemCategory.ELECTRONICS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            description = "Space black iPhone with case"
        )

        val matches = ItemMatcher.findMatches(
            name = "iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Cafeteria",
            date = "Nov 3, 2026",
            description = "Black iphone phone",
            type = ItemType.LOST,
            candidates = listOf(itemFound)
        )

        assertTrue(matches.isNotEmpty())
        assertTrue(matches.first().score >= 65)
        assertTrue(matches.first().reasons.contains("Matching brand/color identifying details"))
    }

    @Test
    fun handlesMissingOptionalFieldsAndEmptyDescriptionsGracefully() {
        val minimalItem = item(
            id = "minimal",
            name = "Keys",
            type = ItemType.FOUND,
            status = ItemStatus.FOUND,
            category = ItemCategory.KEYS,
            location = "Main Entrance",
            date = "",
            description = ""
        )

        val matches = ItemMatcher.findMatches(
            name = "Keys",
            category = ItemCategory.KEYS,
            location = "Main Entrance",
            date = "",
            description = "",
            type = ItemType.LOST,
            candidates = listOf(minimalItem)
        )

        assertTrue(matches.isNotEmpty())
    }

    private fun item(
        id: String,
        name: String,
        type: ItemType,
        status: ItemStatus,
        category: ItemCategory,
        location: String,
        date: String,
        description: String
    ) = Item(
        id = id,
        name = name,
        type = type,
        status = status,
        category = category,
        location = location,
        date = date,
        description = description
    )
}
