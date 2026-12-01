package com.findit.app.domain.matching

import com.findit.app.domain.model.Item
import com.findit.app.domain.model.ItemCategory
import com.findit.app.domain.model.ItemDates
import com.findit.app.domain.model.ItemStatus
import com.findit.app.domain.model.ItemType
import com.findit.app.domain.model.effectiveDateMillis
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Weights used by the similarity scorer. The values do not need to add up to 100:
 * only the components that are available for both reports are normalised.
 */
data class MatchWeights(
    val name: Int = 32,
    val category: Int = 18,
    val description: Int = 20,
    val attributes: Int = 12,
    val location: Int = 10,
    val date: Int = 8
) {
    init {
        require(name >= 0 && category >= 0 && description >= 0 &&
            attributes >= 0 && location >= 0 && date >= 0) {
            "Match weights must not be negative."
        }
        require(name + category + description + attributes + location + date > 0) {
            "At least one match weight must be positive."
        }
    }
}

/**
 * Deterministic, explainable item matching.
 *
 * The score is a similarity ranking from 0 to 100. It is **not** a probability that
 * the reporter owns the item. Callers should present it as a ranking aid.
 */
object ItemMatcher {

    const val DEFAULT_THRESHOLD: Int = 45
    const val DEFAULT_LIMIT: Int = 10

    private const val MIN_TEXT_EVIDENCE = 0.30
    private const val MAX_REASONS = 8

    private val TOKEN_SPLIT = Regex("\\s+")
    private val NON_ALPHANUMERIC = Regex("[^a-z0-9]+")

    private val STOPWORDS = setOf(
        "the", "a", "an", "and", "or", "but", "in", "on", "at", "to", "for",
        "with", "by", "from", "up", "about", "into", "over", "after", "it", "is",
        "was", "were", "be", "this", "that", "these", "those", "my", "your", "his",
        "her", "its", "our", "their", "of", "as", "if", "then", "than", "so",
        "reported", "found", "lost", "missing", "item", "please", "near", "around",
        "some", "any", "has", "have", "had", "contains", "containing", "small",
        "large", "big", "little", "new", "old", "used", "good", "condition"
    )

    private val SHORT_TOKENS = setOf("hp", "id", "pc", "tv", "usb", "mac", "air")

    /** Normalises common wording so "backpack" and "bag" are comparable. */
    private val TOKEN_SYNONYMS = mapOf(
        "backpacks" to "bag",
        "backpack" to "bag",
        "bagpack" to "bag",
        "rucksack" to "bag",
        "purse" to "wallet",
        "billfold" to "wallet",
        "cellphone" to "phone",
        "smartphone" to "phone",
        "mobile" to "phone",
        "iphone" to "phone",
        "earphones" to "headphones",
        "earbuds" to "headphones",
        "headset" to "headphones",
        "spectacles" to "glasses",
        "eyeglasses" to "glasses",
        "keys" to "key",
        "keychain" to "key",
        "identification" to "id",
        "license" to "id",
        "macbook" to "laptop",
        "sneakers" to "shoes",
        "trainers" to "shoes",
        "flask" to "bottle"
    )

    private val COLOR_SYNONYMS = mapOf(
        "black" to "black",
        "ebony" to "black",
        "white" to "white",
        "ivory" to "white",
        "blue" to "blue",
        "navy" to "blue",
        "azure" to "blue",
        "cyan" to "blue",
        "red" to "red",
        "maroon" to "red",
        "burgundy" to "red",
        "crimson" to "red",
        "green" to "green",
        "olive" to "green",
        "mint" to "green",
        "silver" to "silver",
        "gray" to "gray",
        "grey" to "gray",
        "charcoal" to "gray",
        "gold" to "gold",
        "golden" to "gold",
        "pink" to "pink",
        "rose" to "pink",
        "brown" to "brown",
        "tan" to "brown",
        "beige" to "beige",
        "purple" to "purple",
        "violet" to "purple",
        "lavender" to "purple",
        "orange" to "orange",
        "yellow" to "yellow",
        "clear" to "clear",
        "transparent" to "clear",
        "multicolor" to "multicolor",
        "rainbow" to "multicolor"
    )

