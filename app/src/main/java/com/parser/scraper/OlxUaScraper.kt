package com.parser.scraper

import com.parser.model.GlobalSettings
import com.parser.model.Listing
import com.parser.model.LocationScope
import com.parser.model.SearchProfile
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLEncoder
import java.util.Calendar

class OlxUaScraper : MarketplaceScraper {

    override suspend fun scrape(
        profile: SearchProfile,
        scope: LocationScope,
        settings: GlobalSettings,
        onLog: (String) -> Unit
    ): List<Listing> {
        val pages = if (scope == LocationScope.LOCAL) {
            profile.maxPagesLocal.coerceIn(1, 5)
        } else {
            profile.maxPagesAllUkraine.coerceIn(1, 5)
        }
        val collected = LinkedHashMap<String, Listing>()

        for (page in 1..pages) {
            val url = buildSearchUrl(profile, scope, page)
            onLog("Запрос [$scope] стр.$page: $url")
            val html = HttpClientProvider.fetchHtmlWithRetry(url, settings, onLog)
            if (html.isNullOrBlank()) {
                onLog("Пустой ответ на стр.$page ($scope)")
                break
            }
            val parsed = parseListingPage(html, profile, scope)
            onLog("Стр.$page ($scope): найдено ${parsed.size} карточек")
            if (parsed.isEmpty()) break
            parsed.forEach { item ->
                collected.putIfAbsent(item.externalId, item)
            }
        }
        return collected.values.toList()
    }

    fun buildSearchUrl(profile: SearchProfile, scope: LocationScope, page: Int): String {
        val cat = profile.categoryPath?.trim()?.trim('/')?.takeIf { it.isNotEmpty() } ?: "list"
        val city = if (scope == LocationScope.LOCAL) {
            profile.location.preferredCitySlug.trim().trim('/').takeIf { it.isNotEmpty() }
        } else null
        val qSlug = URLEncoder.encode(profile.query.trim(), "UTF-8").replace("+", "-")
        val path = buildString {
            append("https://www.olx.ua/uk/").append(cat).append("/")
            if (city != null) append(city).append("/")
            append("q-").append(qSlug).append("/")
        }
        val params = mutableListOf("search%5Border%5D=created_at%3Adesc")
        if (profile.minPrice > 0) params.add("search%5Bfilter_float_price:from%5D=${profile.minPrice}")
        if (profile.maxPrice > 0) params.add("search%5Bfilter_float_price:to%5D=${profile.maxPrice}")
        if (city != null && profile.location.searchRadiusKm > 0) {
            params.add("search%5Bdist%5D=${profile.location.searchRadiusKm}")
        }
        if (profile.onlyPrivateSellers) {
            params.add("search%5Bprivate_business%5D=private")
        }
        if (page > 1) params.add("page=$page")
        return "$path?${params.joinToString("&")}"
    }

    private fun parseListingPage(html: String, profile: SearchProfile, scope: LocationScope): List<Listing> {
        val doc = Jsoup.parse(html)
        var cards = emptyList<Element>()
        for (sel in OlxSelectors.cardContainers) {
            val found = doc.select(sel)
            if (found.isNotEmpty()) { cards = found; break }
        }
        val result = mutableListOf<Listing>()
        var idx = 0
        for (card in cards) {
            val linkEl = firstMatch(card, OlxSelectors.linkSelectors) ?: continue
            val rawHref = linkEl.attr("href").trim()
            if (rawHref.isBlank() || !rawHref.contains("/d/")) continue
            val absUrl = if (rawHref.startsWith("http")) rawHref else "https://www.olx.ua$rawHref"
            val cleanUrl = absUrl.substringBefore("?").substringBefore("#")

            val extId = card.id().trim().takeIf { it.isNotBlank() }
                ?: Regex("ID([A-Za-z0-9]+)").find(cleanUrl)?.groupValues?.getOrNull(1)
                ?: cleanUrl.hashCode().toString()

            val title = firstMatch(card, OlxSelectors.titleSelectors)?.text()?.trim().orEmpty()
                .ifBlank { linkEl.text().trim() }
            if (title.isBlank()) continue

            val priceText = firstMatch(card, OlxSelectors.priceSelectors)?.text().orEmpty()
            val price = priceText.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0
            val locText = firstMatch(card, OlxSelectors.locationDateSelectors)?.text()?.trim().orEmpty()

            val imgEl = card.selectFirst("img")
            val rawImg = imgEl?.attr("src")?.takeIf { it.startsWith("http") }
                ?: imgEl?.attr("data-src")?.takeIf { it.startsWith("http") } ?: ""
            val imageUrl = if (rawImg.contains("no_thumbnail") || rawImg.endsWith(".svg")) "" else rawImg

            val isTop = card.selectFirst("[data-testid=adCard-featured]") != null || card.text().contains("ТОП")
            val pubAt = parseOlxDate(locText, idx++, isTop)
            result.add(
                Listing(
                    externalId = extId, profileId = profile.id, title = title,
                    price = price, currency = profile.currency, url = cleanUrl,
                    imageUrl = imageUrl, locationText = locText, locationScope = scope,
                    publishedAt = pubAt
                )
            )
        }
        return result
    }

    private fun firstMatch(root: Element, selectors: List<String>): Element? {
        for (s in selectors) {
            val el = root.selectFirst(s)
            if (el != null) return el
        }
        return null
    }

    suspend fun fetchDescription(url: String, settings: GlobalSettings): String {
        val html = HttpClientProvider.fetchHtmlWithRetry(url, settings) ?: return ""
        val doc = Jsoup.parse(html)
        for (sel in OlxSelectors.detailDescriptionSelectors) {
            val el = doc.selectFirst(sel)
            if (el != null && el.text().isNotBlank()) return el.text().trim()
        }
        return ""
    }

    private fun parseOlxDate(locText: String, idx: Int, isTop: Boolean): Long {
        val now = System.currentTimeMillis()
        if (isTop) return now - 86_400_000L * 7 - idx * 1000L
        val low = locText.lowercase()
        val timeMatch = Regex("(\\d{1,2}):(\\d{2})").find(low)
        val cal = Calendar.getInstance()
        if (low.contains("сьогодні") || low.contains("сегодня")) {
            if (timeMatch != null) {
                cal.set(Calendar.HOUR_OF_DAY, timeMatch.groupValues[1].toInt())
                cal.set(Calendar.MINUTE, timeMatch.groupValues[2].toInt())
                cal.set(Calendar.SECOND, 0)
            }
            return cal.timeInMillis - idx * 10L
        }
        if (low.contains("вчора") || low.contains("вчера")) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
            if (timeMatch != null) {
                cal.set(Calendar.HOUR_OF_DAY, timeMatch.groupValues[1].toInt())
                cal.set(Calendar.MINUTE, timeMatch.groupValues[2].toInt())
            }
            return cal.timeInMillis - idx * 10L
        }
        return now - 86_400_000L * 2 - idx * 1000L
    }
}