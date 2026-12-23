package com.parser.notifier

import com.parser.model.ListingAlert

interface Notifier {
    suspend fun send(alert: ListingAlert, silent: Boolean = false): Boolean
    suspend fun sendSummary(alerts: List<ListingAlert>, silent: Boolean = false): Boolean
}