    private val BRAND_SYNONYMS = mapOf(
        "apple" to "apple",
        "iphone" to "apple",
        "ipad" to "apple",
        "macbook" to "apple",
        "airpods" to "apple",
        "imac" to "apple",
        "samsung" to "samsung",
        "galaxy" to "samsung",
        "google" to "google",
        "pixel" to "google",
        "dell" to "dell",
        "hp" to "hp",
        "lenovo" to "lenovo",
        "asus" to "asus",
        "acer" to "acer",
        "msi" to "msi",
        "nike" to "nike",
        "adidas" to "adidas",
        "puma" to "puma",
        "converse" to "converse",
        "vans" to "vans",
        "jansport" to "jansport",
        "herschel" to "herschel",
        "northface" to "northface",
        "sony" to "sony",
        "bose" to "bose",
        "jbl" to "jbl",
        "beats" to "beats",
        "sennheiser" to "sennheiser",
        "canon" to "canon",
        "nikon" to "nikon",
        "fujifilm" to "fujifilm",
        "casio" to "casio",
        "seiko" to "seiko",
        "fossil" to "fossil"
    )

    /**
     * Finds opposite-type active reports that are similar to the supplied report.
     *
     * @param dateMillis preferred date value. When null, [date] is parsed as a
     * legacy free-text value.
     * @param excludeReportedById optional reporter identifier to omit. Used to
     * avoid suggesting a user's own reports back to them.
     * @param threshold minimum similarity score (0..100).
     * @param limit maximum number of ranked results.
     */
    fun findMatches(
        name: String,
        category: ItemCategory,
        location: String,
        date: String,
        description: String,
        type: ItemType,
        candidates: List<Item>,
        dateMillis: Long? = null,
        excludeReportedById: String? = null,
        weights: MatchWeights = MatchWeights(),
        threshold: Int = DEFAULT_THRESHOLD,
        limit: Int = DEFAULT_LIMIT
    ): List<ItemMatch> {
        if (limit <= 0) return emptyList()

        val query = MatchQuery(
            name = TextFeatures.from(name),
            description = TextFeatures.from(description),
            location = TextFeatures.from(location),
            dateMillis = dateMillis ?: ItemDates.parseToEpochMillis(date)
        )

        // Location or category alone is not enough evidence. Wait for a name or
        // description before showing suggestions.
        if (!query.hasTextEvidence) return emptyList()

        val targetType = if (type == ItemType.LOST) ItemType.FOUND else ItemType.LOST
        val targetStatus = if (targetType == ItemType.LOST) ItemStatus.LOST else ItemStatus.FOUND

        val seen = HashSet<String>(candidates.size)
        val matches = ArrayList<ItemMatch>(min(candidates.size, limit * 2))

        for (candidate in candidates) {
            if (candidate.type != targetType) continue
            if (candidate.status != targetStatus) continue

            if (!excludeReportedById.isNullOrBlank() &&
                candidate.reportedById.equals(excludeReportedById, ignoreCase = true)
            ) {
                continue
            }

            val dedupeKey = candidate.id.ifBlank {
                "${candidate.name}|${candidate.location}|${candidate.date}"
            }
            if (!seen.add(dedupeKey)) continue

            scoreCandidate(query, category, candidate, weights, threshold)?.let(matches::add)
        }

        return matches
            .sortedWith(
                compareByDescending<ItemMatch> { it.score }
                    .thenByDescending { it.item.effectiveDateMillis() ?: Long.MIN_VALUE }
            )
            .take(limit)
    }

