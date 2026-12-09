package dev.febry.tray.protocol

data class PairingOffer(
    val macId: ByteArray,
    val pairingId: ByteArray,
    val key: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PairingOffer) return false
        return macId.contentEquals(other.macId) &&
            pairingId.contentEquals(other.pairingId) &&
            key.contentEquals(other.key)
    }

    override fun hashCode(): Int {
        var result = macId.contentHashCode()
        result = 31 * result + pairingId.contentHashCode()
        result = 31 * result + key.contentHashCode()
        return result
    }

    fun wipe() {
        key.fill(0)
    }
}

/**
 * Strict parser for `tray://pair?v=1&mac=<b64url>&pid=<b64url>&k=<b64url>`.
 * Only the in-app scanner may call this; no Android deep link is registered.
 */
object PairingUri {
    const val MAX_URI_BYTES = 512
    private const val PREFIX = "tray://pair?"

    fun parse(raw: String): PairingOffer {
        if (raw.isEmpty() || raw.length > MAX_URI_BYTES) fail("size")
        if (raw.toByteArray(Protocol.UTF_8).size > MAX_URI_BYTES) fail("size")
        if (raw.any { it.code < 0x21 || it.code > 0x7e }) fail("chars")
        if (!raw.startsWith(PREFIX)) fail("scheme")
        val query = raw.substring(PREFIX.length)
        if (query.contains('#')) fail("fragment")

        val values = LinkedHashMap<String, String>()
        for (part in query.split('&')) {
            if (part.isEmpty()) fail("query")
            val eq = part.indexOf('=')
            if (eq <= 0 || eq != part.lastIndexOf('=') || eq == part.length - 1) fail("query")
            val key = part.substring(0, eq)
            val value = part.substring(eq + 1)
            if (key !in setOf("v", "mac", "pid", "k")) fail("key")
            if (values.put(key, value) != null) fail("duplicate")
        }
        if (values.keys != setOf("v", "mac", "pid", "k")) fail("missing")
        if (values["v"] != "1") fail("version")

        val mac = decode("mac", values.getValue("mac"), Protocol.PAIRING_ID_BYTES)
        val pid = decode("pid", values.getValue("pid"), Protocol.PAIRING_ID_BYTES)
        val key = decode("k", values.getValue("k"), Protocol.PAIRING_KEY_BYTES)
        return PairingOffer(mac, pid, key)
    }

    fun encode(offer: PairingOffer): String {
        require(offer.macId.size == Protocol.PAIRING_ID_BYTES)
        require(offer.pairingId.size == Protocol.PAIRING_ID_BYTES)
        require(offer.key.size == Protocol.PAIRING_KEY_BYTES)
        return buildString {
            append(PREFIX)
            append("v=1")
            append("&mac=").append(Base64Url.encode(offer.macId))
            append("&pid=").append(Base64Url.encode(offer.pairingId))
            append("&k=").append(Base64Url.encode(offer.key))
        }
    }

    private fun decode(name: String, value: String, size: Int): ByteArray {
        if (value.length > 128) fail("value_size")
        return Base64Url.decode(value, size) ?: fail("$name")
    }

    private fun fail(why: String): Nothing =
        throw ProtocolException(FailureReason.INVALID_PAIRING_CODE, "pairing_uri_$why")
}
