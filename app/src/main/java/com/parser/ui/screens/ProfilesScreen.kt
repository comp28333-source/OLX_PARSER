package com.parser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parser.model.LocationConfig
import com.parser.model.SearchProfile
import com.parser.ui.theme.AppColors

@Composable
fun ProfilesScreen(
    profiles: List<SearchProfile>,
    onToggle: (String) -> Unit,
    onSave: (SearchProfile) -> Unit,
    onDelete: (String) -> Unit
) {
    var editing by remember { mutableStateOf<SearchProfile?>(null) }

    Box(modifier = Modifier.fillMaxSize().background(AppColors.Bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 80.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(profiles, key = { it.id }) { p ->
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(AppColors.Surface).border(1.dp, AppColors.Border, RoundedCornerShape(12.dp)).padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("Запрос: «${p.query}» • ${p.minPrice}..${p.maxPrice} ${p.currency}", color = AppColors.TextMuted, fontSize = 12.sp)
                            Text("📍 ${p.location.preferredCitySlug} (+${p.location.localCityScoreBonus}) | 🇺🇦 minScore=${p.location.minScoreForUkraine}", color = AppColors.Primary, fontSize = 11.sp)
                        }
                        Switch(checked = p.enabled, onCheckedChange = { onToggle(p.id) })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = { editing = p }) { Icon(Icons.Default.Edit, "Изменить", tint = AppColors.Primary) }
                        IconButton(onClick = { onDelete(p.id) }) { Icon(Icons.Default.Delete, "Удалить", tint = AppColors.Danger) }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editing = SearchProfile(id = "prof_${System.currentTimeMillis() % 100000}", name = "Новый профиль", query = "") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = AppColors.Primary
        ) { Icon(Icons.Default.Add, "Добавить", tint = AppColors.Bg) }
    }

    editing?.let { prof ->
        ProfileEditDialog(prof, onDismiss = { editing = null }, onSave = { onSave(it); editing = null })
    }
}

@Composable
private fun ProfileEditDialog(initial: SearchProfile, onDismiss: () -> Unit, onSave: (SearchProfile) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var query by remember { mutableStateOf(initial.query) }
    var city by remember { mutableStateOf(initial.location.preferredCitySlug) }
    var minP by remember { mutableStateOf(initial.minPrice.toString()) }
    var maxP by remember { mutableStateOf(initial.maxPrice.toString()) }
    var uaMinScore by remember { mutableStateOf(initial.location.minScoreForUkraine.toString()) }
    var fallbackUa by remember { mutableStateOf(initial.location.fallbackToAllUkraine) }
    var mustAny by remember { mutableStateOf(initial.mustContainAny.joinToString(", ")) }
    var stops by remember { mutableStateOf(initial.hardStopKeywords.joinToString(", ")) }
    var boosts by remember { mutableStateOf(initial.boostKeywords.entries.joinToString(", ") { "${it.key}:${it.value}" }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Профиль поиска") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(query, { query = it }, label = { Text("Запрос (OLX)") }, singleLine = true)
                OutlinedTextField(city, { city = it }, label = { Text("Город (slug, напр. zaporizhzhia)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(minP, { minP = it }, label = { Text("От") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(maxP, { maxP = it }, label = { Text("До") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(uaMinScore, { uaMinScore = it }, label = { Text("Порог Score для Украины") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(fallbackUa, { fallbackUa = it })
                    Text("Искать по всей Украине", fontSize = 13.sp)
                }
                OutlinedTextField(mustAny, { mustAny = it }, label = { Text("Обязательно любое (через запятую)") })
                OutlinedTextField(stops, { stops = it }, label = { Text("Стоп-слова (через запятую)") })
                OutlinedTextField(boosts, { boosts = it }, label = { Text("Буст (слово:баллы, через запятую)") })
            }
        },
        confirmButton = {
            Button(onClick = {
                val boostMap = boosts.split(",").mapNotNull { part ->
                    val kv = part.split(":")
                    if (kv.size == 2) kv[0].trim() to (kv[1].trim().toIntOrNull() ?: 10) else null
                }.filter { it.first.isNotEmpty() }.toMap()
                onSave(
                    initial.copy(
                        name = name.ifBlank { query }, query = query.trim(),
                        minPrice = minP.toIntOrNull() ?: 0, maxPrice = maxP.toIntOrNull() ?: 500000,
                        location = initial.location.copy(
                            preferredCitySlug = city.trim(),
                            fallbackToAllUkraine = fallbackUa,
                            minScoreForUkraine = uaMinScore.toIntOrNull() ?: 75
                        ),
                        mustContainAny = mustAny.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                        hardStopKeywords = stops.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                        boostKeywords = boostMap
                    )
                )
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
