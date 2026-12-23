package com.parser.notifier

import com.parser.model.GlobalSettings
import com.parser.model.ListingAlert
import com.parser.model.NotificationMode
import java.time.LocalTime

class CompositeNotifier(
    private val systemNotifier: SystemNotifier,
    private val telegramNotifier: TelegramNotifier,
    private val settingsProvider: () -> GlobalSettings
) {

    fun isQuietNow(settings: GlobalSettings): Boolean {
        val q = settings.notifications.quietHours
        if (!q.enabled) return false
        return runCatching {
            val now = LocalTime.now()
            val from = LocalTime.parse(q.from)
            val to = LocalTime.parse(q.to)
            if (from <= to) now >= from && now < to else now >= from || now < to
        }.getOrDefault(false)
    }

    suspend fun dispatchBatch(alerts: List<ListingAlert>): List<ListingAlert> {
        if (alerts.isEmpty()) return emptyList()
        val settings = settingsProvider()
        val silent = isQuietNow(settings)
        val group = settings.notifications.groupSimilar
        val sentAlerts = mutableListOf<ListingAlert>()

        val byMode = alerts.groupBy { it.effectiveMode }
        for ((mode, items) in byMode) {
            if (mode == NotificationMode.NONE) continue
            val useSys = mode == NotificationMode.SYSTEM_TRAY || mode == NotificationMode.BOTH
            val useTg = mode == NotificationMode.TELEGRAM || mode == NotificationMode.BOTH

            if (group && items.size > 2) {
                var ok = false
                if (useSys) ok = systemNotifier.sendSummary(items, silent) || ok
                if (useTg) ok = telegramNotifier.sendSummary(items, silent) || ok
                if (ok) sentAlerts.addAll(items)
            } else {
                for (alert in items) {
                    var ok = false
                    if (useSys) ok = systemNotifier.send(alert, silent) || ok
                    if (useTg) ok = telegramNotifier.send(alert, silent) || ok
                    if (ok) sentAlerts.add(alert)
                }
            }
        }
        return sentAlerts
    }
}
