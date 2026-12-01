package ru.yainternet.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.yainternet.R
import ru.yainternet.ui.theme.Lime
import ru.yainternet.ui.theme.TextMuted
import ru.yainternet.ui.theme.YaTheme
import ru.yainternet.ui.theme.brandBackground
import ru.yainternet.vpn.VpnState

enum class Tab(@DrawableRes val icon: Int, @StringRes val label: Int) {
    Home(R.drawable.ic_ya_power, R.string.tab_home),
    Servers(R.drawable.ic_ya_nav_servers, R.string.tab_servers),
    Routes(R.drawable.ic_ya_nav_routes, R.string.tab_routes),
    Settings(R.drawable.ic_ya_nav_settings, R.string.tab_settings),
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) vm.connect() else vm.say(getString(R.string.error_vpn_permission))
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLink(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { YaTheme { AppContent(vm, ::toggleVpn) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLink(intent)
    }

    /** yainternet://add/<link> from a subscription page adds the subscription. */
    private fun handleDeepLink(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (intent.action == Intent.ACTION_VIEW && data.startsWith("yainternet://", ignoreCase = true)) {
            vm.addSubscription(data)
        }
    }

    private fun toggleVpn() {
        if (VpnState.isActive) {
            vm.disconnect()
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) vpnPermission.launch(prepare) else vm.connect()
    }
}

@Composable
private fun AppContent(vm: MainViewModel, onToggle: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val status by vm.vpn.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var showAdd by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(extras.message) {
        extras.message?.let {
            snackbar.showSnackbar(it)
            vm.messageShown()
        }
    }

    Scaffold(
        modifier = Modifier.brandBackground(),
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                HorizontalDivider(color = Lime.copy(alpha = 0.12f))
                NavigationBar(containerColor = Color(0xF0070C08), tonalElevation = 0.dp) {
                    Tab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Icon(painterResource(item.icon), null, Modifier.size(22.dp)) },
                            label = {
                                Text(
                                    stringResource(item.label), fontSize = 11.sp,
                                    fontWeight = if (tab == item) FontWeight.Bold else FontWeight.SemiBold,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Lime,
                                selectedTextColor = Lime,
                                indicatorColor = Lime.copy(alpha = 0.14f),
                                unselectedIconColor = TextMuted,
                                unselectedTextColor = TextMuted,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding)
        when (tab) {
            Tab.Home -> HomeScreen(
                state = state, status = status, extras = extras,
                onToggle = {
                    if (state.subscriptions.isEmpty()) showAdd = true else onToggle()
                },
                onCheck = vm::checkConnection,
                onOpenServers = { if (state.subscriptions.isEmpty()) showAdd = true else tab = Tab.Servers },
                modifier = content,
            )
            Tab.Servers -> ServersScreen(
                state = state, extras = extras,
                onAdd = { showAdd = true },
                onPing = vm::pingAll,
                onSelect = vm::selectServer,
                onAutoSelect = { on -> vm.updateSettings { it.copy(autoSelect = on) } },
                onToggleGroup = vm::toggleCollapsed,
                onRefresh = vm::refresh,
                onRename = vm::renameSubscription,
                onRemove = vm::removeSubscription,
                modifier = content,
            )
            Tab.Routes -> RoutesScreen(state.settings, vm::updateSettings, content)
            Tab.Settings -> SettingsScreen(
                xrayVersion = vm.xrayVersion,
                extras = extras,
                onCheckUpdate = vm::checkForUpdate,
                onDownload = vm::downloadUpdate,
                onDismissUpdate = vm::dismissUpdate,
                onRefreshAll = vm::refreshAll,
                onReconnect = vm::reconnect,
                onResetTunnel = { vm.resetTunnel() },
                onResetSettings = { vm.resetSettings() },
                onResetAll = vm::resetAllKeepSubscriptions,
                modifier = content,
            )
        }
    }

    if (showAdd) {
        AddSubscriptionSheet(
            adding = extras.adding,
            onAdd = { link -> vm.addSubscription(link) { ok -> if (ok) showAdd = false } },
            onDismiss = { showAdd = false },
        )
    }
}
