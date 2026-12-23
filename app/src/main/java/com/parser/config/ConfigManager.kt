package com.parser.config

import android.content.Context
import com.parser.model.AppConfig
import com.parser.model.GlobalSettings
import com.parser.model.LocationConfig
import com.parser.model.MarketBaselineConfig
import com.parser.model.NotificationMode
import com.parser.model.NotificationSettings
import com.parser.model.QuietHours
import com.parser.model.SearchProfile
import com.parser.model.SystemNotificationSettings
import com.parser.model.TelegramSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ConfigManager private constructor(context: Context) {

    private val configFile = File(context.applicationContext.filesDir, "config.json")
    private val lock = Any()

    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val _configFlow = MutableStateFlow(loadOrCreateInternal())
    val configFlow: StateFlow<AppConfig> = _configFlow.asStateFlow()

    val current: AppConfig
        get() = _configFlow.value

    private fun loadOrCreateInternal(): AppConfig {
        synchronized(lock) {
            if (!configFile.exists()) {
                val def = defaultConfig()
                writeInternal(def)
                return def
            }
            return try {
                val raw = configFile.readText(Charsets.UTF_8)
                val parsed = json.decodeFromString<AppConfig>(raw)
                validate(parsed)
                parsed
            } catch (_: Exception) {
                val def = defaultConfig()
                writeInternal(def)
                def
            }
        }
    }

    fun reload(): Result<AppConfig> = runCatching {
        synchronized(lock) {
            if (!configFile.exists()) {
                val def = defaultConfig()
                writeInternal(def)
                _configFlow.value = def
                return@runCatching def
            }
            val raw = configFile.readText(Charsets.UTF_8)
            val parsed = json.decodeFromString<AppConfig>(raw)
            validate(parsed)
            _configFlow.value = parsed
            parsed
        }
    }

    fun saveConfig(config: AppConfig): Result<AppConfig> = runCatching {
        synchronized(lock) {
            validate(config)
            writeInternal(config)
            _configFlow.value = config
            config
        }
    }

    fun exportJson(): String = json.encodeToString(_configFlow.value)

    fun importJson(rawJson: String): Result<AppConfig> = runCatching {
        val parsed = json.decodeFromString<AppConfig>(rawJson)
        validate(parsed)
        synchronized(lock) {
            writeInternal(parsed)
            _configFlow.value = parsed
        }
        parsed
    }

    fun updateGlobal(transform: (GlobalSettings) -> GlobalSettings): Result<AppConfig> {
        val cur = current
        return saveConfig(cur.copy(globalSettings = transform(cur.globalSettings)))
    }

    fun setNotificationMode(mode: NotificationMode): Result<AppConfig> {
        return updateGlobal { g ->
            g.copy(notifications = g.notifications.copy(mode = mode))
        }
    }

    fun upsertProfile(profile: SearchProfile): Result<AppConfig> {
        val cur = current
        val idx = cur.searchProfiles.indexOfFirst { it.id == profile.id }
        val updated = if (idx >= 0) {
            cur.searchProfiles.toMutableList().apply { set(idx, profile) }
        } else {
            cur.searchProfiles + profile
        }
        return saveConfig(cur.copy(searchProfiles = updated))
    }

    fun deleteProfile(profileId: String): Result<AppConfig> {
        val cur = current
        return saveConfig(cur.copy(searchProfiles = cur.searchProfiles.filterNot { it.id == profileId }))
    }

    fun toggleProfile(profileId: String): Result<Boolean> = runCatching {
        val cur = current
        val target = cur.searchProfiles.firstOrNull { it.id == profileId }
            ?: error("Профиль '$profileId' не найден")
        val newState = !target.enabled
        upsertProfile(target.copy(enabled = newState)).getOrThrow()
        newState
    }

    private fun writeInternal(config: AppConfig) {
        val tmp = File(configFile.parentFile, "config.json.tmp")
        tmp.writeText(json.encodeToString(config), Charsets.UTF_8)
        if (!tmp.renameTo(configFile)) {
            configFile.writeText(json.encodeToString(config), Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun validate(config: AppConfig) {
        require(config.globalSettings.checkIntervalMinutes in 1..1440) {
            "Интервал проверки должен быть от 1 до 1440 минут"
        }
        require(config.globalSettings.requestDelayMinMs <= config.globalSettings.requestDelayMaxMs) {
            "requestDelayMinMs не может быть больше requestDelayMaxMs"
        }
        val timeRegex = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
        require(timeRegex.matches(config.globalSettings.notifications.quietHours.from)) {
            "Неверный формат quietHours.from (нужно HH:mm)"
        }
        require(timeRegex.matches(config.globalSettings.notifications.quietHours.to)) {
            "Неверный формат quietHours.to (нужно HH:mm)"
        }
        config.searchProfiles.forEach { p ->
            require(p.id.isNotBlank()) { "id профиля не может быть пустым" }
            require(p.query.isNotBlank()) { "query профиля '${p.id}' не может быть пустым" }
            require(p.minPrice <= p.maxPrice) { "minPrice > maxPrice в профиле '${p.id}'" }
            p.customRegexFilters.forEach { rx -> Regex(rx) }
        }
    }

    companion object {
        @Volatile
        private var instance: ConfigManager? = null

        fun getInstance(context: Context): ConfigManager {
            return instance ?: synchronized(this) {
                instance ?: ConfigManager(context).also { instance = it }
            }
        }

        fun defaultConfig(): AppConfig = AppConfig(
            globalSettings = GlobalSettings(
                checkIntervalMinutes = 10,
                requestDelayMinMs = 2500,
                requestDelayMaxMs = 6000,
                maxRetries = 3,
                notifications = NotificationSettings(
                    mode = NotificationMode.BOTH,
                    groupSimilar = true,
                    minScoreToNotify = 60,
                    quietHours = QuietHours(enabled = true, from = "23:00", to = "08:00"),
                    telegram = TelegramSettings(enabled = false, botToken = "", chatId = ""),
                    systemNotification = SystemNotificationSettings(
                        enabled = true,
                        showImage = true,
                        playSound = true,
                        clickAction = "OPEN_URL"
                    )
                )
            ),
            searchProfiles = listOf(
                SearchProfile(
                    id = "gaming_laptop",
                    name = "Мощный ноутбук по дешёвке",
                    enabled = true,
                    site = "OLX_UA",
                    query = "ноутбук rtx",
                    categoryPath = null,
                    location = LocationConfig(
                        preferredCitySlug = "zaporizhzhia",
                        searchRadiusKm = 30,
                        localCityScoreBonus = 25,
                        fallbackToAllUkraine = true,
                        minScoreForUkraine = 75
                    ),
                    minPrice = 8000,
                    maxPrice = 28000,
                    currency = "UAH",
                    maxPagesLocal = 2,
                    maxPagesAllUkraine = 2,
                    mustContainAny = listOf("rtx", "gtx 1660", "rx 6600"),
                    mustContainAll = emptyList(),
                    hardStopKeywords = listOf(
                        "коробка", "неробочий", "на запчастини", "артефакти", "під ремонт",
                        "гріється", "без матриці", "скол", "пароль", "bios", "запчасти", "сломан"
                    ),
                    boostKeywords = mapOf(
                        "rtx 4060" to 50,
                        "rtx 3070" to 45,
                        "rtx 3060" to 35,
                        "32gb" to 20,
                        "16gb" to 10,
                        "ryzen 7" to 20,
                        "i7" to 15,
                        "oled" to 20,
                        "терміново" to 15,
                        "ідеал" to 10,
                        "гарантія" to 15
                    ),
                    penaltyKeywords = mapOf(
                        "немає зарядки" to -20,
                        "слабка батарея" to -15,
                        "подряпини" to -10,
                        "торг" to 0
                    ),
                    marketBaseline = MarketBaselineConfig(
                        enabled = true,
                        minSamples = 15,
                        discountBonusPercent = 20,
                        discountBonusPoints = 50
                    ),
                    excludeSellers = emptyList(),
                    onlyPrivateSellers = false,
                    notifyOnPriceDropPercent = 5,
                    notificationModeOverride = null,
                    customRegexFilters = emptyList()
                )
            )
        )
    }
}
