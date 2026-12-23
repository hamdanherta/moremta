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
import java.security.SecureRandom
import java.security.Security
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
 * Disimpan dalam berkas PKCS12 privat aplikasi agar fingerprint stabil lintas sesi (TOFU).
 */
object TlsCertificateManager {
    private const val KEY_ALIAS = "moremta-host"
    private const val KEYSTORE_FILENAME = "moremta_tls_identity.p12"

    init {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    fun getOrCreateIdentity(storageDir: File, commonName: String = "Moremta Host"): TlsIdentity {
        val ksFile = File(storageDir, KEYSTORE_FILENAME)
        val password = deriveLocalKeyStorePassword(storageDir)

        if (ksFile.exists()) {
            runCatching {
                val ks = KeyStore.getInstance("PKCS12")
                FileInputStream(ksFile).use { ks.load(it, password) }
                val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                if (cert != null && cert.notAfter.after(Date())) {
                    return TlsIdentity(
                        keyStore = ks,
                        keyAlias = KEY_ALIAS,
                        password = password,
                        certificate = cert,
                        fingerprintSha256Hex = CryptoUtils.sha256Hex(cert.encoded),
                    )
                }
            }
        }

        val identity = generateInMemoryIdentity(commonName, password)
        storageDir.mkdirs()
        FileOutputStream(ksFile).use { identity.keyStore.store(it, password) }
        return identity
    }

    fun generateInMemoryIdentity(
        commonName: String = "Moremta Host",
        password: CharArray = "moremta-local".toCharArray(),
    ): TlsIdentity {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val notBefore = Date(now - 60_000L)
        val notAfter = Date(now + 10L * 365L * 24L * 60L * 60L * 1000L)
        val serial = BigInteger(128, SecureRandom())
        val subject = X500Name("CN=$commonName, O=Moremta Local")

        val builder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            keyPair.public,
        )
        val signer = JcaContentSignerBuilder("SHA256withECDSA")
            .build(keyPair.private)
        val certHolder = builder.build(signer)
        val cert = JcaX509CertificateConverter()
            .getCertificate(certHolder)

        val ks = KeyStore.getInstance("PKCS12")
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
            seedFile.readText().trim()
        } else {
            storageDir.mkdirs()
            val fresh = CryptoUtils.generateRandomHex(24)
            seedFile.writeText(fresh)
            fresh
        }
        return seed.toCharArray()
    }
}
