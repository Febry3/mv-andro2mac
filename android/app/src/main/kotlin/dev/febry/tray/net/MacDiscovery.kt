package dev.febry.tray.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import dev.febry.tray.protocol.Base64Url
import dev.febry.tray.protocol.DiscoveryProtocol
import dev.febry.tray.protocol.Protocol
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class DiscoveredMac(
    val serviceName: String,
    val host: InetAddress,
    val port: Int,
    val macId: ByteArray,
)

sealed interface DiscoveryResult {
    data class Found(val mac: DiscoveredMac) : DiscoveryResult
    data object NotFound : DiscoveryResult
}

/**
 * Bounded discovery for `_tray._tcp.`. Uses Bonjour (NsdManager) and a UDP
 * broadcast request/response fallback for networks that filter client-to-client
 * multicast. Matches the macId, resolves candidates one at a time, takes a
 * MulticastLock only while discovering on older Android versions, and never
 * waits forever.
 */
class MacDiscovery(context: Context) {
    private val appContext = context.applicationContext
    private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val lock = Any()

    private var started = false
    private var expectedMacId: ByteArray? = null
    private var continuation: CancellableContinuation<DiscoveryResult>? = null
    private val completed = AtomicBoolean(true)
    private var multicastLock: WifiManager.MulticastLock? = null
    private val pending = ArrayDeque<NsdServiceInfo>()
    private val seenNames = HashSet<String>()
    private var resolving = false
    private var probeActive: AtomicBoolean? = null
    private var probeSocket: DatagramSocket? = null

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            if (!started) return
            if (!serviceInfo.serviceType.startsWith(Protocol.SERVICE_TYPE)) return
            enqueue(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

        override fun onDiscoveryStopped(serviceType: String) = Unit

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
    }

