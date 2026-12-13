// VPN service in the shape of Tailscale's IPNService (BSD-3-Clause), shared with Surfshark.
package dev.vuppienne

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import java.util.UUID
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import libtailscale.Libtailscale

class VuppienneService : VpnService(), libtailscale.IPNService {
    private val id = UUID.randomUUID().toString()
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    @Volatile private var closed = false

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Stato VPN", NotificationManager.IMPORTANCE_LOW)
        )
        NetworkChangeCallback.listener = { network -> setUnderlyingNetworks(network?.let { arrayOf(it) }) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            if (closed) return START_NOT_STICKY
            scope.launch {
                runCatching { Vpn.switch(this@VuppienneService, tailscale = false, surfshark = false, stopWhenIdle = false) }
                close()
            }
            return START_NOT_STICKY
        }
        startInForeground(notification(Vpn.state.value))
        scope.launch { Vpn.state.collect { s -> if (!closed) notificationManager().notify(NOTIFICATION, notification(s)) } }
        thread {
            Libtailscale.requestVPN(this)
            Vpn.onServiceReady()
        }
        return START_STICKY
    }

    private fun startInForeground(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        else startForeground(NOTIFICATION, n)
    }

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    private fun notification(s: Vpn.State): Notification {
        val (title, text) = Vpn.statusText(s)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, VuppienneService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setColor(
                when {
                    s.tailscaleOn && !s.surfshark -> 0xFF4A5CF7.toInt()
                    s.anyOn -> 0xFF16C4B4.toInt()
                    else -> 0xFF6B7280.toInt()
                }
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Spegni", stop)
            .build()
    }

    override fun id(): String = id
    override fun protect(fd: Int): Boolean = super.protect(fd)
    override fun updateVpnStatus(active: Boolean) {}
    override fun disconnectVPN() = stopSelf()

    override fun close() {
        if (closed) return
        closed = true
        thread { Libtailscale.serviceDisconnect(this) }
        Vpn.onServiceGone()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        // another VPN app took over
        close()
        super.onRevoke()
    }

    override fun onDestroy() {
        NetworkChangeCallback.listener = null
        close()
        scope.cancel()
        super.onDestroy()
    }

    override fun newBuilder(): libtailscale.VPNServiceBuilder {
        val b = Builder()
            .setSession("Vuppienne")
            .setConfigureIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .allowFamily(OsConstants.AF_INET)
            .allowFamily(OsConstants.AF_INET6)
        if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
        b.setUnderlyingNetworks(NetworkChangeCallback.defaultNetwork?.let { arrayOf(it) })
        return VpnBuilder(b)
    }

    companion object {
        const val ACTION_STOP = "dev.vuppienne.STOP"
        private const val CHANNEL = "status"
        private const val NOTIFICATION = 1
    }
}

private class VpnBuilder(private val b: VpnService.Builder) : libtailscale.VPNServiceBuilder {
    override fun addAddress(addr: String, prefix: Int) { b.addAddress(addr, prefix) }
    override fun addDNSServer(addr: String) { b.addDnsServer(addr) }
    override fun addRoute(addr: String, prefix: Int) { b.addRoute(addr, prefix) }
    override fun excludeRoute(addr: String, prefix: Int) {
        if (Build.VERSION.SDK_INT >= 33) b.excludeRoute(android.net.IpPrefix(java.net.InetAddress.getByName(addr), prefix))
    }
    override fun addSearchDomain(domain: String) { b.addSearchDomain(domain) }
    override fun setMTU(mtu: Int) { b.setMtu(mtu) }
    override fun establish(): libtailscale.ParcelFileDescriptor? =
        b.establish()?.let { pfd -> libtailscale.ParcelFileDescriptor { pfd.detachFd() } }
}
