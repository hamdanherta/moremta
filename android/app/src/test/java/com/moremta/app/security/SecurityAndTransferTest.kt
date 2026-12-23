package com.moremta.app.security

import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.transfer.FileTransferManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.UUID

class SecurityAndTransferTest {

    @Test
    fun `deviceId9 always 9 digits without leading zero and formats with spaces`() {
        repeat(50) {
            val id = CryptoUtils.generateDeviceId9()
            assertEquals(9, id.length)
            assertTrue(id.all { it.isDigit() })
            assertTrue(id.first() != '0')
            val formatted = CryptoUtils.formatDeviceId9(id)
            assertEquals(11, formatted.length)
            assertEquals(id, CryptoUtils.normalizeDeviceId9(formatted))
        }
    }

    @Test
    fun `SAS 6 digit code is deterministic and detects MITM cert mismatch`() {
        val certFpA = "a".repeat(64)
        val certFpMitm = "b".repeat(64)
        val cNonce = "11".repeat(32)
        val sNonce = "22".repeat(32)

        val sasA1 = CryptoUtils.computeSasCode(certFpA, cNonce, sNonce)
        val sasA2 = CryptoUtils.computeSasCode(certFpA, cNonce, sNonce)
        val sasMitm = CryptoUtils.computeSasCode(certFpMitm, cNonce, sNonce)

        assertEquals(6, sasA1.length)
        assertEquals(sasA1, sasA2)
        assertTrue(sasA1 != sasMitm)
    }

    @Test
    fun `PBKDF2 verifier and HMAC auth proof verify correctly and reject wrong password`() {
        val salt = CryptoUtils.generateRandomHex(16)
        val sNonce = CryptoUtils.generateRandomHex(32)
        val cNonce = CryptoUtils.generateRandomHex(32)
        val certFp = CryptoUtils.sha256Hex("test-cert".toByteArray())

        val verifier = CryptoUtils.derivePasswordVerifier("rahasia1234", salt, iterations = 10_000)
        val wrongVerifier = CryptoUtils.derivePasswordVerifier("salah9999", salt, iterations = 10_000)

        val proofGood = CryptoUtils.computeAuthProofHex(verifier, sNonce, cNonce, certFp)
        val proofWrong = CryptoUtils.computeAuthProofHex(wrongVerifier, sNonce, cNonce, certFp)

        assertEquals(64, proofGood.length)
        assertTrue(CryptoUtils.constantTimeEqualsHex(proofGood, proofGood))
        assertFalse(CryptoUtils.constantTimeEqualsHex(proofGood, proofWrong))
    }

    @Test
    fun `rate limiter blocks after 5 failures per device and globally then resets after 5 min`() {
        var now = 1_000_000L
        val limiter = AuthRateLimiter(maxFailures = 5, lockoutDurationMs = 300_000L, clockMs = { now })

        repeat(4) {
            assertEquals(0, limiter.recordFailure("client-1", "192.168.1.10"))
        }
        val locked = limiter.recordFailure("client-1", "192.168.1.10")
        assertTrue(locked in 299..300)

        // Penyerang ganti IP & ID tetap terblokir oleh bucket global
        assertTrue(limiter.checkRetryAfterSeconds("client-2", "192.168.1.99") > 0)

        // Setelah 5 menit, blokir terbuka
        now += 300_001L
        assertEquals(0, limiter.checkRetryAfterSeconds("client-1", "192.168.1.10"))
    }

    @Test
    fun `TLS ECDSA P-256 self-signed cert generates valid 64-hex SHA256 fingerprint`() {
        val identity = TlsCertificateManager.generateInMemoryIdentity("Moremta Test")
        assertEquals(64, identity.fingerprintSha256Hex.length)
        assertNotNull(identity.certificate)
        assertTrue(identity.keyStore.containsAlias(identity.keyAlias))
    }

    @Test
    fun `QR payload codec roundtrips without password`() {
        val fp = "0123456789abcdef".repeat(4)
        val original = QrConnectPayload(1, "482917305", "192.168.1.25", 47800, fp, "Pixel 8 Pro")
        val uri = QrPayloadCodec.encode(original)
        assertFalse(uri.contains("password", ignoreCase = true))
        val decoded = QrPayloadCodec.decode(uri)
        assertEquals(original, decoded)
    }