    suspend fun discover(
        expectedMacId: ByteArray?,
        timeoutMs: Long = Protocol.DISCOVERY_TIMEOUT_MS.toLong(),
    ): DiscoveryResult {
        stop()
        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<DiscoveryResult> { cont ->
                if (!begin(expectedMacId, cont)) {
                    cont.resume(DiscoveryResult.NotFound)
                    return@suspendCancellableCoroutine
                }
                cont.invokeOnCancellation { stop() }
            }
        }
        stop()
        return result ?: DiscoveryResult.NotFound
    }

    /** Safe to call from onPause; cancels any in-flight discovery immediately. */
    fun stop() {
        val shouldStopNsd: Boolean
        synchronized(lock) {
            shouldStopNsd = started
            started = false
            expectedMacId = null
            pending.clear()
            seenNames.clear()
            resolving = false
            continuation = null
        }
        stopBroadcastProbe()
        completed.set(true)
        if (shouldStopNsd) {
            try {
                nsd.stopServiceDiscovery(discoveryListener)
            } catch (_: Exception) {
                // Already stopped or never started.
            }
        }
        releaseMulticastLock()
    }

    private fun begin(
        expected: ByteArray?,
        cont: CancellableContinuation<DiscoveryResult>,
    ): Boolean {
        synchronized(lock) {
            if (started) return false
            started = true
            expectedMacId = expected?.copyOf()
            continuation = cont
            completed.set(false)
            pending.clear()
            seenNames.clear()
            resolving = false
        }
        acquireMulticastLockIfNeeded()
        return try {
            nsd.discoverServices(Protocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
            startBroadcastProbe()
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    private fun finish(result: DiscoveryResult) {
        val cont = synchronized(lock) {
            if (completed.getAndSet(true)) return
            started = false
            val c = continuation
            continuation = null
            c
        }
        stopBroadcastProbe()
        try {
            nsd.stopServiceDiscovery(discoveryListener)
        } catch (_: Exception) {
            // Ignore.
        }
        releaseMulticastLock()
        if (cont?.isActive == true) cont.resume(result)
    }

    private fun enqueue(info: NsdServiceInfo) {
        val toResolve: NsdServiceInfo? = synchronized(lock) {
            if (!started) return@synchronized null
            if (!seenNames.add(info.serviceName)) return@synchronized null
            pending.addLast(info)
            if (resolving) return@synchronized null
            resolving = true
            pending.pollFirst()
        }
        toResolve?.let(::resolve)
    }

    private fun resolveNext() {
        val next: NsdServiceInfo? = synchronized(lock) {
            if (!started) {
                resolving = false
                return@synchronized null
            }
            val item = pending.pollFirst()
            if (item == null) {
                resolving = false
            }
            item
        }
        next?.let(::resolve)
    }

    private fun resolve(info: NsdServiceInfo) {
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                resolveNext()
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                val mac = match(serviceInfo)
                if (mac != null) {
                    finish(DiscoveryResult.Found(mac))
                } else {
                    resolveNext()
                }
            }
        }
        try {
            nsd.resolveService(info, listener)
        } catch (_: Exception) {
            resolveNext()
        }
    }

    private fun match(info: NsdServiceInfo): DiscoveredMac? {
        val attrs = info.attributes ?: return null
        val version = attrs["v"]?.toString(Protocol.UTF_8) ?: return null
        if (version != "1") return null
        val id = attrs["id"]?.toString(Protocol.UTF_8) ?: return null
        val macId = Base64Url.decode(id, Protocol.PAIRING_ID_BYTES) ?: return null
        val expected = synchronized(lock) { expectedMacId }
        if (expected != null && !macId.contentEquals(expected)) return null

        val host = info.host ?: if (Build.VERSION.SDK_INT >= 34) {
            info.hostAddresses.firstOrNull()
        } else {
            null
        } ?: return null
        if (info.port !in 1..65535) return null
        return DiscoveredMac(
            serviceName = info.serviceName ?: "Tray Mac",
            host = host,
            port = info.port,
            macId = macId,
        )
    }

    private fun startBroadcastProbe() {
        val active = AtomicBoolean(true)
        synchronized(lock) {
            if (!started) return
            probeActive?.set(false)
            probeActive = active
        }
        val thread = Thread({ broadcastProbeLoop(active) }, "tray-discovery-udp")
        thread.isDaemon = true
        thread.start()
    }

    private fun stopBroadcastProbe() {
        val active: AtomicBoolean?
        val socket: DatagramSocket?
        synchronized(lock) {
            active = probeActive
            probeActive = null
            socket = probeSocket
            probeSocket = null
        }
        active?.set(false)
        try {
            socket?.close()
        } catch (_: Exception) {
        }
    }

    private fun broadcastProbeLoop(active: AtomicBoolean) {
        var socket: DatagramSocket? = null
        try {
            val s = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 150
                bind(InetSocketAddress(0))
            }
            socket = s
            synchronized(lock) {
                if (!active.get() || !started) return
                probeSocket = s
            }
            val request = DiscoveryProtocol.requestBytes()
            val targets = broadcastTargets()
            val buffer = ByteArray(DiscoveryProtocol.MAX_PACKET_BYTES + 1)
            while (active.get() && !completed.get()) {
                val isStarted = synchronized(lock) { started }
                if (!isStarted) break
                for (target in targets) {
                    try {
                        s.send(
                            DatagramPacket(
                                request,
                                request.size,
                                target,
                                DiscoveryProtocol.PORT,
                            ),
                        )
                    } catch (_: Exception) {
                    }
                }
                val deadline = SystemClock.elapsedRealtime() + BROADCAST_INTERVAL_MS
                while (active.get() && !completed.get() && SystemClock.elapsedRealtime() < deadline) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        s.receive(packet)
                        val beacon = DiscoveryProtocol.parseResponse(packet.data, packet.length) ?: continue
                        val expected = synchronized(lock) { expectedMacId }
                        if (expected != null && !beacon.macId.contentEquals(expected)) continue
                        val host = packet.address ?: continue
                        if (host.isAnyLocalAddress || host.isLoopbackAddress) continue
                        finish(
                            DiscoveryResult.Found(
                                DiscoveredMac(
                                    serviceName = DiscoveryProtocol.serviceName(beacon.macId),
                                    host = host,
                                    port = beacon.port,
                                    macId = beacon.macId,
                                ),
                            ),
                        )
                        return
                    } catch (_: SocketTimeoutException) {
                    } catch (_: Exception) {
                        if (!active.get()) return
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
            synchronized(lock) {
                if (probeSocket === socket) probeSocket = null
            }
        }
    }

    private fun broadcastTargets(): List<InetAddress> {
        val targets = LinkedHashSet<InetAddress>()
        try {
            targets += InetAddress.getByName("255.255.255.255")
        } catch (_: Exception) {
        }
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (interfaceAddress in iface.interfaceAddresses) {
                    if (interfaceAddress.address is Inet4Address) {
                        val broadcast = interfaceAddress.broadcast ?: continue
                        targets += broadcast
                    }
                }
            }
        } catch (_: Exception) {
        }
        return targets.toList()
    }

    private fun acquireMulticastLockIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) return
        try {
            val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val acquired = wifi.createMulticastLock("tray-discovery").apply {
                setReferenceCounted(false)
                acquire()
            }
            multicastLock = acquired
        } catch (_: Exception) {
            multicastLock = null
        }
    }

    private fun releaseMulticastLock() {
        try {
            multicastLock?.takeIf { it.isHeld }?.release()
        } catch (_: Exception) {
            // Ignore.
        }
        multicastLock = null
    }

    private companion object {
        const val BROADCAST_INTERVAL_MS = 600L
    }
}
