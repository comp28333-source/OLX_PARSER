package com.parser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parser.model.GlobalSettings
import com.parser.model.NotificationMode
import com.parser.ui.theme.AppColors

@Composable
fun SettingsScreen(
    settings: GlobalSettings,
    onUpdate: ((GlobalSettings) -> GlobalSettings) -> Unit,
    onTestTelegram: () -> Unit,
    onTestSystem: () -> Unit,
    onExportJson: () -> String,
    onImportJson: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var intervalStr by remember(settings.checkIntervalMinutes) { mutableStateOf(settings.checkIntervalMinutes.toString()) }
    var minScoreStr by remember(settings.notifications.minScoreToNotify) { mutableStateOf(settings.notifications.minScoreToNotify.toString()) }
    var tokenStr by remember(settings.notifications.telegram.botToken) { mutableStateOf(settings.notifications.telegram.botToken) }
    var chatStr by remember(settings.notifications.telegram.chatId) { mutableStateOf(settings.notifications.telegram.chatId) }
    var qFrom by remember(settings.notifications.quietHours.from) { mutableStateOf(settings.notifications.quietHours.from) }
    var qTo by remember(settings.notifications.quietHours.to) { mutableStateOf(settings.notifications.quietHours.to) }
    var showImportDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().background(AppColors.Bg).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Режим уведомлений", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NotificationMode.entries.forEach { m ->
                FilterChip(
                    selected = settings.notifications.mode == m,
                    onClick = { onUpdate { it.copy(notifications = it.notifications.copy(mode = m)) } },
                    label = {
                        Text(
                            when (m) {
                                NotificationMode.SYSTEM_TRAY -> "В шторку"
                                NotificationMode.TELEGRAM -> "Telegram"
                                NotificationMode.BOTH -> "Шторка + TG"
                                NotificationMode.NONE -> "Выкл."
                            },
                            fontSize = 12.sp
                        )
                    }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(intervalStr, { intervalStr = it }, label = { Text("Интервал (мин)") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(minScoreStr, { minScoreStr = it }, label = { Text("Мин. рейтинг") }, modifier = Modifier.weight(1f), singleLine = true)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(settings.notifications.quietHours.enabled, { en ->
                onUpdate { it.copy(notifications = it.notifications.copy(quietHours = it.notifications.quietHours.copy(enabled = en))) }
            })
            Text("Тихие часы", color = AppColors.TextPrimary, modifier = Modifier.weight(1f))
            OutlinedTextField(qFrom, { qFrom = it }, label = { Text("С") }, modifier = Modifier.width(84.dp), singleLine = true)
            Spacer(Modifier.width(6.dp))
            OutlinedTextField(qTo, { qTo = it }, label = { Text("До") }, modifier = Modifier.width(84.dp), singleLine = true)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(settings.autoStartOnBoot, { b -> onUpdate { it.copy(autoStartOnBoot = b) } })
            Text("Автозапуск после перезагрузки", color = AppColors.TextPrimary, fontSize = 13.sp)
        }

        HorizontalDivider(color = AppColors.Border)
        Text("Telegram Бот", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(settings.notifications.telegram.enabled, { en ->
                onUpdate { it.copy(notifications = it.notifications.copy(telegram = it.notifications.telegram.copy(enabled = en))) }
            })
            Text("Включить Telegram", color = AppColors.TextPrimary, modifier = Modifier.weight(1f))
            Checkbox(settings.telegramPollingEnabled, { en -> onUpdate { it.copy(telegramPollingEnabled = en) } })
            Text("Команды (/list)", color = AppColors.TextPrimary, fontSize = 12.sp)
        }
        OutlinedTextField(tokenStr, { tokenStr = it }, label = { Text("Bot Token") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(chatStr, { chatStr = it }, label = { Text("Chat ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)

        Button(
            onClick = {
                onUpdate { g ->
                    g.copy(
                        checkIntervalMinutes = intervalStr.toIntOrNull()?.coerceIn(1, 1440) ?: g.checkIntervalMinutes,
                        notifications = g.notifications.copy(
                            minScoreToNotify = minScoreStr.toIntOrNull() ?: g.notifications.minScoreToNotify,
                            quietHours = g.notifications.quietHours.copy(from = qFrom.trim(), to = qTo.trim()),
                            telegram = g.notifications.telegram.copy(botToken = tokenStr.trim(), chatId = chatStr.trim())
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Сохранить настройки") }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onTestSystem, modifier = Modifier.weight(1f)) { Text("Тест шторки", fontSize = 12.sp) }
            OutlinedButton(onClick = onTestTelegram, modifier = Modifier.weight(1f)) { Text("Тест Telegram", fontSize = 12.sp) }
        }

        HorizontalDivider(color = AppColors.Border)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(onExportJson())) }, modifier = Modifier.weight(1f)) {
                Text("Копировать JSON", fontSize = 12.sp)
            }
            OutlinedButton(onClick = { showImportDialog = true }, modifier = Modifier.weight(1f)) {
                Text("Импорт JSON", fontSize = 12.sp)
            }
        }
    }

    if (showImportDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Вставить config.json") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { jsonInput = clipboard.getText()?.text.orEmpty() }) { Text("Вставить из буфера") }
                    OutlinedTextField(jsonInput, { jsonInput = it }, maxLines = 6, label = { Text("JSON") })
                }
            },
            confirmButton = { Button(onClick = { onImportJson(jsonInput); showImportDialog = false }) { Text("Импорт") } },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text("Отмена") } }
        )
    }
}
