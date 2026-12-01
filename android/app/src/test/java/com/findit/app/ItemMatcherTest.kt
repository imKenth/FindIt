package com.findit.app

import com.findit.app.domain.matching.ItemMatcher
import com.findit.app.domain.matching.MatchWeights
import com.findit.app.domain.model.Item
import com.findit.app.domain.model.ItemCategory
import com.findit.app.domain.model.ItemDates
import com.findit.app.domain.model.ItemStatus
import com.findit.app.domain.model.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ItemMatcherTest {

    @Test
    fun exactMatchRanksAboveWeakerCandidates() {
        val reportDate = date(2026, 11, 2)
        val exact = item(
            id = "exact",
            name = "Blue JanSport Backpack",
            category = ItemCategory.BAGS,
            location = "Library, 2nd Floor",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Navy blue canvas backpack with a sun keychain"
        )
        val similar = item(
            id = "similar",
            name = "Navy Backpack",
            category = ItemCategory.BAGS,
            location = "Library, 2nd Floor",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Blue backpack"
        )
        val weak = item(
            id = "weak",
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Gym",
            date = "Dec 30, 2026",
            dateMillis = date(2026, 12, 30),
            description = "A bag"
        )
        val unrelated = item(
            id = "unrelated",
            name = "Calculus Textbook",
            category = ItemCategory.BOOKS,
            location = "Room 204",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Calculus textbook with blue ink"
        )

        val matches = ItemMatcher.findMatches(
            name = "Blue JanSport Backpack",
            category = ItemCategory.BAGS,
            location = "Library, 2nd Floor",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Navy blue canvas backpack with a sun keychain",
            type = ItemType.LOST,
            candidates = listOf(weak, similar, unrelated, exact)
        )

        assertEquals("exact", matches.first().item.id)
        assertTrue(matches.first().score > matches[1].score)
        assertFalse(matches.any { it.item.id == "unrelated" })
        assertTrue(matches.zipWithNext().all { (first, second) -> first.score >= second.score })
    }

    @Test
    fun differentWordingStillProducesAUsefulMatch() {
        val reportDate = date(2026, 11, 2)
        val purse = item(
            id = "purse",
            name = "Black Leather Purse",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather purse with card slots"
        )

        val matches = ItemMatcher.findMatches(
            name = "Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather bifold wallet",
            type = ItemType.LOST,
            candidates = listOf(purse)
        )

        assertTrue(matches.isNotEmpty())
        assertTrue(matches.first().reasons.any {
            it.contains("description", ignoreCase = true) || it.contains("color", ignoreCase = true)
        })
    }

    @Test
    fun similarDescriptionsRankAboveUnrelatedDescriptions() {
        val reportDate = date(2026, 11, 2)
        val matchingDescription = item(
            id = "matching-description",
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather bifold wallet with card slots"
        )
        val unrelatedDescription = matchingDescription.copy(
            id = "unrelated-description",
            description = "Blue plastic water bottle"
        )

        val matches = ItemMatcher.findMatches(
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather bifold wallet",
            type = ItemType.LOST,
            candidates = listOf(unrelatedDescription, matchingDescription)
        )

        assertEquals("matching-description", matches.first().item.id)
        assertTrue(matches.first().score > matches[1].score)
    }

    @Test
    fun differentCategoriesArePenalizedAndUnrelatedCategoriesAreExcluded() {
        val reportDate = date(2026, 11, 2)
        val correctCategory = item(
            id = "correct-category",
            name = "iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black iPhone 14"
        )
        val wrongCategory = correctCategory.copy(
            id = "wrong-category",
            category = ItemCategory.BOOKS
        )
        val unrelated = item(
            id = "unrelated",
            name = "Calculus Textbook",
            category = ItemCategory.BOOKS,
            location = "Room 204",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Calculus textbook with blue ink"
        )

        val matches = ItemMatcher.findMatches(
            name = "iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black iPhone 14",
            type = ItemType.LOST,
            candidates = listOf(wrongCategory, unrelated, correctCategory)
        )

        assertEquals("correct-category", matches.first().item.id)
        assertTrue(matches.first().score > matches.first { it.item.id == "wrong-category" }.score)
        assertFalse(matches.any { it.item.id == "unrelated" })
    }

    @Test
    fun differentColorsRankLowerThanMatchingColors() {
        val reportDate = date(2026, 11, 2)
        val blue = item(
            id = "blue",
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Blue canvas backpack"
        )
        val red = blue.copy(
            id = "red",
            name = "Red Backpack",
            description = "Red canvas backpack"
        )

        val matches = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(red, blue)
        )

        assertEquals("blue", matches.first().item.id)
        assertTrue(matches.first().score > matches.first { it.item.id == "red" }.score)
    }

    @Test
    fun differentBrandsRankLowerThanMatchingBrands() {
        val reportDate = date(2026, 11, 2)
        val apple = item(
            id = "apple",
            name = "Apple iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black Apple iPhone 14"
        )
        val samsung = item(
            id = "samsung",
            name = "Samsung iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black Samsung iPhone 14"
        )

        val matches = ItemMatcher.findMatches(
            name = "Apple iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black Apple iPhone 14",
            type = ItemType.LOST,
            candidates = listOf(samsung, apple)
        )

        assertEquals("apple", matches.first().item.id)
        assertTrue(matches.first().score > matches.first { it.item.id == "samsung" }.score)
    }

    @Test
    fun nearbyLocationsRankAboveDistantLocations() {
        val reportDate = date(2026, 11, 2)
        val nearby = item(
            id = "nearby",
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather wallet"
        )
        val distant = nearby.copy(id = "distant", location = "Gym")

        val matches = ItemMatcher.findMatches(
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Library, 2nd Floor",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather wallet",
            type = ItemType.LOST,
            candidates = listOf(distant, nearby)
        )

        assertEquals("nearby", matches.first().item.id)
        assertTrue(matches.first().score > matches.first { it.item.id == "distant" }.score)
    }

    @Test
    fun closerDatesRankAboveDistantDates() {
        val reportDate = date(2026, 11, 2)
        val close = item(
            id = "close-date",
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather wallet"
        )
        val far = close.copy(
            id = "far-date",
            date = "Jan 2, 2027",
            dateMillis = date(2027, 1, 2)
        )

        val matches = ItemMatcher.findMatches(
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather wallet",
            type = ItemType.LOST,
            candidates = listOf(far, close)
        )

        assertEquals("close-date", matches.first().item.id)
        assertTrue(matches.first().score > matches.first { it.item.id == "far-date" }.score)
    }

    @Test
    fun missingOptionalInformationIsHandledGracefully() {
        val minimal = item(
            id = "minimal",
            name = "Keys",
            category = ItemCategory.KEYS,
            location = "",
            date = "",
            description = ""
        )

        val matches = ItemMatcher.findMatches(
            name = "Keys",
            category = ItemCategory.KEYS,
            location = "",
            date = "",
            description = "",
            type = ItemType.LOST,
            candidates = listOf(minimal)
        )

        assertEquals(1, matches.size)
        assertEquals(100, matches.first().score)
    }

    @Test
    fun unrelatedItemsAreExcluded() {
        val unrelated = item(
            id = "unrelated",
            name = "Phone",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "A phone was turned in"
        )

        val matches = ItemMatcher.findMatches(
            name = "Wallet",
            category = ItemCategory.WALLETS,
            location = "Gym",
            date = "Nov 3, 2026",
            description = "Leather card holder",
            type = ItemType.LOST,
            candidates = listOf(unrelated)
        )

        assertTrue(matches.isEmpty())
    }

    @Test
    fun resolvedClaimedAndPendingReportsAreExcluded() {
        val active = item(
            id = "active",
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Blue canvas backpack"
        )
        val inactive = listOf(
            active.copy(id = "claimed", status = ItemStatus.CLAIMED),
            active.copy(id = "resolved", status = ItemStatus.RESOLVED),
            active.copy(id = "pending", status = ItemStatus.PENDING),
            active.copy(id = "approved", status = ItemStatus.APPROVED),
            active.copy(id = "rejected", status = ItemStatus.REJECTED)
        )

        val matches = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = inactive + active
        )

        assertEquals(listOf("active"), matches.map { it.item.id })
    }

    @Test
    fun duplicateCandidatesAreReturnedOnlyOnce() {
        val candidate = item(
            id = "duplicate",
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Blue canvas backpack"
        )

        val matches = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(candidate, candidate, candidate.copy(name = "Blue Backpack"))
        )

        assertEquals(1, matches.size)
    }

    @Test
    fun lostToLostAndFoundToFoundComparisonsAreExcluded() {
        val lostCandidate = item(
            id = "lost-candidate",
            name = "iPhone 14",
            type = ItemType.LOST,
            status = ItemStatus.LOST,
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Black iPhone 14"
        )
        val foundCandidate = item(
            id = "found-candidate",
            name = "iPhone 14",
            type = ItemType.FOUND,
            status = ItemStatus.FOUND,
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Black iPhone 14"
        )

        val lostQuery = ItemMatcher.findMatches(
            name = "iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Black iPhone 14",
            type = ItemType.LOST,
            candidates = listOf(lostCandidate, foundCandidate)
        )
        val foundQuery = ItemMatcher.findMatches(
            name = "iPhone 14",
            category = ItemCategory.ELECTRONICS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Black iPhone 14",
            type = ItemType.FOUND,
            candidates = listOf(lostCandidate, foundCandidate)
        )

        assertEquals(listOf("found-candidate"), lostQuery.map { it.item.id })
        assertEquals(listOf("lost-candidate"), foundQuery.map { it.item.id })
    }

    @Test
    fun sameUserReportsCanBeExcluded() {
        val ownReport = item(
            id = "own-report",
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Blue canvas backpack",
            reportedById = "alex@school.edu"
        )

        val withOwnReport = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(ownReport)
        )
        val withoutOwnReport = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(ownReport),
            excludeReportedById = "alex@school.edu"
        )

        assertEquals(1, withOwnReport.size)
        assertTrue(withoutOwnReport.isEmpty())
    }

    @Test
    fun thresholdAndLimitAreConfigurable() {
        val reportDate = date(2026, 11, 2)
        val strong = item(
            id = "strong",
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Blue canvas backpack"
        )
        val weaker = strong.copy(id = "weaker", name = "Blue Bag", location = "Gym")

        val limited = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(weaker, strong),
            limit = 1
        )
        val impossible = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(weaker),
            threshold = 100
        )

        assertEquals(1, limited.size)
        assertEquals("strong", limited.first().item.id)
        assertTrue(impossible.isEmpty())
    }

    @Test
    fun customWeightsChangeTheRanking() {
        val reportDate = date(2026, 11, 2)
        val exactName = item(
            id = "exact-name",
            name = "Blue Backpack",
            category = ItemCategory.BOOKS,
            location = "Gym",
            date = "Dec 30, 2026",
            dateMillis = date(2026, 12, 30),
            description = "Blue canvas backpack"
        )
        val exactCategoryAndLocation = item(
            id = "exact-category",
            name = "Red Bag",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Red canvas bag"
        )
        val nameOnlyWeights = MatchWeights(
            name = 100,
            category = 0,
            description = 0,
            attributes = 0,
            location = 0,
            date = 0
        )

        val matches = ItemMatcher.findMatches(
            name = "Blue Backpack",
            category = ItemCategory.BAGS,
            location = "Library",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Blue canvas backpack",
            type = ItemType.LOST,
            candidates = listOf(exactCategoryAndLocation, exactName),
            weights = nameOnlyWeights
        )

        assertEquals("exact-name", matches.first().item.id)
    }

    @Test
    fun dateMillisTakesPrecedenceOverLegacyText() {
        val reportDate = date(2026, 11, 2)
        val sameDay = item(
            id = "same-day",
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Jan 1, 2020",
            dateMillis = reportDate,
            description = "Black leather wallet"
        )
        val farDay = sameDay.copy(
            id = "far-day",
            date = "Nov 2, 2026",
            dateMillis = date(2026, 12, 30)
        )

        val matches = ItemMatcher.findMatches(
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            dateMillis = reportDate,
            description = "Black leather wallet",
            type = ItemType.LOST,
            candidates = listOf(farDay, sameDay)
        )

        assertEquals("same-day", matches.first().item.id)
        assertTrue(matches.first().reasons.contains("Same report date"))
    }

    @Test
    fun legacyFreeTextDatesAreStillRanked() {
        val candidate = item(
            id = "legacy-date",
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 3, 2026",
            description = "Black leather wallet"
        )

        val matches = ItemMatcher.findMatches(
            name = "Black Wallet",
            category = ItemCategory.WALLETS,
            location = "Cafeteria",
            date = "Nov 2, 2026",
            description = "Black leather wallet",
            type = ItemType.LOST,
            candidates = listOf(candidate)
        )

        assertTrue(matches.isNotEmpty())
        assertTrue(matches.first().reasons.any { it.contains("day", ignoreCase = true) })
    }

    private fun date(year: Int, month: Int, day: Int): Long =
        ItemDates.epochMillis(LocalDate.of(year, month, day))

    private fun item(
        id: String,
        name: String,
        type: ItemType = ItemType.FOUND,
        status: ItemStatus = if (type == ItemType.FOUND) ItemStatus.FOUND else ItemStatus.LOST,
        category: ItemCategory = ItemCategory.OTHER,
        location: String = "",
        date: String = "",
        dateMillis: Long? = null,
        description: String = "",
        reportedById: String = ""
    ) = Item(
        id = id,
        name = name,
        type = type,
        status = status,
        category = category,
        location = location,
        date = date,
        dateMillis = dateMillis,
        description = description,
        reportedById = reportedById
    )
}
