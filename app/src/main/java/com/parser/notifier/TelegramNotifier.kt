package com.parser.notifier

import com.parser.model.GlobalSettings
import com.parser.model.ListingAlert
import com.parser.model.LocationScope
import com.parser.scraper.HttpClientProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class TelegramNotifier(private val settingsProvider: () -> GlobalSettings) : Notifier {

    override suspend fun send(alert: ListingAlert, silent: Boolean): Boolean {
        val tg = settingsProvider().notifications.telegram
        if (!tg.enabled || tg.botToken.isBlank() || tg.chatId.isBlank()) return false

        val l = alert.listing
        val badge = if (l.locationScope == LocationScope.LOCAL) "📍 [ТВОЙ ГОРОД]" else "🇺🇦 [УКРАИНА]"
        val disc = if (l.discountPercent > 0) "\n🔥 ВЫГОДНО: -${l.discountPercent}% от медианы (${l.medianPrice} ${l.currency})" else ""
        val drop = alert.priceChange?.let { "\n📉 Цена снизилась: ${it.oldPrice} -> ${it.newPrice} (-${it.dropPercent}%)" } ?: ""
        val reasons = if (l.matchedReasons.isNotEmpty()) "\n✨ ${l.matchedReasons.take(4).joinToString(", ")}" else ""

        val text = "$badge • ${alert.profile.name}\n\n" +
            "${l.title}\n" +
            "💰 Цена: ${l.price} ${l.currency} | ⭐ Score: ${l.score}$disc$drop\n" +
            "📌 ${l.locationText}$reasons\n\n${l.url}"

        val markup = JsonObject(mapOf(
            "inline_keyboard" to JsonArray(listOf(
                JsonArray(listOf(
                    JsonObject(mapOf("text" to JsonPrimitive("🔗 Открыть"), "url" to JsonPrimitive(l.url))),
                    JsonObject(mapOf("text" to JsonPrimitive("🚫 В игнор"), "callback_data" to JsonPrimitive("ignore:${l.externalId}"))),
                    JsonObject(mapOf("text" to JsonPrimitive("⏰ Отложить"), "callback_data" to JsonPrimitive("snooze:${l.externalId}")))
                ))
            ))
        ))

        if (l.imageUrl.isNotBlank()) {
            val photoPayload = buildJsonObject {
                put("chat_id", JsonPrimitive(tg.chatId))
                put("photo", JsonPrimitive(l.imageUrl))
                put("caption", JsonPrimitive(text.take(1000)))
                put("disable_notification", JsonPrimitive(silent))
                put("reply_markup", markup)
            }
            if (postJson(tg.botToken, "sendPhoto", photoPayload.toString())) return true
        }
        val msgPayload = buildJsonObject {
            put("chat_id", JsonPrimitive(tg.chatId))
            put("text", JsonPrimitive(text))
            put("disable_notification", JsonPrimitive(silent))
            put("reply_markup", markup)
        }
        return postJson(tg.botToken, "sendMessage", msgPayload.toString())
    }

    override suspend fun sendSummary(alerts: List<ListingAlert>, silent: Boolean): Boolean {
        val tg = settingsProvider().notifications.telegram
        if (!tg.enabled || tg.botToken.isBlank() || tg.chatId.isBlank() || alerts.isEmpty()) return false
        val body = alerts.take(8).joinToString("\n\n") { a ->
            val b = if (a.listing.locationScope == LocationScope.LOCAL) "📍 [ГОРОД]" else "🇺🇦 [UA]"
            "$b ${a.listing.price} ${a.listing.currency} (⭐${a.listing.score}) — ${a.listing.title}\n${a.listing.url}"
        }
        return sendRawText(tg.botToken, tg.chatId, "📦 Сводка новых лотов (${alerts.size}):\n\n$body", silent)
    }

    suspend fun sendRawText(token: String, chatId: String, text: String, silent: Boolean = false): Boolean {
        val payload = buildJsonObject {
            put("chat_id", JsonPrimitive(chatId))
            put("text", JsonPrimitive(text))
            put("disable_notification", JsonPrimitive(silent))
        }
        return postJson(token, "sendMessage", payload.toString())
    }

    private suspend fun postJson(token: String, method: String, jsonBody: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/$method")
                .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            HttpClientProvider.getRawClient().newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }
}