    @Test
    fun `HostWebSocketServer starts TLS WSS and responds to hello over real socket`() {
        val tempDir = Files.createTempDirectory("moremta_wss_test").toFile()
        val store = com.moremta.app.data.MoremtaStore(tempDir)
        val pwdStore = SecurePasswordStore(tempDir)
        val ftMgr = FileTransferManager(tempDir)
        val identity = TlsCertificateManager.getOrCreateIdentity(tempDir, "Test Phone")
        val testPort = 47891

        val server = com.moremta.app.server.HostWebSocketServer(
            port = testPort,
            tlsIdentity = identity,
            store = store,
            passwordStore = pwdStore,
            fileTransferManager = ftMgr,
            callbacks = object : com.moremta.app.server.HostServerCallbacks {
                override fun getVideoConfig() = null
                override fun getCachedConfigPacket() = null
                override fun isAccessibilityActive() = true
                override fun isCaptureActive() = true
                override fun getCaptureMode() = "mediaprojection"
                override fun onPendingAuthRequest(prompt: com.moremta.app.server.PendingAuthPrompt) {
                    prompt.decision.complete(true)
                }
                override fun onAuthPromptDismissed() {}
                override fun onPendingFileOffer(prompt: com.moremta.app.server.PendingFileOfferPrompt) {
                    prompt.decision.complete(true)
                }
                override fun onClientConnected(clientName: String, clientIp: String, clientId: String) {}
                override fun onClientDisconnected(reason: String) {}
                override fun onRequestKeyFrame() {}
                override fun onVideoPresetChanged(preset: String, targetFps: Int?) {}
                override fun onVideoPauseChanged(paused: Boolean) {}
                override fun onGestureInput(gesture: com.moremta.app.protocol.InputGesturePayload) = true
                override fun onTouchInput(touch: com.moremta.app.protocol.InputTouchPayload) = true
                override fun onKeyInput(key: com.moremta.app.protocol.InputKeyPayload) = true
                override fun onClipboardReceived(text: String) {}
            },
        )

        try {
            server.start()
            val latch = java.util.concurrent.CountDownLatch(1)
            var receivedHelloAck = false
            var observedFp = ""

            val tm = object : javax.net.ssl.X509TrustManager {
                override fun checkClientTrusted(c: Array<out java.security.cert.X509Certificate>?, a: String?) {}
                override fun checkServerTrusted(c: Array<out java.security.cert.X509Certificate>?, a: String?) {
                    c?.firstOrNull()?.let { observedFp = CryptoUtils.sha256Hex(it.encoded) }
                }
                override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = emptyArray()
            }
            val sslCtx = javax.net.ssl.SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(tm), java.security.SecureRandom())
            }
            val client = okhttp3.OkHttpClient.Builder()
                .sslSocketFactory(sslCtx.socketFactory, tm)
                .hostnameVerifier { _, _ -> true }
                .build()

            val ws = client.newWebSocket(
                okhttp3.Request.Builder().url("wss://127.0.0.1:$testPort/ws/control").build(),
                object : okhttp3.WebSocketListener() {
                    override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                        val hello = """{"v":1,"type":"hello","id":"1","ts":1,"payload":{"clientId":"c1","clientName":"WinTest","platform":"windows","appVersion":"1.0.0","connectMethod":"id","clientNonce":"${"11".repeat(32)}","purpose":"control"}}"""
                        webSocket.send(hello)
                    }
                    override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
                        if (text.contains("\"hello_ack\"")) {
                            receivedHelloAck = true
                            latch.countDown()
                        }
                    }
                },
            )

            assertTrue("Harus menerima hello_ack lewat WSS", latch.await(5, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue(receivedHelloAck)
            assertEquals(identity.fingerprintSha256Hex, observedFp)
            ws.close(1000, "done")
            client.dispatcher.executorService.shutdown()
        } finally {
            server.stop()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `MoremtaStore initializes cleanly on fresh install without NPE`() {
        val tempDir = Files.createTempDirectory("moremta_store_test").toFile()
        try {
            val store = com.moremta.app.data.MoremtaStore(tempDir)
            assertEquals(9, store.state.value.deviceId9.length)
            val newId = store.regenerateDeviceId9()
            assertEquals(newId, store.state.value.deviceId9)
            assertTrue(File(tempDir, "moremta_state.json").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `binary file chunk codec and FileTransferManager SHA256 verification and resume work`() {
        val tempDir = Files.createTempDirectory("moremta_ft_test").toFile()
        try {
            val mgr = FileTransferManager(tempDir)
            val content = "Halo Moremta transfer file aman SHA-256! ".repeat(500).toByteArray()
            val expectedSha = CryptoUtils.sha256Hex(content)
            val transferId = UUID.randomUUID()
            val offer = com.moremta.app.protocol.FileOfferPayload(
                transferId = transferId.toString(),
                fileName = "dokumen_uji.txt",
                mimeType = "text/plain",
                sizeBytes = content.size.toLong(),
                sha256 = expectedSha,
            )

            assertEquals(0L, mgr.acceptIncoming(offer))
            val mid = content.size / 2
            val pkt1 = BinaryFrameCodec.encodeFileChunk(transferId, 0L, content.copyOfRange(0, mid))
            val dec1 = BinaryFrameCodec.decodeFileChunk(pkt1)
            assertEquals(transferId, dec1.transferId)
            assertEquals(0L, dec1.offset)
            assertEquals(mid.toLong(), mgr.handleIncomingChunk(dec1))

            val pkt2 = BinaryFrameCodec.encodeFileChunk(transferId, mid.toLong(), content.copyOfRange(mid, content.size))
            val dec2 = BinaryFrameCodec.decodeFileChunk(pkt2)
            assertEquals(content.size.toLong(), mgr.handleIncomingChunk(dec2))

            val (ok, computedSha) = mgr.finalizeIncoming(transferId.toString())
            assertTrue(ok)
            assertEquals(expectedSha, computedSha)

            val saved = File(tempDir, "dokumen_uji.txt")
            assertTrue(saved.exists())
            assertArrayEquals(content, saved.readBytes())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
