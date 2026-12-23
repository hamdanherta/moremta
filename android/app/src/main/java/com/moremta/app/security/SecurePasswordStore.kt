package com.moremta.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class StoredPasswordRecord(
    val saltHex: String,
    val iterations: Int,
    val verifierHex: String,
)

/**
 * Menyimpan verifier PBKDF2-HMAC-SHA256 secara terenkripsi menggunakan AES-256-GCM
 * dengan kunci di Android Keystore (tanpa EncryptedSharedPreferences yang deprecated,
 * dan tidak pernah menyimpan teks password mentah).
 */
class SecurePasswordStore(private val storageDir: File) {
    private val file = File(storageDir, "moremta_pwd.enc")

    fun hasPassword(): Boolean = loadRecord() != null

    fun setPassword(password: String) {
        require(password.length >= 8) { "Password minimal 8 karakter." }
        val saltHex = CryptoUtils.generateRandomHex(16)
        val iterations = ProtocolConstants.PBKDF2_ITERATIONS
        val verifier = CryptoUtils.derivePasswordVerifier(password, saltHex, iterations)
        val record = StoredPasswordRecord(
            saltHex = saltHex,
            iterations = iterations,
            verifierHex = CryptoUtils.bytesToHex(verifier),
        )
        val plaintext = ProtocolJson.encodeToString(record).toByteArray(Charsets.UTF_8)
        val encrypted = encryptWithKeystore(plaintext)
        storageDir.mkdirs()
        file.writeText(encrypted)
    }

    fun clearPassword() {
        if (file.exists()) file.delete()
    }

    fun loadRecord(): StoredPasswordRecord? {
        if (!file.exists()) return null
        return runCatching {
            val raw = file.readText().trim()
            val plaintext = decryptWithKeystore(raw)
            ProtocolJson.decodeFromString<StoredPasswordRecord>(plaintext.toString(Charsets.UTF_8))
        }.getOrNull()
    }

    fun verifyProof(
        proofHex: String,
        serverNonceHex: String,
        clientNonceHex: String,
        certFingerprintHex: String,
    ): Boolean {
        val record = loadRecord() ?: return false
        val verifier = CryptoUtils.hexToBytes(record.verifierHex)
        val expected = CryptoUtils.computeAuthProofHex(
            verifier = verifier,
            serverNonceHex = serverNonceHex,
            clientNonceHex = clientNonceHex,
            certFingerprintHex = certFingerprintHex,
        )
        return CryptoUtils.constantTimeEqualsHex(expected, proofHex)
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptWithKeystore(plaintext: ByteArray): String {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun decryptWithKeystore(payload: String): ByteArray {
        val parts = payload.split(":")
        require(parts.size == 2) { "Format terenkripsi tidak valid" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "moremta_password_aes256_gcm"
    }
}
