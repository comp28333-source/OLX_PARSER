package com.parser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.parser.model.*
import com.parser.ui.FeedFilter
import com.parser.ui.theme.AppColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FeedScreen(
    listings: List<Listing>,
    profiles: List<SearchProfile>,
    filter: FeedFilter,
    status: MonitorStatus,
    onUpdateFilter: ((FeedFilter) -> FeedFilter) -> Unit,
    onToggleService: () -> Unit,
    onScanNow: () -> Unit,
    onOpenListing: (Listing) -> Unit,
    onToggleFav: (Listing) -> Unit,
    onIgnore: (Listing) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(AppColors.Bg)) {
        StatusCard(status, onToggleService, onScanNow)
        FilterBar(profiles, filter, onUpdateFilter)

        if (listings.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Лентов пока нет.\nНажми «Скан» или включи фоновый мониторинг.",
                    color = AppColors.TextMuted, fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(listings, key = { "${it.profileId}_${it.externalId}" }) { item ->
                    ListingCard(item, onOpenListing, onToggleFav, onIgnore)
                }
            }
        }
    }
}

@Composable
private fun StatusCard(status: MonitorStatus, onToggleService: () -> Unit, onScanNow: () -> Unit) {
    val lastTxt = status.lastScanAt?.let {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
    } ?: "—"
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp)).background(AppColors.Surface)
            .border(1.dp, AppColors.Border, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(9.dp).clip(RoundedCornerShape(50))
                        .background(if (status.isRunning) AppColors.Secondary else AppColors.TextMuted)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (status.isScanningNow) status.currentStage
                    else if (status.isRunning) "Монитор ВКЛ • Скан: $lastTxt"
                    else "Монитор ВЫКЛ • Скан: $lastTxt",
                    color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (status.isScanningNow) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp), color = AppColors.Primary)
            }
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(onClick = onScanNow, enabled = !status.isScanningNow, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Text("Скан", fontSize = 12.sp)
        }
        Spacer(Modifier.width(6.dp))
        Button(
            onClick = onToggleService,
            colors = ButtonDefaults.buttonColors(containerColor = if (status.isRunning) AppColors.Danger else AppColors.Secondary),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(if (status.isRunning) "Стоп" else "Старт", fontSize = 12.sp, color = Color.White)
        }
    }
}

@Composable
private fun FilterBar(
    profiles: List<SearchProfile>,
    filter: FeedFilter,
    onUpdateFilter: ((FeedFilter) -> FeedFilter) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChip(
            selected = filter.onlyDeals,
            onClick = { onUpdateFilter { it.copy(onlyDeals = !it.onlyDeals) } },
            label = { Text("🔥 Топ-выгодные", fontSize = 12.sp) }
        )
        FilterChip(
            selected = filter.scope == LocationScope.LOCAL,
            onClick = { onUpdateFilter { it.copy(scope = if (it.scope == LocationScope.LOCAL) null else LocationScope.LOCAL) } },
            label = { Text("📍 Город", fontSize = 12.sp) }
        )
        FilterChip(
            selected = filter.scope == LocationScope.UKRAINE,
            onClick = { onUpdateFilter { it.copy(scope = if (it.scope == LocationScope.UKRAINE) null else LocationScope.UKRAINE) } },
            label = { Text("🇺🇦 Украина", fontSize = 12.sp) }
        )
        FilterChip(
            selected = filter.onlyFavorites,
            onClick = { onUpdateFilter { it.copy(onlyFavorites = !it.onlyFavorites) } },
            label = { Text("⭐ Избранное", fontSize = 12.sp) }
        )
        profiles.forEach { p ->
            FilterChip(
                selected = filter.profileId == p.id,
                onClick = { onUpdateFilter { it.copy(profileId = if (it.profileId == p.id) null else p.id) } },
                label = { Text(p.name, fontSize = 12.sp, maxLines = 1) }
            )
        }
    }
}

@Composable
private fun ListingCard(
    item: Listing,
    onOpen: (Listing) -> Unit,
    onFav: (Listing) -> Unit,
    onIgnore: (Listing) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(AppColors.Surface).border(1.dp, AppColors.Border, RoundedCornerShape(12.dp))
            .clickable { onOpen(item) }.padding(10.dp)
    ) {
        Row {
            if (item.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = item.imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(86.dp).clip(RoundedCornerShape(8.dp)).background(AppColors.SurfaceAlt)
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val isLocal = item.locationScope == LocationScope.LOCAL
                    Text(
                        if (isLocal) "ТВОЙ ГОРОД" else "УКРАИНА",
                        fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp))
                            .background(if (isLocal) AppColors.LocalBadge else AppColors.UkraineBadge)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                    Text(
                        "Рейтинг: ${item.score}", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = AppColors.Primary
                    )
                    if (item.discountPercent > 0) {
                        Text(
                            "-${item.discountPercent}%", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = AppColors.Secondary
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(item.title, color = AppColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text("${item.price} ${item.currency}", color = AppColors.Secondary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (item.locationText.isNotBlank()) {
                    Text(item.locationText, color = AppColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (item.matchedReasons.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                item.matchedReasons.take(4).joinToString(" • "),
                color = AppColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = { onFav(item) }) {
                Icon(if (item.isFavorite) Icons.Default.Star else Icons.Default.StarBorder, "Избранное", tint = AppColors.Warning)
            }
            IconButton(onClick = { onIgnore(item) }) {
                Icon(Icons.Default.VisibilityOff, "Игнор", tint = AppColors.TextMuted)
            }
            TextButton(onClick = { onOpen(item) }) {
                Text("Открыть", color = AppColors.Primary, fontSize = 12.sp)
            }
        }
    }
}
