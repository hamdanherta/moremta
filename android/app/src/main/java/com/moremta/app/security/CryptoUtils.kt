package com.moremta.app.security

import com.moremta.app.protocol.ProtocolConstants
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object CryptoUtils {
    private val secureRandom = SecureRandom()

    fun generateDeviceId9(): String {
        val value = 100_000_000 + secureRandom.nextInt(900_000_000)
        return value.toString()
    }

    fun formatDeviceId9(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        if (digits.length != 9) return raw
        return "${digits.substring(0, 3)} ${digits.substring(3, 6)} ${digits.substring(6, 9)}"
    }

    fun normalizeDeviceId9(input: String): String = input.filter { it.isDigit() }

    fun generateRandomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return bytesToHex(bytes)
    }

    fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return bytesToHex(digest)
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /**
     * Menghitung Short Authentication String (SAS) 6 digit sesuai PROTOCOL.md §4.2:
     * mac = HMAC-SHA256(key = rawBytes(certFingerprintHex), data = utf8("moremta-sas-v1|") || clientNonce || serverNonce)
     */
    fun computeSasCode(
        certFingerprintHex: String,
        clientNonceHex: String,
        serverNonceHex: String,
    ): String {
        val key = hexToBytes(certFingerprintHex)
        val prefix = "moremta-sas-v1|".toByteArray(Charsets.UTF_8)
        val cNonce = hexToBytes(clientNonceHex)
        val sNonce = hexToBytes(serverNonceHex)
        val data = ByteArray(prefix.size + cNonce.size + sNonce.size)
        System.arraycopy(prefix, 0, data, 0, prefix.size)
        System.arraycopy(cNonce, 0, data, prefix.size, cNonce.size)
        System.arraycopy(sNonce, 0, data, prefix.size + cNonce.size, sNonce.size)

        val mac = hmacSha256(key, data)
        val codeInt = (
            ((mac[0].toInt() and 0x7F) shl 24) or
                ((mac[1].toInt() and 0xFF) shl 16) or
                ((mac[2].toInt() and 0xFF) shl 8) or
                (mac[3].toInt() and 0xFF)
            ) % 1_000_000
        return codeInt.toString().padStart(6, '0')
    }

    fun formatSasCode(code: String): String {
        val digits = code.filter { it.isDigit() }.padStart(6, '0')
        return "${digits.substring(0, 3)} ${digits.substring(3, 6)}"
    }

    /**
     * PBKDF2-HMAC-SHA256 (default 210.000 iterasi, 32 byte output) sesuai PROTOCOL.md §4.3.
     */
    fun derivePasswordVerifier(
        password: String,
        saltHex: String,
        iterations: Int = ProtocolConstants.PBKDF2_ITERATIONS,
    ): ByteArray {
        val salt = hexToBytes(saltHex)
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * proof = HMAC-SHA256(key = verifier, data = utf8("moremta-auth-v1|") || serverNonce || clientNonce || certFingerprint)
     */
    fun computeAuthProofHex(
        verifier: ByteArray,
        serverNonceHex: String,
        clientNonceHex: String,
        certFingerprintHex: String,
    ): String {
        val prefix = "moremta-auth-v1|".toByteArray(Charsets.UTF_8)
        val sNonce = hexToBytes(serverNonceHex)
        val cNonce = hexToBytes(clientNonceHex)
        val certFp = hexToBytes(certFingerprintHex)
        val data = ByteArray(prefix.size + sNonce.size + cNonce.size + certFp.size)
        var pos = 0
        System.arraycopy(prefix, 0, data, pos, prefix.size); pos += prefix.size
        System.arraycopy(sNonce, 0, data, pos, sNonce.size); pos += sNonce.size
        System.arraycopy(cNonce, 0, data, pos, cNonce.size); pos += cNonce.size
        System.arraycopy(certFp, 0, data, pos, certFp.size)
        return bytesToHex(hmacSha256(verifier, data))
    }

    fun constantTimeEqualsHex(a: String, b: String): Boolean {
        val ba = a.lowercase().toByteArray(Charsets.UTF_8)
        val bb = b.lowercase().toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(ba, bb)
    }

    fun bytesToHex(bytes: ByteArray): String {
        val hexChars = CharArray(bytes.size * 2)
        val digits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Panjang hex harus genap: ${clean.length}" }
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(clean[i * 2], 16)
            val lo = Character.digit(clean[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "Karakter hex tidak valid di posisi ${i * 2}" }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
