package dev.febry.tray.protocol

/**
 * UDP broadcast fallback discovery, used when client-to-client multicast is
 * filtered on the local network. Carries only public discovery data; pairing
 * still authenticates with the QR key before anything is trusted.
 */
object DiscoveryProtocol {
    const val PORT = 42424
    const val REQUEST = "TRAY-DISCOVER 1"
    const val MAX_PACKET_BYTES = 128

    data class Beacon(
        val port: Int,
        val macId: ByteArray,
    )

    fun requestBytes(): ByteArray = REQUEST.toByteArray(Protocol.UTF_8)

    fun serviceName(macId: ByteArray): String {
        require(macId.size == Protocol.PAIRING_ID_BYTES) { "macId size" }
        return "Tray-" + Hex.encode(macId.copyOfRange(0, 2))
    }

    fun parseResponse(bytes: ByteArray, length: Int = bytes.size): Beacon? {
        if (length !in 1..MAX_PACKET_BYTES || length > bytes.size) return null
        for (i in 0 until length) {
            val value = bytes[i].toInt() and 0xff
            if (value < 0x20 || value > 0x7e) return null
        }
        val text = String(bytes, 0, length, Protocol.UTF_8)
        val parts = text.split(' ')
        if (parts.size != 4) return null
        if (parts[0] != "TRAY-HERE" || parts[1] != "1") return null
        val portToken = parts[2]
        if (portToken.isEmpty() || portToken.length > 5 || !portToken.all { it in '0'..'9' }) return null
        val port = portToken.toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        val macId = Base64Url.decode(parts[3], Protocol.PAIRING_ID_BYTES) ?: return null
        return Beacon(port = port, macId = macId)
    }
}
