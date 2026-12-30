package dev.febry.tray.net

import dev.febry.tray.protocol.FailureReason
import dev.febry.tray.protocol.PairingOffer
import dev.febry.tray.protocol.Protocol
import dev.febry.tray.protocol.PullResult
import dev.febry.tray.protocol.ReadClock
import dev.febry.tray.protocol.RequestRules
import dev.febry.tray.protocol.SendResult
import dev.febry.tray.protocol.TraySession
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.math.min

/**
 * One socket per exchange. Connect timeout 10s, idle read timeout 10s, whole
 * connection budget 60s, and the response is capped before allocation.
 */
class TrayTransport {
    fun send(
        host: InetAddress,
        port: Int,
        pairingId: ByteArray,
        key: SecretKey,
        type: String,
        mime: String,
        payload: ByteArray,
    ): SendResult {
        var socket: Socket? = null
        var watchdog: Thread? = null
        val finished = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)
        val deadlineNanos = System.nanoTime() + Protocol.WHOLE_CONNECTION_TIMEOUT_MS * 1_000_000L
        return try {
            val opened = Socket()
            socket = opened
            opened.tcpNoDelay = true
            opened.soTimeout = Protocol.IDLE_READ_TIMEOUT_MS
            watchdog = Thread {
                try {
                    Thread.sleep(Protocol.WHOLE_CONNECTION_TIMEOUT_MS.toLong())
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (!finished.get()) {
                    timedOut.set(true)
                    try {
                        opened.close()
                    } catch (_: Exception) {
                        // Ignore.
                    }
                }
            }.apply {
                isDaemon = true
                name = "tray-connection-deadline"
                start()
            }
            opened.connect(
                InetSocketAddress(host, port),
                Protocol.CONNECT_TIMEOUT_MS,
            )
            val clock = ReadClock {
                val remaining = (deadlineNanos - System.nanoTime()) / 1_000_000L
                if (remaining <= 0L) throw SocketTimeoutException("connection deadline")
                opened.soTimeout = min(Protocol.IDLE_READ_TIMEOUT_MS.toLong(), remaining)
                    .toInt()
                    .coerceAtLeast(1)
            }
            TraySession(clock).exchange(
                input = opened.getInputStream(),
                output = opened.getOutputStream(),
                pairingId = pairingId,
                key = key,
                type = type,
                mime = mime,
                payload = payload,
            )
        } catch (e: SocketTimeoutException) {
            SendResult.Failed(FailureReason.TIMEOUT, "connect_or_read_timeout")
        } catch (e: SecurityException) {
            SendResult.Failed(FailureReason.PERMISSION_DENIED, "security_exception")
        } catch (e: UnknownHostException) {
            SendResult.Failed(FailureReason.MAC_NOT_FOUND, "unknown_host")
        } catch (e: NoRouteToHostException) {
            SendResult.Failed(FailureReason.MAC_NOT_FOUND, "no_route")
        } catch (e: SocketException) {
            if (timedOut.get()) {
                SendResult.Failed(FailureReason.TIMEOUT, "connection_deadline")
            } else {
                val text = e.message?.lowercase().orEmpty()
                if (text.contains("eperm") || text.contains("permission") || text.contains("denied")) {
                    SendResult.Failed(FailureReason.PERMISSION_DENIED, "socket_permission")
                } else {
                    SendResult.Failed(FailureReason.MAC_NOT_FOUND, "socket")
                }
            }
        } catch (e: IOException) {
            if (timedOut.get()) {
                SendResult.Failed(FailureReason.TIMEOUT, "connection_deadline")
            } else {
                SendResult.Failed(FailureReason.MAC_NOT_FOUND, "io")
            }
        } catch (e: IllegalArgumentException) {
            SendResult.Failed(FailureReason.MAC_NOT_FOUND, "bad_address")
        } finally {
            finished.set(true)
            watchdog?.interrupt()
            try {
                socket?.close()
            } catch (_: Exception) {
                // Ignore.
            }
        }
    }

    fun pair(
        host: InetAddress,
        port: Int,
        offer: PairingOffer,
        phoneLabel: ByteArray,
    ): SendResult {
        val key = SecretKeySpec(offer.key.copyOf(), "HmacSHA256")
        return send(
            host = host,
            port = port,
            pairingId = offer.pairingId,
            key = key,
            type = RequestRules.TYPE_PAIR,
            mime = RequestRules.MIME_TEXT,
            payload = phoneLabel,
        )
    }

    fun pull(
        host: InetAddress,
        port: Int,
        pairingId: ByteArray,
        key: SecretKey,
    ): PullResult {
        var socket: Socket? = null
        var watchdog: Thread? = null
        val finished = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)
        val deadlineNanos = System.nanoTime() + Protocol.WHOLE_CONNECTION_TIMEOUT_MS * 1_000_000L
        return try {
            val opened = Socket()
            socket = opened
            opened.tcpNoDelay = true
            opened.soTimeout = Protocol.IDLE_READ_TIMEOUT_MS
            watchdog = Thread {
                try {
                    Thread.sleep(Protocol.WHOLE_CONNECTION_TIMEOUT_MS.toLong())
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (!finished.get()) {
                    timedOut.set(true)
                    try {
                        opened.close()
                    } catch (_: Exception) {
                        // Ignore.
                    }
                }
            }.apply {
                isDaemon = true
                name = "tray-pull-deadline"
                start()
            }
            opened.connect(
                InetSocketAddress(host, port),
                Protocol.CONNECT_TIMEOUT_MS,
            )
            val clock = ReadClock {
                val remaining = (deadlineNanos - System.nanoTime()) / 1_000_000L
                if (remaining <= 0L) throw SocketTimeoutException("connection deadline")
                opened.soTimeout = min(Protocol.IDLE_READ_TIMEOUT_MS.toLong(), remaining)
                    .toInt()
                    .coerceAtLeast(1)
            }
            TraySession(clock).pull(
                input = opened.getInputStream(),
                output = opened.getOutputStream(),
                pairingId = pairingId,
                key = key,
            )
        } catch (e: SocketTimeoutException) {
            PullResult.Failed(FailureReason.TIMEOUT, "connect_or_read_timeout")
        } catch (e: SecurityException) {
            PullResult.Failed(FailureReason.PERMISSION_DENIED, "security_exception")
        } catch (e: UnknownHostException) {
            PullResult.Failed(FailureReason.MAC_NOT_FOUND, "unknown_host")
        } catch (e: NoRouteToHostException) {
            PullResult.Failed(FailureReason.MAC_NOT_FOUND, "no_route")
        } catch (e: SocketException) {
            if (timedOut.get()) {
                PullResult.Failed(FailureReason.TIMEOUT, "connection_deadline")
            } else {
                val text = e.message?.lowercase().orEmpty()
                if (text.contains("eperm") || text.contains("permission") || text.contains("denied")) {
                    PullResult.Failed(FailureReason.PERMISSION_DENIED, "socket_permission")
                } else {
                    PullResult.Failed(FailureReason.MAC_NOT_FOUND, "socket")
                }
            }
        } catch (e: IOException) {
            if (timedOut.get()) {
                PullResult.Failed(FailureReason.TIMEOUT, "connection_deadline")
            } else {
                PullResult.Failed(FailureReason.MAC_NOT_FOUND, "io")
            }
        } catch (e: IllegalArgumentException) {
            PullResult.Failed(FailureReason.MAC_NOT_FOUND, "bad_address")
        } finally {
            finished.set(true)
            watchdog?.interrupt()
            try {
                socket?.close()
            } catch (_: Exception) {
                // Ignore.
            }
        }
    }
}