    private fun scoreCandidate(
        query: MatchQuery,
        queryCategory: ItemCategory,
        candidate: Item,
        weights: MatchWeights,
        threshold: Int
    ): ItemMatch? {
        val candidateName = TextFeatures.from(candidate.name)
        val candidateDescription = TextFeatures.from(candidate.description)
        val candidateLocation = TextFeatures.from(candidate.location)

        val nameScore = nameSimilarity(query.name, candidateName)
        val descriptionScore = descriptionSimilarity(query.description, candidateDescription)
        val attributeMatch = attributeSimilarity(query, candidateName, candidateDescription)
        val categoryScore = categorySimilarity(queryCategory, candidate.category)
        val locationScore = locationSimilarity(query.location, candidateLocation)
        val daysApart = ItemDates.daysBetween(
            query.dateMillis,
            candidate.effectiveDateMillis()
        )
        val dateScore = dateSimilarity(daysApart)

        val hasTextMatch = nameScore >= MIN_TEXT_EVIDENCE ||
            descriptionScore >= MIN_TEXT_EVIDENCE
        val hasAttributeMatch = (attributeMatch?.score ?: 0.0) >= 0.5
        if (!hasTextMatch && !hasAttributeMatch) return null

        // If both reports have a specific category and they disagree, demand
        // stronger textual evidence before surfacing the candidate.
        if (queryCategory != candidate.category &&
            queryCategory != ItemCategory.OTHER &&
            candidate.category != ItemCategory.OTHER &&
            nameScore < 0.45 &&
            descriptionScore < 0.35
        ) {
            return null
        }

        var earned = 0.0
        var available = 0.0
        val reasons = mutableListOf<String>()

        fun add(weight: Int, component: Double?, reason: String?) {
            if (weight <= 0 || component == null) return
            val clamped = component.coerceIn(0.0, 1.0)
            available += weight
            earned += weight * clamped
            if (reason != null && clamped > 0.0) reasons.add(reason)
        }

        add(
            weights.name,
            nameScore.takeIf {
                query.name.normalized.isNotBlank() && candidateName.normalized.isNotBlank()
            },
            nameReason(nameScore)
        )
        add(
            weights.category,
            categoryScore,
            categoryReason(queryCategory, candidate.category)
        )
        add(
            weights.description,
            descriptionScore.takeIf {
                query.description.normalized.isNotBlank() &&
                    candidateDescription.normalized.isNotBlank()
            },
            descriptionReason(descriptionScore)
        )
        if (attributeMatch != null) {
            add(weights.attributes, attributeMatch.score, null)
            reasons.addAll(attributeMatch.reasons)
        }
        add(
            weights.location,
            locationScore.takeIf {
                query.location.normalized.isNotBlank() &&
                    candidateLocation.normalized.isNotBlank()
            },
            locationReason(locationScore)
        )
        add(
            weights.date,
            dateScore,
            daysApart?.let(::dateReason)
        )

        if (available == 0.0) return null

        val score = ((earned / available) * 100.0).roundToInt().coerceIn(0, 100)
        if (score < threshold) return null

        return ItemMatch(
            item = candidate,
            score = score,
            reasons = reasons.distinct().take(MAX_REASONS)
        )
    }

    private fun nameSimilarity(query: TextFeatures, candidate: TextFeatures): Double {
        if (query.normalized.isBlank() || candidate.normalized.isBlank()) return 0.0
        if (query.normalized == candidate.normalized) return 1.0

        val tokenScore = tokenSimilarity(query.tokens, candidate.tokens)
        val containment = containmentSimilarity(query.normalized, candidate.normalized)
        val fuzzy = normalizedLevenshtein(query.normalized, candidate.normalized) * 0.9
        return maxOf(tokenScore, containment, fuzzy).coerceIn(0.0, 1.0)
    }

    private fun descriptionSimilarity(query: TextFeatures, candidate: TextFeatures): Double {
        if (query.normalized.isBlank() || candidate.normalized.isBlank()) return 0.0
        if (query.normalized == candidate.normalized) return 1.0
        return tokenSimilarity(query.tokens, candidate.tokens)
    }

