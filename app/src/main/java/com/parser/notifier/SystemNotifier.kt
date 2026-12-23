package com.parser.notifier

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.parser.R
import com.parser.model.GlobalSettings
import com.parser.model.ListingAlert
import com.parser.model.LocationScope
import com.parser.scraper.HttpClientProvider
import com.parser.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

class SystemNotifier(
    private val context: Context,
    private val settingsProvider: () -> GlobalSettings
) : Notifier {

    init { createChannels() }

    private fun createChannels() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val high = NotificationChannel(CH_HIGH, "Выгодные объявления", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Уведомления о новых выгодных лотах и снижении цен"
        }
        val silent = NotificationChannel(CH_SILENT, "Тихие объявления", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Уведомления в тихие часы или без звука"
            setSound(null, null)
        }
        nm.createNotificationChannel(high)
        nm.createNotificationChannel(silent)
    }

    private fun hasPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    override suspend fun send(alert: ListingAlert, silent: Boolean): Boolean {
        if (!hasPermission()) return false
        val sysCfg = settingsProvider().notifications.systemNotification
        if (!sysCfg.enabled) return false

        val l = alert.listing
        val badge = if (l.locationScope == LocationScope.LOCAL) "[ТВОЙ ГОРОД]" else "[УКРАИНА]"
        val disc = if (l.discountPercent > 0) " • -${l.discountPercent}% от рынка" else ""
        val drop = alert.priceChange?.let { " • Снижение -${it.dropPercent}%" } ?: ""
        val title = "$badge ${l.price} ${l.currency}$disc$drop"
        val body = "${l.title}\nScore: ${l.score} • ${l.locationText}"

        val intent = if (sysCfg.clickAction == "OPEN_APP") {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra("open_url", l.url)
                putExtra("open_title", l.title)
            }
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(l.url))
        }
        val pi = PendingIntent.getActivity(
            context, l.externalId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channel = if (silent || !sysCfg.playSound) CH_SILENT else CH_HIGH
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_logo)
            .setContentTitle(title)
            .setContentText(l.title)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(if (l.locationScope == LocationScope.LOCAL) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)

        val bmp = if (sysCfg.showImage && l.imageUrl.isNotBlank()) loadBitmap(l.imageUrl) else null
        if (bmp != null) {
            builder.setLargeIcon(bmp)
            builder.setStyle(NotificationCompat.BigPictureStyle().bigPicture(bmp).setSummaryText(body))
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }
        NotificationManagerCompat.from(context).notify(l.externalId.hashCode(), builder.build())
        return true
    }

    override suspend fun sendSummary(alerts: List<ListingAlert>, silent: Boolean): Boolean {
        if (!hasPermission() || alerts.isEmpty()) return false
        val sysCfg = settingsProvider().notifications.systemNotification
        if (!sysCfg.enabled) return false

        val lines = alerts.take(5).joinToString("\n") { a ->
            val b = if (a.listing.locationScope == LocationScope.LOCAL) "[ГОРОД]" else "[UA]"
            "$b ${a.listing.price} ${a.listing.currency} — ${a.listing.title}"
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(context, 9001, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val channel = if (silent || !sysCfg.playSound) CH_SILENT else CH_HIGH
        val notif = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_logo)
            .setContentTitle("Найдено выгодных лотов: ${alerts.size}")
            .setContentText(alerts.first().listing.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(9001, notif)
        return true
    }

    private suspend fun loadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).build()
            HttpClientProvider.getRawClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                resp.body?.byteStream()?.use { BitmapFactory.decodeStream(it) }
            }
        }.getOrNull()
    }

    companion object {
        const val CH_HIGH = "olx_deals_high"
        const val CH_SILENT = "olx_deals_silent"
    }
}
