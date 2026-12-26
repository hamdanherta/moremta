package com.moremta.app.data

import android.os.Build
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import com.moremta.app.security.CryptoUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

@Serializable
data class TrustedClient(
    val clientId: String,
    val clientName: String,
    val platform: String = "windows",
    val trustedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class TrustedHost(
    val hostUuid: String,
    val hostId: String,
    val hostName: String,
    val certFingerprint: String,
    val lastIp: String,
    val port: Int = ProtocolConstants.DEFAULT_PORT,
    val pairedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class ConnectionHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val remoteName: String,
    val remoteId: String,
    val remoteIp: String,
    val port: Int,
    val direction: String, // "incoming" | "outgoing"
    val timestampMs: Long = System.currentTimeMillis(),
    val durationSeconds: Long = 0L,
    val status: String = "connected",
)

@Serializable
data class AppSettings(
    // 1. Umum
    val deviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Device" },
    val language: String = "id", // "id" | "en"
    val theme: String = "dark", // "light" | "dark" | "system"
    val keepScreenOnStandby: Boolean = true,
    val hideFromRecents: Boolean = true,
    // 2. Keamanan
    val requireAcceptReject: Boolean = true,
    val passwordEnabled: Boolean = false,
    val passwordAutoApprove: Boolean = true,
    val viewOnlyDefault: Boolean = false,
    val allowIpConnect: Boolean = true,
    // 3. Tampilan & Video / Kelancaran (dikunci tertinggi stabil 60 FPS+)
    val videoPreset: String = "default",
    val networkProfile: String = "lan_smooth",
    val adaptiveBitrate: Boolean = true,
    val enableEmergencyScreenshot: Boolean = true,
    val showPerformanceMetrics: Boolean = true,
    // 4. Kontrol & Input
    val showTouchFeedback: Boolean = true,
    val allowKeyboardInput: Boolean = true,
    // 5. Jaringan
    val tcpPort: Int = ProtocolConstants.DEFAULT_PORT,
    val udpDiscoveryPort: Int = ProtocolConstants.DEFAULT_DISCOVERY_PORT,
    val enableMdns: Boolean = true,
    val enableUdpFallback: Boolean = true,
    // 6. Transfer File
    val autoAcceptTrustedFiles: Boolean = false,
    val downloadSubfolder: String = "Moremta",
    val downloadTreeUri: String = "",
    // 7. Keamanan PIN ID & Onboarding (v3.7.0)
    val idPinHash: String = "",
    val onboardingCompleted: Boolean = false,
)

@Serializable
data class SavedDevice(
    val deviceId9: String,
    val name: String,
    val lastIp: String,
    val port: Int = ProtocolConstants.DEFAULT_PORT,
    val platform: String = "windows",
    val avatar: String = "", // "" | "tpl:<id>" | "data:image/jpeg;base64,..."
    val lastConnectedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class PersistedAppState(
    val hostUuid: String = UUID.randomUUID().toString(),
    val deviceId9: String = CryptoUtils.generateDeviceId9(),
    val settings: AppSettings = AppSettings(),
    val savedDevices: List<SavedDevice> = emptyList(),
    val trustedClients: List<TrustedClient> = emptyList(),
    val trustedHosts: List<TrustedHost> = emptyList(),
    val history: List<ConnectionHistoryEntry> = emptyList(),
)

class MoremtaStore(private val storageDir: File) {
    private val file = File(storageDir, "moremta_state.json")
    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<PersistedAppState> = _state.asStateFlow()

    private val logLock = Any()
    private val safeLogs = ArrayDeque<String>()

    private fun loadInitial(): PersistedAppState {
        if (file.exists()) {
            val loaded = runCatching {
                ProtocolJson.decodeFromString<PersistedAppState>(file.readText())
            }.getOrNull()
            if (loaded != null) {
                return loaded.copy(
                    settings = loaded.settings.copy(
                        videoPreset = "default",
                        networkProfile = "lan_smooth",
                    ),
                )
            }
        }
        val fresh = PersistedAppState()
        writeToDisk(fresh)
        return fresh
    }

    @Synchronized
    private fun save(next: PersistedAppState) {
        _state.value = next
        writeToDisk(next)
    }

    private fun writeToDisk(next: PersistedAppState) {
        runCatching {
            storageDir.mkdirs()
            file.writeText(ProtocolJson.encodeToString(next))
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = _state.value
        save(current.copy(settings = transform(current.settings)))
    }

    fun upsertSavedDevice(device: SavedDevice) {
        val cleanId = CryptoUtils.normalizeDeviceId9(device.deviceId9)
        if (cleanId.isBlank()) return
        val current = _state.value
        val existing = current.savedDevices.firstOrNull { it.deviceId9 == cleanId }
        val merged = SavedDevice(
            deviceId9 = cleanId,
            name = existing?.name?.takeIf { it.isNotBlank() } ?: device.name.ifBlank { "Perangkat $cleanId" },
            lastIp = device.lastIp.ifBlank { existing?.lastIp.orEmpty() },
            port = device.port,
            platform = device.platform.ifBlank { existing?.platform ?: "windows" },
            avatar = existing?.avatar?.takeIf { it.isNotBlank() } ?: device.avatar,
            lastConnectedAtMs = System.currentTimeMillis(),
        )
        val rest = current.savedDevices.filterNot { it.deviceId9 == cleanId }
        save(current.copy(savedDevices = listOf(merged) + rest))
    }

    fun renameSavedDevice(deviceId9: String, newName: String) {
        val cleanId = CryptoUtils.normalizeDeviceId9(deviceId9)
        val trimmed = newName.trim()
        if (cleanId.isBlank() || trimmed.isBlank()) return
        val current = _state.value
        save(
            current.copy(
                savedDevices = current.savedDevices.map {
                    if (it.deviceId9 == cleanId) it.copy(name = trimmed) else it
                },
            ),
        )
    }

    fun updateSavedDeviceProfile(deviceId9: String, newName: String, avatar: String) {
        val cleanId = CryptoUtils.normalizeDeviceId9(deviceId9)
        val trimmed = newName.trim()
        if (cleanId.isBlank() || trimmed.isBlank()) return
        val current = _state.value
        save(
            current.copy(
                savedDevices = current.savedDevices.map {
                    if (it.deviceId9 == cleanId) it.copy(name = trimmed, avatar = avatar) else it
                },
            ),
        )
    }

    fun deleteSavedDevice(deviceId9: String) {
        val cleanId = CryptoUtils.normalizeDeviceId9(deviceId9)
        val current = _state.value
        save(current.copy(savedDevices = current.savedDevices.filterNot { it.deviceId9 == cleanId }))
    }

    fun regenerateDeviceId9(): String {
        val newId = CryptoUtils.generateDeviceId9()
        save(_state.value.copy(deviceId9 = newId))
        appendLog("ID 9 digit diperbarui ke ${CryptoUtils.formatDeviceId9(newId)}")
        return newId
    }

    fun isClientTrusted(clientId: String): Boolean {
        return _state.value.trustedClients.any { it.clientId == clientId }
    }

    fun trustClient(client: TrustedClient) {
        val current = _state.value
        val filtered = current.trustedClients.filterNot { it.clientId == client.clientId }
        save(current.copy(trustedClients = listOf(client) + filtered))
        appendLog("Perangkat controller dipercaya: ${client.clientName}")
    }

    fun revokeTrustedClient(clientId: String) {
        val current = _state.value
        save(current.copy(trustedClients = current.trustedClients.filterNot { it.clientId == clientId }))
    }

    /**
     * Memeriksa TOFU sertifikat Host:
     * - null = host belum pernah dikenal (perlu verifikasi SAS 6 digit)
     * - true = dikenal & fingerprint cocok
     * - false = dikenal tetapi fingerprint BERUBAH (peringatan MITM!)
     */
    fun verifyHostTofu(hostUuid: String, certFingerprint: String): Boolean? {
        val existing = _state.value.trustedHosts.firstOrNull { it.hostUuid == hostUuid } ?: return null
        return existing.certFingerprint.equals(certFingerprint, ignoreCase = true)
    }

    fun saveTrustedHost(host: TrustedHost) {
        val current = _state.value
        val filtered = current.trustedHosts.filterNot { it.hostUuid == host.hostUuid }
        save(current.copy(trustedHosts = listOf(host) + filtered))
    }

    fun revokeTrustedHost(hostUuid: String) {
        val current = _state.value
        save(current.copy(trustedHosts = current.trustedHosts.filterNot { it.hostUuid == hostUuid }))
    }

    fun addHistory(entry: ConnectionHistoryEntry) {
        val current = _state.value
        save(current.copy(history = (listOf(entry) + current.history).take(50)))
    }

    fun clearHistory() {
        save(_state.value.copy(history = emptyList()))
    }

    fun appendLog(message: String) {
        val sanitized = message
            .replace(Regex("password\\s*[=:]\\s*\\S+", RegexOption.IGNORE_CASE), "password=[REDACTED]")
            .replace(Regex("proof\\s*[=:]\\s*\\S+", RegexOption.IGNORE_CASE), "proof=[REDACTED]")
        val line = "[${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())}] $sanitized"
        synchronized(logLock) {
            safeLogs.addLast(line)
            while (safeLogs.size > 300) safeLogs.removeFirst()
        }
    }

    fun exportSafeLogs(): String = synchronized(logLock) {
        safeLogs.joinToString("\n")
    }

    companion object {
        @Volatile
        private var instance: MoremtaStore? = null

        fun getInstance(storageDir: File): MoremtaStore {
            return instance ?: synchronized(this) {
                instance ?: MoremtaStore(storageDir).also { instance = it }
            }
        }
    }
}
