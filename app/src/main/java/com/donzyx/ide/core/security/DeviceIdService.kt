package com.donzyx.ide.core.security

import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

/**
 * Generates and persists a privacy-safe Unique Device ID (DNZ-XXXX-XXXX)
 * without reading IMEI, Build.SERIAL, or hardware MAC addresses.
 */
class DeviceIdService(
    private val getter: (String) -> String?,
    private val setter: (String, String) -> Unit,
    private val seedHint: String = ""
) {
    constructor(keystore: KeystoreManager, androidIdHash: String = "") : this(
        getter = { keystore.getString(it) },
        setter = { k, v -> keystore.putString(k, v) },
        seedHint = androidIdHash
    )

    fun getOrCreateDeviceId(): String {
        val existing = getter(KeystoreManager.KEY_DEVICE_ID)
        if (!existing.isNullOrBlank() && FORMAT_REGEX.matches(existing)) {
            return existing
        }
        val generated = generate(seedHint)
        setter(KeystoreManager.KEY_DEVICE_ID, generated)
        return generated
    }

    companion object {
        private val FORMAT_REGEX = Regex("""^DNZ-[0-9A-F]{4}-[0-9A-F]{4}$""")

        fun generate(entropyHint: String = ""): String {
            val raw = "${UUID.randomUUID()}|$entropyHint"
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
            val hex = digest.joinToString("") { "%02X".format(Locale.US, it) }
            return "DNZ-${hex.substring(0, 4)}-${hex.substring(4, 8)}"
        }

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(Locale.US, it) }
    }
}
