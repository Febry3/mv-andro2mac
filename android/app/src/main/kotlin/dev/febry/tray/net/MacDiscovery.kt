package dev.febry.tray.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import dev.febry.tray.protocol.Base64Url
import dev.febry.tray.protocol.Protocol
import java.net.InetAddress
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
 * Bounded Bonjour discovery for `_tray._tcp.`. Resolves candidates one at a time,
 * matches TXT `id` to the expected macId, and takes a MulticastLock only while
 * discovering on older Android versions. Never waits forever.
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

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            if (!started) return
            if (!serviceInfo.serviceType.startsWith(Protocol.SERVICE_TYPE)) return
            enqueue(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

        override fun onDiscoveryStopped(serviceType: String) = Unit

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            finish(DiscoveryResult.NotFound)
        }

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
        synchronized(lock) {
            if (!started && continuation == null) {
                releaseMulticastLock()
                return
            }
            started = false
            expectedMacId = null
            pending.clear()
            seenNames.clear()
            resolving = false
        }
        completed.set(true)
        continuation = null
        try {
            nsd.stopServiceDiscovery(discoveryListener)
        } catch (_: Exception) {
            // Already stopped or never started.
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
        val expected = expectedMacId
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
}
