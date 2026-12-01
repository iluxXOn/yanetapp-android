package ru.yainternet.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.yainternet.R
import ru.yainternet.core.GeoData
import ru.yainternet.core.XrayConfigBuilder
import ru.yainternet.core.XrayCore
import ru.yainternet.data.PerAppMode
import ru.yainternet.data.Store
import ru.yainternet.ui.MainActivity

/**
 * The VPN: Android hands us a TUN file descriptor, and Xray's own TUN inbound reads it directly
 * (no separate tun2socks). Xray's sockets are protected so they leave through the real network.
 */
class YaVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                scope.launch { lock.withLock { stopVpn() } }
                return START_NOT_STICKY
            }
            else -> {
                startInForeground(getString(R.string.notif_connecting))
                scope.launch { lock.withLock { startVpn() } }
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        // Another VPN took over, or the user turned us off in system settings.
        scope.launch { lock.withLock { stopVpn() } }
    }

    override fun onDestroy() {
        if (tun != null) {
            XrayCore.stop()
            closeTun()
            VpnState.set(VpnState.Status.Disconnected)
        }
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun startVpn() {
        val state = Store.state.value
        val (_, server) = state.currentServer() ?: run {
            fail(getString(R.string.error_no_server))
            return
        }
        VpnState.set(VpnState.Status.Connecting)
        try {
            // Routing by geoip/geosite needs the databases; without them Russian sites go direct by domain only.
            val geoDir = if (XrayConfigBuilder.needsGeoData(server, state.settings) && GeoData.ensure(this)) {
                GeoData.dir(this).path
            } else {
                null
            }
            val configNeedsGeo = server.config?.let { it.contains("geoip:") || it.contains("geosite:") } == true
            if (configNeedsGeo && geoDir == null) throw IllegalStateException(getString(R.string.error_geo_download))
            if (tun != null) {
                XrayCore.stop()
                closeTun()
            }
            XrayCore.registerProtector { fd -> protect(fd) }
            val pfd = buildTun(state.settings.perAppMode, state.settings.perAppPackages)
                ?: throw IllegalStateException(getString(R.string.error_vpn_permission))
            tun = pfd
            XrayCore.run(XrayConfigBuilder.build(server, state.settings, pfd.fd, geoDir))
            if (state.selectedServerId != server.id) Store.update { it.copy(selectedServerId = server.id) }
            VpnState.set(VpnState.Status.Connected(System.currentTimeMillis(), server.id))
            startInForeground(getString(R.string.notif_connected, server.name))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start the VPN", e)
            XrayCore.stop()
            closeTun()
            fail(e.message ?: getString(R.string.error_start_failed))
        }
    }

    private fun buildTun(mode: PerAppMode, packages: Set<String>): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(XrayConfigBuilder.TUN_MTU)
            .addAddress("172.19.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addAddress("fdfe:dcba:9876::1", 126)
            .addRoute("::", 0)
            // Queries to this address enter the TUN and are answered by Xray's DNS.
            .addDnsServer("172.19.0.2")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
        val installed = packages.filter { isInstalled(it) && it != packageName }
        when {
            mode == PerAppMode.ONLY && installed.isNotEmpty() ->
                installed.forEach { builder.addAllowedApplication(it) }
            mode == PerAppMode.EXCEPT ->
                installed.forEach { builder.addDisallowedApplication(it) }
            else -> Unit
        }
        return builder.establish()
    }

    private fun isInstalled(pkg: String): Boolean = try {
        packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }

    private fun stopVpn() {
        XrayCore.stop()
        try {
            XrayCore.resetDns()
        } catch (_: Exception) {
        }
        closeTun()
        VpnState.set(VpnState.Status.Disconnected)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun fail(message: String) {
        VpnState.set(VpnState.Status.Failed(message))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeTun() {
        try {
            tun?.close()
        } catch (_: Exception) {
        }
        tun = null
    }

    private fun startInForeground(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, YaVpnService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ya_power)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.power_disconnect), stop)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "YaVpn"
        private const val CHANNEL_ID = "vpn"
        private const val NOTIFICATION_ID = 1
        const val ACTION_START = "ru.yainternet.START"
        const val ACTION_STOP = "ru.yainternet.STOP"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, YaVpnService::class.java).setAction(ACTION_START)
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, YaVpnService::class.java).setAction(ACTION_STOP))
        }
    }
}
