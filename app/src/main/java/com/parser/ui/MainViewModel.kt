package com.parser.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.parser.model.FeedSort
import com.parser.model.GlobalSettings
import com.parser.model.Listing
import com.parser.model.ListingAlert
import com.parser.model.LocationScope
import com.parser.model.LogEntry
import com.parser.model.NotificationMode
import com.parser.model.ProfileStats
import com.parser.model.SearchProfile
import com.parser.service.MonitorEngine
import com.parser.service.MonitorForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class FeedFilter(
    val profileId: String? = null,
    val scope: LocationScope? = null,
    val onlyFavorites: Boolean = false,
    val onlyDeals: Boolean = false,
    val sort: FeedSort = FeedSort.NEWEST
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val engine = MonitorEngine.getInstance(app)
    val config = engine.configManager.configFlow
    val monitorStatus = engine.status

    private val _filter = MutableStateFlow(FeedFilter())
    val filter: StateFlow<FeedFilter> = _filter.asStateFlow()

    private val _listings = MutableStateFlow<List<Listing>>(emptyList())
    val listings: StateFlow<List<Listing>> = _listings.asStateFlow()

    private val _stats = MutableStateFlow<List<ProfileStats>>(emptyList())
    val stats: StateFlow<List<ProfileStats>> = _stats.asStateFlow()

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        refreshAll()
        viewModelScope.launch {
            engine.db.changesFlow.collect { refreshAll() }
        }
        viewModelScope.launch {
            combine(_filter, config) { f, c -> f to c }.collect { refreshAll() }
        }
    }

    fun refreshAll() {
        viewModelScope.launch(Dispatchers.IO) {
            val f = _filter.value
            val cfg = config.value
            val minSc = if (f.onlyDeals) cfg.globalSettings.notifications.minScoreToNotify else null
            _listings.value = engine.db.getListings(
                profileId = f.profileId,
                activeProfileIds = cfg.searchProfiles.map { it.id },
                scope = f.scope,
                onlyFavorites = f.onlyFavorites,
                minScore = minSc,
                sort = f.sort,
                limit = 200
            )
            _stats.value = engine.db.getProfileStats(cfg.searchProfiles, cfg.globalSettings.notifications.minScoreToNotify)
            _logs.value = engine.db.getLogs(150)
        }
    }

    fun updateFilter(transform: (FeedFilter) -> FeedFilter) { _filter.value = transform(_filter.value) }

    fun toggleService() {
        val ctx = getApplication<Application>()
        if (monitorStatus.value.isRunning) MonitorForegroundService.stop(ctx)
        else MonitorForegroundService.start(ctx)
    }

    fun scanNow() {
        val ctx = getApplication<Application>()
        if (monitorStatus.value.isRunning) MonitorForegroundService.scanNow(ctx)
        else viewModelScope.launch(Dispatchers.IO) { engine.runScanCycle() }
    }

    fun toggleFavorite(item: Listing) {
        viewModelScope.launch(Dispatchers.IO) {
            engine.db.setFavorite(item.externalId, item.profileId, !item.isFavorite)
        }
    }

    fun ignoreListing(item: Listing) {
        viewModelScope.launch(Dispatchers.IO) {
            engine.db.setIgnored(item.externalId, true)
            _messages.tryEmit("Скрыто в игнор")
        }
    }

    fun toggleProfile(id: String) {
        engine.configManager.toggleProfile(id)
    }

    fun upsertProfile(p: SearchProfile) {
        engine.configManager.upsertProfile(p).fold(
            onSuccess = { viewModelScope.launch(Dispatchers.IO) { engine.db.deleteProfileListings(p.id, keepFavorites = true) }; _messages.tryEmit("Профиль сохранён. Нажми Скан!") },
            onFailure = { _messages.tryEmit("Ошибка: ${it.message}") }
        )
    }

    fun deleteProfile(id: String) {
        engine.configManager.deleteProfile(id); viewModelScope.launch(Dispatchers.IO) { engine.db.deleteProfileListings(id, keepFavorites = false) }; if (_filter.value.profileId == id) updateFilter { it.copy(profileId = null) }
        _messages.tryEmit("Профиль удалён")
    }

    fun updateGlobal(transform: (GlobalSettings) -> GlobalSettings) {
        engine.configManager.updateGlobal(transform).fold(
            onSuccess = { _messages.tryEmit("Настройки сохранены") },
            onFailure = { _messages.tryEmit("Ошибка: ${it.message}") }
        )
    }

    fun exportConfigJson(): String = engine.configManager.exportJson()

    fun importConfigJson(raw: String) {
        engine.configManager.importJson(raw).fold(
            onSuccess = { _messages.tryEmit("config.json импортирован") },
            onFailure = { _messages.tryEmit("Ошибка JSON: ${it.message}") }
        )
    }

    fun testTelegram() {
        viewModelScope.launch(Dispatchers.IO) {
            val tg = config.value.globalSettings.notifications.telegram
            if (tg.botToken.isBlank() || tg.chatId.isBlank()) {
                _messages.tryEmit("Заполни Bot Token и Chat ID")
                return@launch
            }
            val ok = engine.telegramNotifier.sendRawText(tg.botToken, tg.chatId, "✅ О-Парсер: тест связи успешен!")
            _messages.tryEmit(if (ok) "Telegram тест отправлен!" else "Ошибка отправки в Telegram")
        }
    }

    fun testSystemNotification() {
        viewModelScope.launch(Dispatchers.IO) {
            val p = config.value.searchProfiles.firstOrNull() ?: return@launch
            val sample = Listing(
                externalId = "test_${System.currentTimeMillis()}",
                profileId = p.id, title = "Тестовый выгодный лот (О-Парсер)",
                price = 14900, currency = "UAH", url = "https://www.olx.ua",
                locationText = "Запорожье", locationScope = LocationScope.LOCAL,
                score = 95, medianPrice = 20000, discountPercent = 25
            )
            val ok = engine.systemNotifier.send(ListingAlert(sample, p, true, null, NotificationMode.SYSTEM_TRAY))
            _messages.tryEmit(if (ok) "Тест-уведомление отправлено" else "Нет разрешения на уведомления")
        }
    }

    fun clearLogs() { viewModelScope.launch(Dispatchers.IO) { engine.db.clearLogs() } }
    fun clearOldListings() {
        viewModelScope.launch(Dispatchers.IO) {
            val cnt = engine.db.clearOldListings(30)
            _messages.tryEmit("Удалено старых записей: $cnt")
        }
    }
}
