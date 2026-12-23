package com.parser.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.parser.model.CityCatalog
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
                val cityTitle = CityCatalog.displayName(p.location.preferredCitySlug)
                val radiusTxt = if (p.location.searchRadiusKm > 0 && p.location.preferredCitySlug.isNotBlank()) " (+${p.location.searchRadiusKm} км)" else ""
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(AppColors.Surface).border(1.dp, AppColors.Border, RoundedCornerShape(12.dp)).padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, color = AppColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("Ищем: «${p.query}» • ${p.minPrice}–${p.maxPrice} грн", color = AppColors.TextMuted, fontSize = 12.sp)
                            Text("📍 $cityTitle$radiusTxt" + if (p.location.fallbackToAllUkraine) " + вся Украина" else "", color = AppColors.Primary, fontSize = 12.sp)
                        }
                        Switch(checked = p.enabled, onCheckedChange = { onToggle(p.id) })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { editing = p }) {
                            Icon(Icons.Default.Edit, null, tint = AppColors.Primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Настроить", color = AppColors.Primary, fontSize = 12.sp)
                        }
                        TextButton(onClick = { onDelete(p.id) }) {
                            Icon(Icons.Default.Delete, null, tint = AppColors.Danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Удалить", color = AppColors.Danger, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = {
                editing = SearchProfile(
                    id = "prof_${System.currentTimeMillis() % 100000}",
                    name = "", query = "", minPrice = 0, maxPrice = 50000,
                    location = LocationConfig(preferredCitySlug = "chernigov", searchRadiusKm = 30)
                )
            },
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
    var query by remember { mutableStateOf(initial.query) }
    var name by remember { mutableStateOf(initial.name) }
    var citySlug by remember { mutableStateOf(initial.location.preferredCitySlug) }
    var manualCity by remember { mutableStateOf(CityCatalog.cities.none { it.slug == initial.location.preferredCitySlug }) }
    var cityMenuOpen by remember { mutableStateOf(false) }
    var radiusKm by remember { mutableIntStateOf(initial.location.searchRadiusKm) }
    var minP by remember { mutableStateOf(initial.minPrice.toString()) }
    var maxP by remember { mutableStateOf(initial.maxPrice.toString()) }
    var fallbackUa by remember { mutableStateOf(initial.location.fallbackToAllUkraine) }
    var onlyPrivate by remember { mutableStateOf(initial.onlyPrivateSellers) }
    var titleOnly by remember { mutableStateOf(initial.titleMustContainQuery) }
    var showAdvanced by remember { mutableStateOf(false) }
    var stops by remember { mutableStateOf(initial.hardStopKeywords.joinToString(", ")) }
    var mustAny by remember { mutableStateOf(initial.mustContainAny.joinToString(", ")) }
    var boosts by remember { mutableStateOf(initial.boostKeywords.entries.joinToString(", ") { "${it.key}:${it.value}" }) }
    var uaMinScore by remember { mutableStateOf(initial.location.minScoreForUkraine.toString()) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier.fillMaxWidth(0.94f).clip(RoundedCornerShape(16.dp))
                .background(AppColors.Surface).border(1.dp, AppColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (initial.query.isBlank()) "Новый поиск" else "Настройка поиска", color = AppColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(query, { query = it }, label = { Text("Что ищем? (например: велосипед, ноутбук)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(name, { name = it }, label = { Text("Название (необязательно)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)

            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = if (manualCity) "Свой вариант ($citySlug)" else CityCatalog.displayName(citySlug),
                    onValueChange = {}, readOnly = true,
                    label = { Text("Город или область") },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
                    modifier = Modifier.fillMaxWidth()
                )
                Box(modifier = Modifier.matchParentSize().clickable { cityMenuOpen = true })
                DropdownMenu(expanded = cityMenuOpen, onDismissRequest = { cityMenuOpen = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                    CityCatalog.cities.forEach { opt ->
                        DropdownMenuItem(text = { Text(opt.name) }, onClick = {
                            citySlug = opt.slug; manualCity = false; cityMenuOpen = false
                        })
                    }
                    DropdownMenuItem(text = { Text("✏️ Ввести код города вручную...") }, onClick = {
                        manualCity = true; cityMenuOpen = false
                    })
                }
            }
            if (manualCity) {
                OutlinedTextField(citySlug, { citySlug = it }, label = { Text("Код города из ссылки OLX (напр. nezhin)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }

            if (citySlug.isNotBlank() && !citySlug.endsWith("-oblast")) {
                Text("Радиус вокруг города:", color = AppColors.TextMuted, fontSize = 12.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Только город", 15 to "+15 км", 30 to "+30 км", 50 to "+50 км", 100 to "+100 км").forEach { (km, lbl) ->
                        FilterChip(selected = radiusKm == km, onClick = { radiusKm = km }, label = { Text(lbl, fontSize = 12.sp) })
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(minP, { minP = it }, label = { Text("Цена от (грн)") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(maxP, { maxP = it }, label = { Text("Цена до (грн)") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { fallbackUa = !fallbackUa }) {
                Checkbox(fallbackUa, { fallbackUa = it })
                Text("Искать также по всей Украине (выгодные)", color = AppColors.TextPrimary, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onlyPrivate = !onlyPrivate }) {
                Checkbox(onlyPrivate, { onlyPrivate = it })
                Text("Только от частных лиц (без магазинов)", color = AppColors.TextPrimary, fontSize = 13.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { titleOnly = !titleOnly }) {
                Checkbox(titleOnly, { titleOnly = it })
                Text("Искать слово строго в названии", color = AppColors.TextPrimary, fontSize = 13.sp)
            }

            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(if (showAdvanced) "▲ Скрыть настройки Профи" else "⚙️ Режим Профи (стоп-слова, бонусы, рейтинг)", color = AppColors.Primary, fontSize = 13.sp)
            }
            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(stops, { stops = it }, label = { Text("Исключать слова (мусор через запятую)") }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = {
                        val junk = "коробка, нерабочий, на запчасти, под ремонт, сломан, скол, без матрицы"
                        stops = if (stops.isBlank()) junk else "$stops, $junk"
                    }) { Text("+ Добавить типовой мусор (запчасти, нерабочий...)", fontSize = 12.sp) }
                    OutlinedTextField(mustAny, { mustAny = it }, label = { Text("Обязательно одно из слов (через запятую)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(boosts, { boosts = it }, label = { Text("Бонус-слова (слово:баллы, напр. срочно:20)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(uaMinScore, { uaMinScore = it }, label = { Text("Мин. рейтинг для всей Украины") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Отмена") }
                Spacer(Modifier.width(8.dp))
                Button(
                    enabled = query.isNotBlank(),
                    onClick = {
                        val boostMap = boosts.split(",").mapNotNull { part ->
                            val kv = part.split(":")
                            if (kv.size == 2) kv[0].trim() to (kv[1].trim().toIntOrNull() ?: 10) else null
                        }.filter { it.first.isNotEmpty() }.toMap()
                        val finalCity = citySlug.trim()
                        onSave(
                            initial.copy(
                                name = name.trim().ifBlank { query.trim().replaceFirstChar { it.uppercase() } },
                                query = query.trim(),
                                minPrice = minP.toIntOrNull() ?: 0,
                                maxPrice = maxP.toIntOrNull() ?: 500000,
                                onlyPrivateSellers = onlyPrivate,
                                titleMustContainQuery = titleOnly,
                                location = initial.location.copy(
                                    preferredCitySlug = finalCity,
                                    searchRadiusKm = if (finalCity.isBlank() || finalCity.endsWith("-oblast")) 0 else radiusKm,
                                    fallbackToAllUkraine = fallbackUa,
                                    minScoreForUkraine = uaMinScore.toIntOrNull() ?: 50
                                ),
                                mustContainAny = mustAny.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                hardStopKeywords = stops.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                                boostKeywords = boostMap
                            )
                        )
                    }
                ) { Text("Сохранить") }
            }
        }
    }
}