    private fun categorySimilarity(query: ItemCategory, candidate: ItemCategory): Double = when {
        query == candidate && query != ItemCategory.OTHER -> 1.0
        query == candidate -> 0.4
        query == ItemCategory.OTHER || candidate == ItemCategory.OTHER -> 0.25
        else -> 0.0
    }

    private fun locationSimilarity(query: TextFeatures, candidate: TextFeatures): Double {
        if (query.normalized.isBlank() || candidate.normalized.isBlank()) return 0.0
        if (query.normalized == candidate.normalized) return 1.0

        val tokenScore = tokenSimilarity(query.tokens, candidate.tokens)
        val containment = containmentSimilarity(query.normalized, candidate.normalized) * 0.95
        return maxOf(tokenScore, containment).coerceIn(0.0, 1.0)
    }

    private fun dateSimilarity(daysApart: Long?): Double? {
        if (daysApart == null) return null
        return when {
            daysApart == 0L -> 1.0
            daysApart == 1L -> 0.9
            daysApart <= 3L -> 0.75
            daysApart <= 7L -> 0.55
            daysApart <= 14L -> 0.35
            daysApart <= 30L -> 0.15
            else -> 0.0
        }
    }

    private fun attributeSimilarity(
        query: MatchQuery,
        candidateName: TextFeatures,
        candidateDescription: TextFeatures
    ): AttributeMatch? {
        val queryColors = query.name.colors + query.description.colors
        val queryBrands = query.name.brands + query.description.brands
        val queryModels = query.name.models + query.description.models

        val candidateColors = candidateName.colors + candidateDescription.colors
        val candidateBrands = candidateName.brands + candidateDescription.brands
        val candidateModels = candidateName.models + candidateDescription.models

        val components = mutableListOf<Double>()
        val reasons = mutableListOf<String>()

        if (queryColors.isNotEmpty() && candidateColors.isNotEmpty()) {
            val shared = queryColors.intersect(candidateColors)
            components.add(if (shared.isEmpty()) 0.0 else 1.0)
            if (shared.isNotEmpty()) {
                reasons.add("Same color: ${shared.sorted().joinToString(", ")}")
            }
        }

        if (queryBrands.isNotEmpty() && candidateBrands.isNotEmpty()) {
            val shared = queryBrands.intersect(candidateBrands)
            components.add(if (shared.isEmpty()) 0.0 else 1.0)
            if (shared.isNotEmpty()) {
                reasons.add("Same brand: ${shared.sorted().joinToString(", ")}")
            }
        }

        if (queryModels.isNotEmpty() && candidateModels.isNotEmpty()) {
            val shared = queryModels.intersect(candidateModels)
            components.add(if (shared.isEmpty()) 0.0 else 1.0)
            if (shared.isNotEmpty()) {
                reasons.add("Same model detail: ${shared.sorted().joinToString(", ")}")
            }
        }

        if (components.isEmpty()) return null
        return AttributeMatch(
            score = components.average(),
            reasons = reasons
        )
    }

    private fun tokenSimilarity(first: Set<String>, second: Set<String>): Double {
        if (first.isEmpty() || second.isEmpty()) return 0.0
        val intersection = first.count { it in second }
        if (intersection == 0) return 0.0

        // Coverage of the larger token set. This rewards subsets such as
        // "blue backpack" vs "blue JanSport backpack" without letting a single
        // generic word match a long description.
        return intersection.toDouble() / max(first.size, second.size)
    }

    private fun containmentSimilarity(first: String, second: String): Double {
        if (first.isBlank() || second.isBlank()) return 0.0
        if (first == second) return 1.0
        if (!first.contains(second) && !second.contains(first)) return 0.0

        val shorter = min(first.length, second.length).toDouble()
        val longer = max(first.length, second.length).toDouble()
        return 0.75 + 0.2 * (shorter / longer)
    }

    private fun normalizedLevenshtein(first: String, second: String): Double {
        if (first == second) return 1.0
        if (first.isEmpty() || second.isEmpty()) return 0.0

        val distance = levenshteinDistance(first, second)
        return (1.0 - distance.toDouble() / max(first.length, second.length))
            .coerceIn(0.0, 1.0)
    }

