package com.findit.app.domain.matching

import com.findit.app.domain.model.Item
import com.findit.app.domain.model.ItemCategory
import com.findit.app.domain.model.ItemStatus
import com.findit.app.domain.model.ItemType
import java.text.SimpleDateFormat
import java.util.Locale

object ItemMatcher {

    private val STOPWORDS = setOf(
        "the", "a", "an", "and", "or", "but", "in", "on", "at", "to", "for",
        "with", "by", "from", "up", "about", "into", "over", "after", "it", "is",
        "was", "were", "be", "this", "that", "these", "those", "my", "your", "his", "her"
    )

    fun findMatches(
        name: String,
        category: ItemCategory,
        location: String,
        date: String,
        description: String,
        type: ItemType,
        candidates: List<Item>
    ): List<ItemMatch> {
        if (name.isBlank() && description.isBlank() && location.isBlank()) {
            return emptyList()
        }

        // Rule: Lost reports match against Found reports, and Found reports match against Lost reports.
        // Never compare Lost-to-Lost or Found-to-Found.
        val targetType = if (type == ItemType.LOST) ItemType.FOUND else ItemType.LOST

        val normalizedName = name.trim().lowercase()
        val normalizedDesc = description.trim().lowercase()
        val normalizedLoc = location.trim().lowercase()

        val nameTokens = extractTokens(normalizedName)
        val descTokens = extractTokens(normalizedDesc)
        val locTokens = extractTokens(normalizedLoc)

        return candidates
            .filter { candidate ->
                // Exclude resolved, claimed, rejected, pending items
                candidate.status == ItemStatus.LOST || candidate.status == ItemStatus.FOUND
            }
            .filter { candidate ->
                candidate.type == targetType
            }
            .mapNotNull { candidate ->
                var totalScore = 0
                val reasons = mutableListOf<String>()

                val candidateName = candidate.name.lowercase()
                val candidateDesc = candidate.description.lowercase()
                val candidateLoc = candidate.location.lowercase()

                val candidateNameTokens = extractTokens(candidateName)
                val candidateDescTokens = extractTokens(candidateDesc)
                val candidateLocTokens = extractTokens(candidateLoc)

                // Require at least some name or description evidence to prevent false positives on category/location alone
                val hasNameEvidence = normalizedName.isEmpty() || candidateName.contains(normalizedName) || normalizedName.contains(candidateName) || nameTokens.intersect(candidateNameTokens).isNotEmpty()
                val hasDescEvidence = normalizedDesc.isEmpty() || candidateDesc.contains(normalizedDesc) || normalizedDesc.contains(candidateDesc) || descTokens.intersect(candidateDescTokens).isNotEmpty()

                if (!hasNameEvidence && !hasDescEvidence) {
                    return@mapNotNull null
                }

                // 1. Item Name Similarity (Weight: 30%)
                if (normalizedName.isNotEmpty()) {
                    if (candidateName == normalizedName) {
                        totalScore += 30
                        reasons.add("Exact item name match")
                    } else {
                        val nameOverlap = nameTokens.intersect(candidateNameTokens).size
                        val unionSize = (nameTokens + candidateNameTokens).size.coerceAtLeast(1)
                        val jaccard = nameOverlap.toDouble() / unionSize
                        val nameScore = (jaccard * 30).toInt()
                        if (nameScore > 0) {
                            totalScore += nameScore
                            reasons.add("Similar item name")
                        } else if (candidateName.contains(normalizedName) || normalizedName.contains(candidateName)) {
                            totalScore += 20
                            reasons.add("Matching item name keyword")
                        }
                    }
                }

                // 2. Item Category (Weight: 20%)
                if (candidate.category == category && category != ItemCategory.OTHER) {
                    totalScore += 20
                    reasons.add("Same category")
                } else if (candidate.category == category) {
                    totalScore += 10
                    reasons.add("Matching category")
                }

                // 3. Description Similarity (Weight: 20%)
                if (normalizedDesc.isNotEmpty() && candidateDesc.isNotEmpty()) {
                    if (candidateDesc == normalizedDesc) {
                        totalScore += 20
                        reasons.add("Identical description")
                    } else {
                        val descOverlap = descTokens.intersect(candidateDescTokens).size
                        val descUnion = (descTokens + candidateDescTokens).size.coerceAtLeast(1)
                        val descScore = ((descOverlap.toDouble() / descUnion) * 20).toInt()
                        if (descScore > 0) {
                            totalScore += descScore
                            reasons.add("Similar description keywords")
                        } else if (candidateDesc.contains(normalizedDesc) || normalizedDesc.contains(candidateDesc)) {
                            totalScore += 15
                            reasons.add("Description keyword overlap")
                        }
                    }
                }

                // 4. Location Similarity (Weight: 15%)
                if (normalizedLoc.isNotEmpty() && candidateLoc.isNotEmpty()) {
                    if (candidateLoc == normalizedLoc) {
                        totalScore += 15
                        reasons.add("Same location")
                    } else {
                        val locOverlap = locTokens.intersect(candidateLocTokens).size
                        if (locOverlap > 0 || candidateLoc.contains(normalizedLoc) || normalizedLoc.contains(candidateLoc)) {
                            totalScore += 12
                            reasons.add("Similar location")
                        }
                    }
                }

                // 5. Date Proximity (Weight: 10%)
                if (date.isNotBlank() && candidate.date.isNotBlank()) {
                    if (candidate.date.equals(date, ignoreCase = true)) {
                        totalScore += 10
                        reasons.add("Close report dates")
                    } else {
                        // Attempt date closeness if parseable
                        val daysDiff = parseDateDifferenceDays(date, candidate.date)
                        if (daysDiff != null && daysDiff <= 3) {
                            totalScore += (10 - (daysDiff * 2)).toInt().coerceAtLeast(4)
                            reasons.add("Close report dates")
                        }
                    }
                }

                // 6. Identifying Details / Attributes (Color, Brand, Model) (Weight: 5%)
                val identifyingKeywords = setOf(
                    "black", "white", "blue", "red", "green", "silver", "gold", "pink", "gray", "grey",
                    "apple", "iphone", "samsung", "dell", "hp", "nike", "jansport", "leather", "canvas"
                )
                val queryAttributes = (nameTokens + descTokens).intersect(identifyingKeywords)
                val candidateAttributes = (candidateNameTokens + candidateDescTokens).intersect(identifyingKeywords)
                val attrOverlap = queryAttributes.intersect(candidateAttributes)
                if (attrOverlap.isNotEmpty()) {
                    totalScore += 5
                    reasons.add("Matching brand/color identifying details")
                }

                val finalScore = totalScore.coerceIn(0, 100)

                // Threshold: Below 40 is not displayed as a suggested match
                if (finalScore >= 40) {
                    ItemMatch(item = candidate, score = finalScore, reasons = reasons.distinct())
                } else {
                    null
                }
            }
            .sortedByDescending { it.score }
    }

    private fun extractTokens(text: String): Set<String> {
        return text.split(Regex("\\s+"))
            .map { it.replace(Regex("[^a-z0-9]"), "") }
            .filter { it.length > 2 && !STOPWORDS.contains(it) }
            .toSet()
    }

    private fun parseDateDifferenceDays(dateStr1: String, dateStr2: String): Long? {
        val formats = listOf(
            SimpleDateFormat("MMM d, yyyy", Locale.US),
            SimpleDateFormat("MM/dd/yyyy", Locale.US),
            SimpleDateFormat("yyyy-MM-dd", Locale.US)
        )
        for (fmt in formats) {
            try {
                val d1 = fmt.parse(dateStr1)
                for (fmt2 in formats) {
                    try {
                        val d2 = fmt2.parse(dateStr2)
                        if (d1 != null && d2 != null) {
                            val diff = kotlin.math.abs(d1.time - d2.time)
                            return diff / (1000 * 60 * 60 * 24)
                        }
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }
}
