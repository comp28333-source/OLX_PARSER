package com.parser.filter

import com.parser.model.GlobalSettings
import com.parser.model.Listing
import com.parser.model.LocationScope
import com.parser.model.SearchProfile
import kotlin.math.abs
import kotlin.math.roundToInt

data class ScoringResult(
    val passed: Boolean,
    val listing: Listing,
    val isDeal: Boolean,
    val rejectReason: String? = null
)

class ListingScorer {

    private val baitPrices = setOf(0, 1, 2, 5, 10, 99999, 999999, 9999999)

    fun evaluate(
        listing: Listing,
        profile: SearchProfile,
        globalSettings: GlobalSettings,
        medianPrice: Int?
    ): ScoringResult {
        val price = listing.price
        if (price in baitPrices || price < profile.minPrice || (profile.maxPrice > 0 && price > profile.maxPrice)) {
            return ScoringResult(false, listing, false, "Цена вне диапазона: $price")
        }

        val haystack = "${listing.title} ${listing.description}".lowercase()

        if (profile.titleMustContainQuery) {
            val titleLow = listing.title.lowercase()
            val qWords = profile.query.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
            if (qWords.isNotEmpty() && qWords.any { !titleLow.contains(it) }) {
                return ScoringResult(false, listing, false, "Нет ключевого слова в заголовке")
            }
        }

        for (stop in profile.hardStopKeywords) {
            val k = stop.trim().lowercase()
            if (k.isNotEmpty() && haystack.contains(k)) {
                return ScoringResult(false, listing, false, "Стоп-слово: $stop")
            }
        }

        if (profile.excludeSellers.isNotEmpty() && listing.sellerName.isNotBlank()) {
            val sellerLow = listing.sellerName.lowercase()
            if (profile.excludeSellers.any { sellerLow.contains(it.trim().lowercase()) }) {
                return ScoringResult(false, listing, false, "Исключённый продавец")
            }
        }

        for (req in profile.mustContainAll) {
            val k = req.trim().lowercase()
            if (k.isNotEmpty() && !haystack.contains(k)) {
                return ScoringResult(false, listing, false, "Нет обязательного слова: $req")
            }
        }

        if (profile.mustContainAny.isNotEmpty()) {
            val anyHit = profile.mustContainAny.any { k ->
                val clean = k.trim().lowercase()
                clean.isNotEmpty() && haystack.contains(clean)
            }
            if (!anyHit) {
                return ScoringResult(false, listing, false, "Нет совпадения по mustContainAny")
            }
        }

        for (rawRx in profile.customRegexFilters) {
            val pattern = rawRx.trim()
            if (pattern.isEmpty()) continue
            val negate = pattern.startsWith("!")
            val rx = runCatching {
                Regex(if (negate) pattern.drop(1) else pattern, RegexOption.IGNORE_CASE)
            }.getOrNull() ?: continue
            val matched = rx.containsMatchIn(haystack)
            if ((negate && matched) || (!negate && !matched)) {
                return ScoringResult(false, listing, false, "Regex-фильтр: $rawRx")
            }
        }

        var score = 0
        val reasons = mutableListOf<String>()

        for ((kw, pts) in profile.boostKeywords) {
            val k = kw.trim().lowercase()
            if (k.isNotEmpty() && haystack.contains(k)) {
                score += pts
                reasons.add("+${pts} ($kw)")
            }
        }

        for ((kw, pts) in profile.penaltyKeywords) {
            val k = kw.trim().lowercase()
            if (k.isNotEmpty() && haystack.contains(k) && pts != 0) {
                val delta = -abs(pts)
                score += delta
                reasons.add("$delta ($kw)")
            }
        }

        if (listing.locationScope == LocationScope.LOCAL && profile.location.localCityScoreBonus != 0) {
            score += profile.location.localCityScoreBonus
            reasons.add("+${profile.location.localCityScoreBonus} (Город)")
        }

        var discountPct = 0
        if (profile.marketBaseline.enabled && medianPrice != null && medianPrice > 0 && price < medianPrice) {
            discountPct = (((medianPrice - price).toDouble() / medianPrice) * 100.0).roundToInt()
            if (discountPct >= profile.marketBaseline.discountBonusPercent) {
                score += profile.marketBaseline.discountBonusPoints
                reasons.add("+${profile.marketBaseline.discountBonusPoints} (-$discountPct% от медианы $medianPrice)")
            }
        }

        val threshold = if (listing.locationScope == LocationScope.LOCAL) {
            globalSettings.notifications.minScoreToNotify
        } else {
            profile.location.minScoreForUkraine
        }
        val scoredListing = listing.copy(
            score = score,
            medianPrice = medianPrice,
            discountPercent = discountPct,
            matchedReasons = reasons
        )
        return ScoringResult(true, scoredListing, score >= threshold)
    }
}
