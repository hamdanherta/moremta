package com.moremta.app.security

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Provider
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date

data class TlsIdentity(
    val keyStore: KeyStore,
    val keyAlias: String,
    val password: CharArray,
    val certificate: X509Certificate,
    val fingerprintSha256Hex: String,
)

/**
 * Mengelola pasangan kunci ECDSA P-256 (secp256r1) dan sertifikat X.509 self-signed lokal.
 * Menggunakan instance BouncyCastleProvider terisolasi (tanpa mengubah provider global Android "BC")
 * agar kompatibel penuh di Android 10–16 (API 29–36) dan JVM unit test.
 */
object TlsCertificateManager {
    private const val KEY_ALIAS = "moremta-host"
    private const val KEYSTORE_FILENAME = "moremta_tls_identity.p12"

    // Instance terisolasi agar tidak bentrok dengan provider sistem "BC" milik Android
    private val bcProvider: Provider by lazy { BouncyCastleProvider() }

    fun getOrCreateIdentity(storageDir: File, commonName: String = "Moremta Host"): TlsIdentity {
        val ksFile = File(storageDir, KEYSTORE_FILENAME)
        val password = deriveLocalKeyStorePassword(storageDir)

        if (ksFile.exists()) {
            val loaded = runCatching {
                val ks = KeyStore.getInstance("PKCS12", bcProvider)
                FileInputStream(ksFile).use { ks.load(it, password) }
                val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                if (cert != null && cert.notAfter.after(Date())) {
                    TlsIdentity(
                        keyStore = ks,
                        keyAlias = KEY_ALIAS,
                        password = password,
                        certificate = cert,
                        fingerprintSha256Hex = CryptoUtils.sha256Hex(cert.encoded),
                    )
                } else {
                    null
                }
            }.getOrNull()
            if (loaded != null) return loaded
            runCatching { ksFile.delete() }
        }

        val identity = generateInMemoryIdentity(commonName, password)
        runCatching {
            storageDir.mkdirs()
            FileOutputStream(ksFile).use { identity.keyStore.store(it, password) }
        }
        return identity
    }

    fun generateInMemoryIdentity(
        commonName: String = "Moremta Host",
        password: CharArray = "moremta-local".toCharArray(),
    ): TlsIdentity {
        val safeCn = commonName.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifBlank { "Moremta Host" }
        val (keyPair, sigAlg) = try {
            val kpg = KeyPairGenerator.getInstance("EC", bcProvider)
            kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
            kpg.generateKeyPair() to "SHA256withECDSA"
        } catch (_: Exception) {
            val kpg = KeyPairGenerator.getInstance("RSA", bcProvider)
            kpg.initialize(2048, SecureRandom())
            kpg.generateKeyPair() to "SHA256withRSA"
        }

        val now = System.currentTimeMillis()
        val notBefore = Date(now - 60_000L)
        val notAfter = Date(now + 10L * 365L * 24L * 60L * 60L * 1000L)
        val serial = BigInteger(128, SecureRandom())
        val subject = X500Name("CN=$safeCn, O=Moremta Local")

        val builder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            keyPair.public,
        )
        val signer = JcaContentSignerBuilder(sigAlg)
            .setProvider(bcProvider)
            .build(keyPair.private)
        val certHolder = builder.build(signer)
        val cert = JcaX509CertificateConverter()
            .setProvider(bcProvider)
            .getCertificate(certHolder)

        val ks = KeyStore.getInstance("PKCS12", bcProvider)
        ks.load(null, password)
        ks.setKeyEntry(KEY_ALIAS, keyPair.private, password, arrayOf(cert))

        return TlsIdentity(
            keyStore = ks,
            keyAlias = KEY_ALIAS,
            password = password,
            certificate = cert,
            fingerprintSha256Hex = CryptoUtils.sha256Hex(cert.encoded),
        )
    }

    private fun deriveLocalKeyStorePassword(storageDir: File): CharArray {
        val seedFile = File(storageDir, ".moremta_ks_seed")
        val seed = if (seedFile.exists()) {
            runCatching { seedFile.readText().trim() }.getOrNull().orEmpty()
        } else {
            ""
        }
        val finalSeed = if (seed.isNotBlank()) {
            seed
        } else {
            val fresh = CryptoUtils.generateRandomHex(24)
            runCatching {
                storageDir.mkdirs()
                seedFile.writeText(fresh)
            }
            fresh
        }
        return finalSeed.toCharArray()
    }
}