    /** Two-row Levenshtein implementation; names are short so this stays cheap. */
    private fun levenshteinDistance(first: String, second: String): Int {
        if (first.length > second.length) return levenshteinDistance(second, first)

        var previous = IntArray(first.length + 1) { it }
        var current = IntArray(first.length + 1)

        for (j in 1..second.length) {
            current[0] = j
            for (i in 1..first.length) {
                val substitutionCost = if (first[i - 1] == second[j - 1]) 0 else 1
                current[i] = minOf(
                    current[i - 1] + 1,
                    previous[i] + 1,
                    previous[i - 1] + substitutionCost
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[first.length]
    }

    private fun nameReason(score: Double): String? = when {
        score >= 0.95 -> "Exact item name"
        score >= 0.75 -> "Very similar item name"
        score >= 0.50 -> "Similar item name"
        score >= MIN_TEXT_EVIDENCE -> "Related item name"
        else -> null
    }

    private fun descriptionReason(score: Double): String? = when {
        score >= 0.80 -> "Very similar description"
        score >= 0.50 -> "Similar description details"
        score >= MIN_TEXT_EVIDENCE -> "Some description overlap"
        else -> null
    }

    private fun categoryReason(query: ItemCategory, candidate: ItemCategory): String? = when {
        query == candidate && query != ItemCategory.OTHER -> "Same category"
        query == candidate -> "Category not specified"
        query == ItemCategory.OTHER || candidate == ItemCategory.OTHER -> "Related category"
        else -> null
    }

    private fun locationReason(score: Double): String? = when {
        score >= 0.95 -> "Same location"
        score >= 0.65 -> "Nearby location"
        score >= 0.35 -> "Related location"
        else -> null
    }

    private fun dateReason(daysApart: Long): String? = when {
        daysApart == 0L -> "Same report date"
        daysApart == 1L -> "Reported one day apart"
        daysApart <= 3L -> "Reported within 3 days"
        daysApart <= 7L -> "Reported within a week"
        daysApart <= 30L -> "Reported within a month"
        else -> null
    }

    private data class MatchQuery(
        val name: TextFeatures,
        val description: TextFeatures,
        val location: TextFeatures,
        val dateMillis: Long?
    ) {
        val hasTextEvidence: Boolean
            get() = name.normalized.isNotBlank() || description.normalized.isNotBlank()
    }

    private data class TextFeatures(
        val normalized: String,
        val tokens: Set<String>,
        val colors: Set<String>,
        val brands: Set<String>,
        val models: Set<String>
    ) {
        companion object {
            fun from(text: String): TextFeatures {
                val normalized = normalize(text)
                if (normalized.isBlank()) {
                    return TextFeatures("", emptySet(), emptySet(), emptySet(), emptySet())
                }

                val meaningful = normalized.split(TOKEN_SPLIT)
                    .filter { token ->
                        token.isNotBlank() &&
                            (token.length > 2 || token in SHORT_TOKENS || token.any(Char::isDigit))
                    }
                    .filterNot { it in STOPWORDS }

                val tokens = meaningful
                    .map { TOKEN_SYNONYMS[it] ?: it }
                    .toSet()

                return TextFeatures(
                    normalized = normalized,
                    tokens = tokens,
                    colors = meaningful.mapNotNull { COLOR_SYNONYMS[it] }.toSet(),
                    brands = meaningful.mapNotNull { BRAND_SYNONYMS[it] }.toSet(),
                    models = meaningful.filter { token -> token.any(Char::isDigit) }.toSet()
                )
            }

            private fun normalize(text: String): String =
                text.lowercase(Locale.ROOT)
                    .replace(NON_ALPHANUMERIC, " ")
                    .trim()
        }
    }

    private data class AttributeMatch(
        val score: Double,
        val reasons: List<String>
    )
}
