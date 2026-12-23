package com.parser.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.parser.ui.screens.*
import com.parser.ui.theme.AppColors
import com.parser.ui.theme.OParserTheme

class MainActivity : AppCompatActivity() {

    private val vm: MainViewModel by viewModels()
    private val openWebTarget = mutableStateOf<Pair<String, String>?>(null)

    private val notifPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        handleIntent(intent)

        setContent {
            OParserTheme {
                val webTarget by openWebTarget
                if (webTarget != null) {
                    WebViewScreen(
                        url = webTarget!!.first,
                        title = webTarget!!.second,
                        onClose = { openWebTarget.value = null }
                    )
                } else {
                    MainTabsScreen(vm) { url, title -> openWebTarget.value = url to title }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val url = intent?.getStringExtra("open_url") ?: return
        val title = intent.getStringExtra("open_title") ?: "Объявление OLX"
        openWebTarget.value = url to title
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@Composable
private fun MainTabsScreen(vm: MainViewModel, onOpenUrl: (String, String) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val snackbarHost = remember { SnackbarHostState() }
    val config by vm.config.collectAsState()
    val status by vm.monitorStatus.collectAsState()
    val listings by vm.listings.collectAsState()
    val filter by vm.filter.collectAsState()
    val stats by vm.stats.collectAsState()
    val logs by vm.logs.collectAsState()

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbarHost.showSnackbar(it) }
    }

    Scaffold(
        containerColor = AppColors.Bg,
        snackbarHost = { SnackbarHost(snackbarHost) },
        bottomBar = {
            NavigationBar(containerColor = AppColors.Surface) {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Search, null) }, label = { Text("Лента") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.List, null) }, label = { Text("Профили") })
                NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.BarChart, null) }, label = { Text("Статистика") })
                NavigationBarItem(tab == 3, { tab = 3 }, { Icon(Icons.Default.Settings, null) }, label = { Text("Настройки") })
            }
        }
    ) { pad ->
        Box(modifier = Modifier.padding(pad)) {
            when (tab) {
                0 -> FeedScreen(
                    listings, config.searchProfiles, filter, status,
                    vm::updateFilter, vm::toggleService, vm::scanNow,
                    { onOpenUrl(it.url, it.title) }, vm::toggleFavorite, vm::ignoreListing
                )
                1 -> ProfilesScreen(config.searchProfiles, vm::toggleProfile, vm::upsertProfile, vm::deleteProfile)
                2 -> StatsScreen(stats, logs, vm::clearLogs, vm::clearOldListings)
                3 -> SettingsScreen(
                    config.globalSettings, vm::updateGlobal, vm::testTelegram,
                    vm::testSystemNotification, vm::exportConfigJson, vm::importConfigJson
                )
            }
        }
    }
}
