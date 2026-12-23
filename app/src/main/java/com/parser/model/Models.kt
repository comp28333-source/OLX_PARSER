package com.parser.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class LocationScope {
    LOCAL,
    UKRAINE
}

@Serializable
enum class FeedSort { NEWEST, CHEAPEST, BEST_SCORE }

enum class NotificationMode {
    SYSTEM_TRAY,
    TELEGRAM,
    BOTH,
    NONE
}

@Immutable
@Serializable
data class AppConfig(
    val globalSettings: GlobalSettings = GlobalSettings(),
    val searchProfiles: List<SearchProfile> = emptyList()
)

@Immutable
@Serializable
data class GlobalSettings(
    val checkIntervalMinutes: Int = 10,
    val requestDelayMinMs: Long = 2500L,
    val requestDelayMaxMs: Long = 6000L,
    val maxRetries: Int = 3,
    val userAgents: List<String> = listOf(
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36",
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    ),
    val proxies: List<String> = emptyList(),
    val notifications: NotificationSettings = NotificationSettings(),
    val telegramPollingEnabled: Boolean = false,
    val autoStartOnBoot: Boolean = false
)

@Immutable
@Serializable
data class NotificationSettings(
    val mode: NotificationMode = NotificationMode.BOTH,
    val groupSimilar: Boolean = true,
    val minScoreToNotify: Int = 25,
    val quietHours: QuietHours = QuietHours(),
    val telegram: TelegramSettings = TelegramSettings(),
    val systemNotification: SystemNotificationSettings = SystemNotificationSettings()
)

@Immutable
@Serializable
data class QuietHours(
    val enabled: Boolean = true,
    val from: String = "23:00",
    val to: String = "08:00"
)

@Immutable
@Serializable
data class TelegramSettings(
    val enabled: Boolean = false,
    val botToken: String = "",
    val chatId: String = ""
)

@Immutable
@Serializable
data class SystemNotificationSettings(
    val enabled: Boolean = true,
    val showImage: Boolean = true,
    val playSound: Boolean = true,
    val clickAction: String = "OPEN_URL"
)

@Immutable
@Serializable
data class LocationConfig(
    val preferredCitySlug: String = "chernigov",
    val searchRadiusKm: Int = 30,
    val localCityScoreBonus: Int = 25,
    val fallbackToAllUkraine: Boolean = true,
    val minScoreForUkraine: Int = 50
)

@Immutable
@Serializable
data class MarketBaselineConfig(
    val enabled: Boolean = true,
    val minSamples: Int = 15,
    val discountBonusPercent: Int = 20,
    val discountBonusPoints: Int = 50
)

@Immutable
@Serializable
data class SearchProfile(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val site: String = "OLX_UA",
    val query: String,
    val categoryPath: String? = null,
    val location: LocationConfig = LocationConfig(),
    val minPrice: Int = 0,
    val maxPrice: Int = 500000,
    val currency: String = "UAH",
    val maxPagesLocal: Int = 2,
    val maxPagesAllUkraine: Int = 2,
    val mustContainAny: List<String> = emptyList(),
    val mustContainAll: List<String> = emptyList(),
    val hardStopKeywords: List<String> = emptyList(),
    val boostKeywords: Map<String, Int> = emptyMap(),
    val penaltyKeywords: Map<String, Int> = emptyMap(),
    val marketBaseline: MarketBaselineConfig = MarketBaselineConfig(),
    val excludeSellers: List<String> = emptyList(),
    val onlyPrivateSellers: Boolean = false,
    val notifyOnPriceDropPercent: Int = 5,
    val notificationModeOverride: NotificationMode? = null,
    val customRegexFilters: List<String> = emptyList(),
    val titleMustContainQuery: Boolean = false
)

@Immutable
data class Listing(
    val id: Long = 0L,
    val externalId: String,
    val profileId: String,
    val title: String,
    val price: Int,
    val currency: String = "UAH",
    val url: String,
    val imageUrl: String = "",
    val locationText: String = "",
    val locationScope: LocationScope = LocationScope.UKRAINE,
    val sellerName: String = "",
    val isPrivate: Boolean = true,
    val description: String = "",
    val score: Int = 0,
    val medianPrice: Int? = null,
    val discountPercent: Int = 0,
    val matchedReasons: List<String> = emptyList(),
    val isIgnored: Boolean = false,
    val isFavorite: Boolean = false,
    val isNotified: Boolean = false,
    val publishedAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
data class PriceChangeEvent(
    val externalId: String,
    val oldPrice: Int,
    val newPrice: Int,
    val dropPercent: Int
)

@Immutable
data class ListingAlert(
    val listing: Listing,
    val profile: SearchProfile,
    val isDeal: Boolean,
    val priceChange: PriceChangeEvent? = null,
    val effectiveMode: NotificationMode
)

@Immutable
data class ProfileStats(
    val profileId: String,
    val profileName: String,
    val totalListings: Int,
    val localListings: Int,
    val ukraineListings: Int,
    val dealsCount: Int,
    val medianPrice: Int?,
    val lastUpdatedAt: Long?
)

@Immutable
data class LogEntry(
    val id: Long,
    val level: String,
    val tag: String,
    val message: String,
    val createdAt: Long
)

@Immutable
data class MonitorStatus(
    val isRunning: Boolean = false,
    val isScanningNow: Boolean = false,
    val currentStage: String = "Ожидание",
    val lastScanAt: Long? = null,
    val lastScanNewDeals: Int = 0,
    val nextScanAt: Long? = null
)
