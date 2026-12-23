package com.parser.telegram

import com.parser.config.ConfigManager
import com.parser.model.LocationConfig
import com.parser.model.NotificationMode
import com.parser.model.SearchProfile
import com.parser.notifier.TelegramNotifier
import com.parser.scraper.HttpClientProvider
import com.parser.storage.DatabaseHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

class TelegramBotController(
    private val configManager: ConfigManager,
    private val db: DatabaseHelper,
    private val telegramNotifier: TelegramNotifier,
    private val lastScanTimeProvider: () -> Long?
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var offset = 0L

    suspend fun runPollingLoop() {
        while (coroutineContext.isActive) {
            val g = configManager.current.globalSettings
            val tg = g.notifications.telegram
            if (!g.telegramPollingEnabled || !tg.enabled || tg.botToken.isBlank() || tg.chatId.isBlank()) {
                delay(5000)
                continue
            }
            val body = fetchUpdates(tg.botToken, offset)
            if (body != null) {
                processUpdates(tg.botToken, tg.chatId, body)
            } else {
                delay(3000)
            }
        }
    }

    private suspend fun fetchUpdates(token: String, off: Long): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/getUpdates?offset=$off&timeout=20")
                .build()
            HttpClientProvider.getRawClient().newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private suspend fun processUpdates(token: String, allowedChatId: String, raw: String) {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        val results = root["result"]?.jsonArray ?: return
        for (item in results) {
            val upd = item.jsonObject
            val uid = upd["update_id"]?.jsonPrimitive?.content?.toLongOrNull() ?: continue
            if (uid >= offset) offset = uid + 1

            upd["callback_query"]?.jsonObject?.let { cb ->
                val data = cb["data"]?.jsonPrimitive?.content.orEmpty()
                val cbId = cb["id"]?.jsonPrimitive?.content.orEmpty()
                val msgChat = cb["message"]?.jsonObject?.get("chat")?.jsonObject?.get("id")?.jsonPrimitive?.content
                if (msgChat == allowedChatId) handleCallback(token, cbId, msgChat, data)
            }

            upd["message"]?.jsonObject?.let { msg ->
                val chatId = msg["chat"]?.jsonObject?.get("id")?.jsonPrimitive?.content ?: return@let
                val text = msg["text"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (chatId == allowedChatId && text.startsWith("/")) {
                    val reply = handleCommand(text)
                    telegramNotifier.sendRawText(token, chatId, reply)
                }
            }
        }
    }

    private suspend fun handleCallback(token: String, cbId: String, chatId: String, data: String) {
        val parts = data.split(":", limit = 2)
        if (parts.size == 2) {
            when (parts[0]) {
                "ignore" -> {
                    db.setIgnored(parts[1], true)
                    telegramNotifier.sendRawText(token, chatId, "🚫 Лот ${parts[1]} добавлен в игнор.")
                }
                "snooze" -> telegramNotifier.sendRawText(token, chatId, "⏰ Напоминание отложено для ${parts[1]}.")
            }
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("https://api.telegram.org/bot$token/answerCallbackQuery?callback_query_id=$cbId").build()
                HttpClientProvider.getRawClient().newCall(req).execute().close()
            }
        }
    }

    private fun handleCommand(cmd: String): String {
        val parts = cmd.split(" ", limit = 2)
        val action = parts[0].lowercase()
        val arg = parts.getOrNull(1)?.trim().orEmpty()

        return when (action) {
            "/list" -> {
                val list = configManager.current.searchProfiles
                if (list.isEmpty()) "Профилей пока нет." else list.joinToString("\n") { p ->
                    val st = if (p.enabled) "✅" else "⏸"
                    "$st ${p.id} — ${p.name} (${p.minPrice}..${p.maxPrice} ${p.currency}, ${p.location.preferredCitySlug})"
                }
            }
            "/toggle" -> {
                if (arg.isBlank()) "Использование: /toggle <id>"
                else configManager.toggleProfile(arg).fold(
                    onSuccess = { enabled -> "Профиль $arg теперь ${if (enabled) "ВКЛ ✅" else "ВЫКЛ ⏸"}" },
                    onFailure = { "Ошибка: ${it.message}" }
                )
            }
            "/notify" -> {
                val mode = runCatching { NotificationMode.valueOf(arg.uppercase()) }.getOrNull()
                if (mode == null) "Режимы: SYSTEM_TRAY, TELEGRAM, BOTH, NONE"
                else {
                    configManager.setNotificationMode(mode)
                    "Режим уведомлений изменён на $mode"
                }
            }
            "/reload" -> configManager.reload().fold(
                onSuccess = { "Конфиг перезагружен (${it.searchProfiles.size} профилей)" },
                onFailure = { "Ошибка конфига: ${it.message}" }
            )
            "/add" -> {
                val seg = arg.split("|").map { it.trim() }
                if (seg.size < 5) "Формат: /add <название> | <запрос> | <мин> | <макс> | <город>"
                else {
                    val minP = seg[2].toIntOrNull() ?: 0
                    val maxP = seg[3].toIntOrNull() ?: 100000
                    val id = "tg_${System.currentTimeMillis() % 100000}"
                    val profile = SearchProfile(
                        id = id, name = seg[0], query = seg[1],
                        minPrice = minP, maxPrice = maxP,
                        location = LocationConfig(preferredCitySlug = seg[4])
                    )
                    configManager.upsertProfile(profile).fold(
                        onSuccess = { "Создан профиль $id: ${seg[0]}" },
                        onFailure = { "Ошибка: ${it.message}" }
                    )
                }
            }
            "/stats" -> {
                val cfg = configManager.current
                val stats = db.getProfileStats(cfg.searchProfiles, cfg.globalSettings.notifications.minScoreToNotify)
                val ts = lastScanTimeProvider()?.let {
                    SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()).format(Date(it))
                } ?: "ещё не запускался"
                val lines = stats.joinToString("\n") { s ->
                    "• ${s.profileName}: ${s.totalListings} (📍${s.localListings} / 🇺🇦${s.ukraineListings}), медиана: ${s.medianPrice ?: "н/д"}"
                }
                "📊 Последний скан: $ts\n$lines"
            }
            else -> "Команды:\n/list\n/add <назв>|<запрос>|<мин>|<макс>|<город>\n/toggle <id>\n/notify <mode>\n/reload\n/stats"
        }
    }
}
