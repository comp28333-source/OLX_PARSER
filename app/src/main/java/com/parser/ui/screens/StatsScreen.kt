package com.parser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parser.model.LogEntry
import com.parser.model.ProfileStats
import com.parser.ui.theme.AppColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsScreen(
    stats: List<ProfileStats>,
    logs: List<LogEntry>,
    onClearLogs: () -> Unit,
    onClearOld: () -> Unit
) {
    val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(AppColors.Bg),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Статистика и медианы", color = AppColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onClearOld) { Text("Очистить старые (>30д)", fontSize = 12.sp) }
            }
        }
        items(stats, key = { it.profileId }) { s ->
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(AppColors.Surface).border(1.dp, AppColors.Border, RoundedCornerShape(10.dp)).padding(10.dp)
            ) {
                Text(s.profileName, color = AppColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "Всего: ${s.totalListings} (📍 ${s.localListings} / 🇺🇦 ${s.ukraineListings}) • Выгодных: ${s.dealsCount}",
                    color = AppColors.TextMuted, fontSize = 12.sp
                )
                Text(
                    "Медианная цена: ${s.medianPrice?.let { "$it UAH" } ?: "недостаточно выборки"}",
                    color = AppColors.Secondary, fontSize = 13.sp, fontWeight = FontWeight.Bold
                )
            }
        }
        item {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = AppColors.Border)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Логи парсера (${logs.size})", color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onClearLogs) { Text("Очистить", color = AppColors.Danger, fontSize = 12.sp) }
            }
        }
        items(logs, key = { it.id }) { l ->
            val color = if (l.level == "ERROR") AppColors.Danger else AppColors.TextMuted
            Text(
                "[${fmt.format(Date(l.createdAt))}] ${l.tag}: ${l.message}",
                color = color, fontSize = 11.sp, fontFamily = FontFamily.Monospace
            )
        }
    }
}
