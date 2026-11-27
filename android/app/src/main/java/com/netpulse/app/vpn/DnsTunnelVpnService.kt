package com.netpulse.app.vpn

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
import androidx.core.app.NotificationCompat
import com.netpulse.app.MainActivity
import com.netpulse.app.R
import com.netpulse.app.model.DnsServerConfig
import com.netpulse.app.model.VpnTunnelState
import com.netpulse.app.network.DnsWireProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

object VpnTunnelRegistry {
    private val _state = MutableStateFlow(VpnTunnelState())
    val state: StateFlow<VpnTunnelState> = _state.asStateFlow()

    internal fun updateState(transform: (VpnTunnelState) -> VpnTunnelState) {
        _state.update(transform)
    }

    internal fun reset(error: String? = null) {
        _state.value = VpnTunnelState(isActive = false, errorMessage = error)
    }
}

/**
 * Lightweight local-only DNS routing VpnService:
 * Routes ONLY the virtual DNS IP (10.215.173.2/32) through TUN, so all normal app data
 * (video, gaming, web payloads) stays 100% direct with zero VPN throughput overhead,
 * while every system DNS query is cleanly forwarded to the chosen optimal upstream DNS.
 */
class DnsTunnelVpnService : VpnService() {

    private var tunInterface: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)
    private var readerThread: Thread? = null
    private var forwardPool: ExecutorService? = null
    private val writeLock = Any()
    private val queriesHandled = AtomicLong(0L)

    @Volatile
    private var upstreamIp: String = "223.5.5.5"

    @Volatile
    private var secondaryUpstreamIp: String = "223.6.6.6"

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val serverId = intent.getStringExtra(EXTRA_SERVER_ID).orEmpty()
                val serverName = intent.getStringExtra(EXTRA_SERVER_NAME).orEmpty().ifBlank { "优化 DNS" }
                val primaryIp = intent.getStringExtra(EXTRA_PRIMARY_IP).orEmpty().ifBlank { "223.5.5.5" }
                val secondaryIp = intent.getStringExtra(EXTRA_SECONDARY_IP).orEmpty()
                val dohUrl = intent.getStringExtra(EXTRA_DOH_URL).orEmpty()

                startOrUpdateTunnel(serverId, serverName, primaryIp, secondaryIp, dohUrl)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startOrUpdateTunnel(
        serverId: String,
        serverName: String,
        primaryIp: String,
        secondaryIp: String,
        dohUrl: String
    ) {
        upstreamIp = primaryIp
        secondaryUpstreamIp = secondaryIp.ifBlank { primaryIp }

        ensureNotificationChannel()
        val notification = buildNotification(serverName, primaryIp)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        // If tunnel is already alive, hot-swap upstream IP without tearing down TUN!
        if (running.get() && tunInterface != null) {
            VpnTunnelRegistry.updateState {
                it.copy(
                    isActive = true,
                    activeServerId = serverId,
                    activeServerName = serverName,
                    activeUpstreamIp = primaryIp,
                    activeDohUrl = dohUrl,
                    errorMessage = null
                )
            }
            return
        }

        stopTunnelInternal()

        try {
            val builder = Builder()
                .setSession("NetPulse DNS ($serverName)")
                .setMtu(1500)
                .addAddress(VIRTUAL_CLIENT_IP, 30)
                .addDnsServer(VIRTUAL_DNS_IP)
                .addRoute(VIRTUAL_DNS_IP, 32)
                .setBlocking(true)

            // Exclude our own app so continuous probes measure real upstream servers directly
            runCatching { builder.addDisallowedApplication(packageName) }

            val pfd = builder.establish()
            if (pfd == null) {
                VpnTunnelRegistry.reset("无法建立本地 DNS 隧道（VPN 权限未授权或被系统占用）")
                stopSelf()
                return
            }

            tunInterface = pfd
            queriesHandled.set(0L)
            running.set(true)
            forwardPool = Executors.newFixedThreadPool(6)

            VpnTunnelRegistry.updateState {
                VpnTunnelState(
                    isActive = true,
                    activeServerId = serverId,
                    activeServerName = serverName,
                    activeUpstreamIp = primaryIp,
                    activeDohUrl = dohUrl,
                    useDohForwarding = false,
                    queriesHandled = 0L,
                    startedAtMs = System.currentTimeMillis(),
                    errorMessage = null
                )
            }

            readerThread = Thread({ runPacketLoop(pfd) }, "NetPulse-DnsTun-Reader").apply {
                isDaemon = true
                start()
            }
        } catch (e: Exception) {
            VpnTunnelRegistry.reset("DNS 隧道启动失败: ${e.message}")
            stopSelf()
        }
    }

    private fun runPacketLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val packetBuf = ByteArray(2048)

        while (running.get()) {
            val len = try {
                input.read(packetBuf)
            } catch (_: Exception) {
                break
            }
            if (len <= 0) continue

            val parsed = DnsWireProtocol.parseIpv4UdpPacket(packetBuf, len) ?: continue
            if (parsed.dstPort != 53) continue

            val pool = forwardPool ?: continue
            pool.execute {
                val startNs = System.nanoTime()
                val responsePayload = forwardDnsUdp(parsed.payload, upstreamIp)
                    ?: if (secondaryUpstreamIp != upstreamIp) {
                        forwardDnsUdp(parsed.payload, secondaryUpstreamIp)
                    } else null

                if (responsePayload != null && running.get()) {
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
                    // Swap src/dst IP & ports to send reply back into TUN
                    val replyPacket = DnsWireProtocol.buildIpv4UdpPacket(
                        srcIp = parsed.dstIpBytes,
                        dstIp = parsed.srcIpBytes,
                        srcPort = parsed.dstPort,
                        dstPort = parsed.srcPort,
                        udpPayload = responsePayload
                    )
                    synchronized(writeLock) {
                        runCatching { output.write(replyPacket) }
                    }
                    val count = queriesHandled.incrementAndGet()
                    VpnTunnelRegistry.updateState {
                        it.copy(queriesHandled = count, lastForwardLatencyMs = elapsedMs)
                    }
                }
            }
        }
    }

    private fun forwardDnsUdp(dnsPayload: ByteArray, targetIp: String): ByteArray? {
        var sock: DatagramSocket? = null
        return try {
            sock = DatagramSocket()
            if (!protect(sock)) return null
            sock.soTimeout = 2500
            val dstAddr = InetAddress.getByName(targetIp)
            val sendPkt = DatagramPacket(dnsPayload, dnsPayload.size, dstAddr, 53)
            sock.send(sendPkt)

            val recvBuf = ByteArray(1500)
            val recvPkt = DatagramPacket(recvBuf, recvBuf.size)
            sock.receive(recvPkt)
            recvBuf.copyOf(recvPkt.length)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { sock?.close() }
        }
    }

    private fun stopTunnel() {
        stopTunnelInternal()
        stopForeground(STOP_FOREGROUND_REMOVE)
        VpnTunnelRegistry.reset()
    }

    private fun stopTunnelInternal() {
        running.set(false)
        runCatching { tunInterface?.close() }
        tunInterface = null
        runCatching { readerThread?.interrupt() }
        readerThread = null
        runCatching { forwardPool?.shutdownNow() }
        forwardPool = null
    }

    override fun onRevoke() {
        stopTunnel()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopTunnelInternal()
        VpnTunnelRegistry.reset()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(serverName: String, ip: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DnsTunnelVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_netpulse)
            .setContentTitle("NetPulse DNS 已加速 · $serverName")
            .setContentText("仅接管 DNS 解析 ($ip)，业务流量保持直连")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "断开切换", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.netpulse.app.vpn.START"
        const val ACTION_STOP = "com.netpulse.app.vpn.STOP"
        const val EXTRA_SERVER_ID = "server_id"
        const val EXTRA_SERVER_NAME = "server_name"
        const val EXTRA_PRIMARY_IP = "primary_ip"
        const val EXTRA_SECONDARY_IP = "secondary_ip"
        const val EXTRA_DOH_URL = "doh_url"

        private const val VIRTUAL_CLIENT_IP = "10.215.173.1"
        private const val VIRTUAL_DNS_IP = "10.215.173.2"
        private const val CHANNEL_ID = "netpulse_dns_tunnel"
        private const val NOTIFICATION_ID = 2048

        fun startIntent(context: Context, server: DnsServerConfig): Intent {
            return Intent(context, DnsTunnelVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SERVER_ID, server.id)
                putExtra(EXTRA_SERVER_NAME, server.name)
                putExtra(EXTRA_PRIMARY_IP, server.primaryIp)
                putExtra(EXTRA_SECONDARY_IP, server.secondaryIp)
                putExtra(EXTRA_DOH_URL, server.dohUrl)
            }
        }

        fun stopIntent(context: Context): Intent {
            return Intent(context, DnsTunnelVpnService::class.java).apply {
                action = ACTION_STOP
            }
        }
    }
}
