package com.parser.service

import android.content.Context
import com.parser.config.ConfigManager
import com.parser.filter.ListingScorer
import com.parser.model.Listing
import com.parser.model.ListingAlert
import com.parser.model.LocationScope
import com.parser.model.MonitorStatus
import com.parser.model.SearchProfile
import com.parser.notifier.CompositeNotifier
import com.parser.notifier.SystemNotifier
import com.parser.notifier.TelegramNotifier
import com.parser.scraper.OlxUaScraper
import com.parser.storage.DatabaseHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class MonitorEngine private constructor(context: Context) {

    val configManager = ConfigManager.getInstance(context)
    val db = DatabaseHelper.getInstance(context)
    private val scraper = OlxUaScraper()
    private val scorer = ListingScorer()

    val systemNotifier = SystemNotifier(context) { configManager.current.globalSettings }
    val telegramNotifier = TelegramNotifier { configManager.current.globalSettings }
    val compositeNotifier = CompositeNotifier(systemNotifier, telegramNotifier) { configManager.current.globalSettings }

    private val scanMutex = Mutex()
    private val _status = MutableStateFlow(MonitorStatus())
    val status: StateFlow<MonitorStatus> = _status.asStateFlow()

    fun setServiceRunning(running: Boolean, nextScanAt: Long? = null) {
        _status.value = _status.value.copy(isRunning = running, nextScanAt = nextScanAt)
    }

    fun updateNextScan(nextScanAt: Long?) {
        _status.value = _status.value.copy(nextScanAt = nextScanAt)
    }

    suspend fun runScanCycle(): Int {
        if (scanMutex.isLocked) return 0
        return scanMutex.withLock {
            val cfg = configManager.current
            val profiles = cfg.searchProfiles.filter { it.enabled }
            _status.value = _status.value.copy(isScanningNow = true, currentStage = "Старт сканирования...")
            db.addLog("INFO", "Scan", "Запуск цикла по ${profiles.size} активным профилям")

            val allAlerts = mutableListOf<ListingAlert>()
            try {
                for (profile in profiles) {
                    val foundLocalIds = HashSet<String>()
                    if (profile.location.preferredCitySlug.isNotBlank()) {
                        _status.value = _status.value.copy(currentStage = "${profile.name}: Город (${profile.location.preferredCitySlug})")
                        val localItems = scraper.scrape(profile, LocationScope.LOCAL, cfg.globalSettings) { msg ->
                            db.addLog("INFO", "Scraper", msg)
                        }
                        localItems.forEach { foundLocalIds.add(it.externalId) }
                        processItems(localItems, profile, allAlerts)
                    }

                    if (profile.location.fallbackToAllUkraine) {
                        _status.value = _status.value.copy(currentStage = "${profile.name}: Вся Украина")
                        val uaItems = scraper.scrape(profile, LocationScope.UKRAINE, cfg.globalSettings) { msg ->
                            db.addLog("INFO", "Scraper", msg)
                        }.filterNot { it.externalId in foundLocalIds }
                        processItems(uaItems, profile, allAlerts)
                    }
                }

                if (allAlerts.isNotEmpty()) {
                    _status.value = _status.value.copy(currentStage = "Отправка ${allAlerts.size} уведомлений")
                    val sent = compositeNotifier.dispatchBatch(allAlerts)
                    sent.forEach { db.markNotified(it.listing.externalId, it.profile.id) }
                    db.addLog("INFO", "Notify", "Отправлено уведомлений: ${sent.size}")
                }
            } catch (e: Exception) {
                db.addLog("ERROR", "Scan", "Ошибка цикла: ${e.message}")
            } finally {
                val now = System.currentTimeMillis()
                _status.value = _status.value.copy(
                    isScanningNow = false,
                    currentStage = "Ожидание",
                    lastScanAt = now,
                    lastScanNewDeals = allAlerts.size
                )
            }
            allAlerts.size
        }
    }

    private fun processItems(
        items: List<Listing>,
        profile: SearchProfile,
        alertsOut: MutableList<ListingAlert>
    ) {
        val g = configManager.current.globalSettings
        val median = db.calculateMedianPrice(profile.id, profile.marketBaseline.minSamples)

        for (raw in items) {
            if (db.isIgnored(raw.externalId, profile.id)) continue
            val res = scorer.evaluate(raw, profile, g, median)
            if (!res.passed) continue

            val (isNew, priceChange) = db.upsertListing(res.listing)
            val significantDrop = priceChange != null && priceChange.dropPercent >= profile.notifyOnPriceDropPercent
            val needNotify = res.isDeal && (isNew || significantDrop || !db.wasAlreadyNotified(res.listing.externalId, profile.id))

            if (needNotify) {
                val mode = profile.notificationModeOverride ?: g.notifications.mode
                alertsOut.add(
                    ListingAlert(
                        listing = res.listing,
                        profile = profile,
                        isDeal = true,
                        priceChange = priceChange,
                        effectiveMode = mode
                    )
                )
            }
        }
    }

    companion object {
        @Volatile
        private var instance: MonitorEngine? = null

        fun getInstance(context: Context): MonitorEngine =
            instance ?: synchronized(this) {
                instance ?: MonitorEngine(context.applicationContext).also { instance = it }
            }
    }
}
