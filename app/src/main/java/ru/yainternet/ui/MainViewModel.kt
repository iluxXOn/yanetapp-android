package ru.yainternet.ui

import android.app.Application
import android.net.TrafficStats
import android.os.Process
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.yainternet.R
import ru.yainternet.core.ConnectionChecker
import ru.yainternet.core.GeoData
import ru.yainternet.core.XrayCore
import ru.yainternet.data.AppSettings
import ru.yainternet.data.Store
import ru.yainternet.data.SubscriptionRepository
import ru.yainternet.update.UpdateChecker
import ru.yainternet.vpn.VpnState
import ru.yainternet.vpn.YaVpnService

/** Transient UI state that is not saved: running operations, check results, messages. */
data class UiExtras(
    val refreshing: Boolean = false,
    val pinging: Boolean = false,
    val adding: Boolean = false,
    val checking: Boolean = false,
    val check: ConnectionChecker.Result? = null,
    val checkFailed: Boolean = false,
    val downBps: Long = 0,
    val upBps: Long = 0,
    val updateState: UpdateState = UpdateState.Idle,
    val message: String? = null,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: UpdateChecker.Release) : UpdateState
    data class Downloading(val release: UpdateChecker.Release, val progress: Float) : UpdateState
    data object Failed : UpdateState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val state = Store.state
    val vpn = VpnState.status
    private val repo = SubscriptionRepository(app)

    private val _extras = MutableStateFlow(UiExtras())
    val extras: StateFlow<UiExtras> = _extras.asStateFlow()

    val xrayVersion: String by lazy { XrayCore.version() }

    private var speedJob: Job? = null

    init {
        viewModelScope.launch {
            vpn.collect { status ->
                if (status is VpnState.Status.Connected) startSpeedMeter() else stopSpeedMeter()
                if (status !is VpnState.Status.Connected) _extras.update { it.copy(check = null, checkFailed = false) }
                if (status is VpnState.Status.Failed) say(status.message)
            }
        }
    }

    private fun str(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    fun say(message: String) = _extras.update { it.copy(message = message) }
    fun messageShown() = _extras.update { it.copy(message = null) }

    // --- connection -----------------------------------------------------------------------------

    /** Called after the VPN permission is granted (or was already granted). */
    fun connect() {
        val context = getApplication<Application>()
        if (Store.state.value.currentServer() == null) {
            say(str(R.string.error_no_server))
            return
        }
        viewModelScope.launch {
            if (Store.state.value.settings.autoSelect) {
                pingAllInternal()
                Store.state.value.allServers.filter { (it.delayMs ?: -1) >= 0 }.minByOrNull { it.delayMs!! }
                    ?.let { best -> Store.update { s -> s.copy(selectedServerId = best.id) } }
            }
            YaVpnService.start(context)
        }
    }

    fun disconnect() = YaVpnService.stop(getApplication())

    fun selectServer(id: String) {
        val changed = Store.state.value.selectedServerId != id
        Store.update { it.copy(selectedServerId = id, settings = it.settings.copy(autoSelect = false)) }
        // Reconnect so the new server takes effect right away.
        if (changed && VpnState.status.value is VpnState.Status.Connected) YaVpnService.start(getApplication())
    }

    fun checkConnection() {
        if (_extras.value.checking) return
        viewModelScope.launch {
            _extras.update { it.copy(checking = true, checkFailed = false) }
            val result = try {
                ConnectionChecker.check()
            } catch (_: Exception) {
                null
            }
            _extras.update { it.copy(checking = false, check = result, checkFailed = result == null) }
        }
    }

    private fun startSpeedMeter() {
        if (speedJob != null) return
        speedJob = viewModelScope.launch {
            val uid = Process.myUid()
            var rx = TrafficStats.getUidRxBytes(uid)
            var tx = TrafficStats.getUidTxBytes(uid)
            while (true) {
                delay(1000)
                val nrx = TrafficStats.getUidRxBytes(uid)
                val ntx = TrafficStats.getUidTxBytes(uid)
                _extras.update { it.copy(downBps = (nrx - rx).coerceAtLeast(0), upBps = (ntx - tx).coerceAtLeast(0)) }
                rx = nrx
                tx = ntx
            }
        }
    }

    private fun stopSpeedMeter() {
        speedJob?.cancel()
        speedJob = null
        _extras.update { it.copy(downBps = 0, upBps = 0) }
    }

    // --- subscriptions --------------------------------------------------------------------------

    fun addSubscription(url: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            _extras.update { it.copy(adding = true) }
            val ok = try {
                val sub = repo.add(url)
                say(str(R.string.msg_sub_added, sub.title, sub.servers.size))
                true
            } catch (e: SubscriptionRepository.SubscriptionException) {
                say(errorText(e.reason))
                false
            } catch (_: Exception) {
                say(str(R.string.error_sub_empty))
                false
            }
            _extras.update { it.copy(adding = false) }
            onDone(ok)
        }
    }

    fun refreshAll() {
        if (_extras.value.refreshing) return
        viewModelScope.launch {
            _extras.update { it.copy(refreshing = true) }
            val failed = repo.refreshAll()
            _extras.update { it.copy(refreshing = false) }
            say(if (failed == 0) str(R.string.msg_subs_updated) else str(R.string.error_some_subs_failed, failed))
        }
    }

    fun refresh(id: String) {
        viewModelScope.launch {
            _extras.update { it.copy(refreshing = true) }
            try {
                repo.refresh(id)
                say(str(R.string.msg_subs_updated))
            } catch (e: SubscriptionRepository.SubscriptionException) {
                say(errorText(e.reason))
            } catch (_: Exception) {
                say(str(R.string.error_sub_empty))
            }
            _extras.update { it.copy(refreshing = false) }
        }
    }

    fun removeSubscription(id: String) = repo.remove(id)
    fun renameSubscription(id: String, title: String) = repo.rename(id, title)

    fun toggleCollapsed(id: String) = Store.update { s ->
        s.copy(subscriptions = s.subscriptions.map { if (it.id == id) it.copy(collapsed = !it.collapsed) else it })
    }

    fun pingAll() {
        if (VpnState.isActive) {
            say(str(R.string.msg_ping_disconnect_first))
            return
        }
        viewModelScope.launch { pingAllInternal() }
    }

    private suspend fun pingAllInternal() {
        if (_extras.value.pinging) return
        _extras.update { it.copy(pinging = true) }
        try {
            repo.pingAll()
        } finally {
            _extras.update { it.copy(pinging = false) }
        }
    }

    private fun errorText(reason: SubscriptionRepository.Reason) = when (reason) {
        SubscriptionRepository.Reason.BAD_LINK -> str(R.string.error_bad_link)
        SubscriptionRepository.Reason.NETWORK -> str(R.string.error_network)
        SubscriptionRepository.Reason.HTTP -> str(R.string.error_http)
        SubscriptionRepository.Reason.EMPTY -> str(R.string.error_sub_empty)
    }

    // --- settings -------------------------------------------------------------------------------

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        Store.update { it.copy(settings = transform(it.settings)) }
        if (VpnState.status.value is VpnState.Status.Connected) YaVpnService.start(getApplication())
    }

    // --- resets (subscriptions are always kept) ------------------------------------------------

    /** Restarts Xray and the tunnel with the same server and settings. */
    fun reconnect() {
        if (VpnState.status.value is VpnState.Status.Connected) {
            YaVpnService.start(getApplication())
            say(str(R.string.msg_reconnecting))
        } else {
            say(str(R.string.msg_vpn_off))
        }
    }

    /**
     * Stops the VPN and the core, clears a stuck connection state, the downloaded geo databases and
     * the ping results.
     */
    fun resetTunnel(announce: Boolean = true) {
        val app = getApplication<Application>()
        YaVpnService.stop(app)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            XrayCore.stop()
            runCatching { XrayCore.resetDns() }
            VpnState.set(VpnState.Status.Disconnected)
            GeoData.clear(app)
            Store.update { s ->
                s.copy(subscriptions = s.subscriptions.map { sub -> sub.copy(servers = sub.servers.map { it.copy(delayMs = null) }) })
            }
            if (announce) say(str(R.string.msg_tunnel_reset))
        }
    }

    /** Routing, app list, auto-select and "Russian sites directly" back to their defaults. */
    fun resetSettings(announce: Boolean = true) {
        Store.update { it.copy(settings = AppSettings()) }
        if (VpnState.status.value is VpnState.Status.Connected) YaVpnService.start(getApplication())
        if (announce) say(str(R.string.msg_settings_reset))
    }

    /** Both resets, then the servers are downloaded again from the saved subscription links. */
    fun resetAllKeepSubscriptions() {
        resetTunnel(announce = false)
        resetSettings(announce = false)
        viewModelScope.launch {
            _extras.update { it.copy(refreshing = true) }
            val failed = repo.refreshAll()
            _extras.update { it.copy(refreshing = false) }
            say(if (failed == 0) str(R.string.msg_all_reset) else str(R.string.error_some_subs_failed, failed))
        }
    }

    // --- updates --------------------------------------------------------------------------------

    fun checkForUpdate() {
        viewModelScope.launch {
            _extras.update { it.copy(updateState = UpdateState.Checking) }
            val next = try {
                UpdateChecker.check()?.let { UpdateState.Available(it) } ?: UpdateState.UpToDate
            } catch (_: Exception) {
                UpdateState.Failed
            }
            _extras.update { it.copy(updateState = next) }
        }
    }

    fun downloadUpdate(release: UpdateChecker.Release) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _extras.update { it.copy(updateState = UpdateState.Downloading(release, 0f)) }
            try {
                val file = UpdateChecker.download(context, release) { p ->
                    _extras.update { it.copy(updateState = UpdateState.Downloading(release, p)) }
                }
                _extras.update { it.copy(updateState = UpdateState.Available(release)) }
                UpdateChecker.install(context, file)
            } catch (_: Exception) {
                _extras.update { it.copy(updateState = UpdateState.Failed) }
            }
        }
    }

    fun dismissUpdate() = _extras.update { it.copy(updateState = UpdateState.Idle) }
}
