package com.moremta.app.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

object ProtocolConstants {
    const val PROTOCOL_VERSION = 1
    const val MIN_COMPATIBLE_VERSION = 1
    const val DEFAULT_PORT = 47800
    const val DEFAULT_DISCOVERY_PORT = 47801
    const val WS_CONTROL_PATH = "/ws/control"
    const val WS_FILE_PATH = "/ws/file"
    const val PBKDF2_ITERATIONS = 210_000
    const val ACCEPT_TIMEOUT_SECONDS = 60
    const val MAX_CLIPBOARD_BYTES = 262_144
    const val FILE_CHUNK_SIZE = 65_536
    const val RELAY_BASE_URL = "https://moremta-relay.hamdanerbic.workers.dev"
}

object ErrorCodes {
    const val PROTOCOL_VERSION_MISMATCH = "ERR_PROTOCOL_VERSION_MISMATCH"
    const val AUTH_FAILED = "ERR_AUTH_FAILED"
    const val AUTH_REJECTED = "ERR_AUTH_REJECTED"
    const val AUTH_TIMEOUT = "ERR_AUTH_TIMEOUT"
    const val RATE_LIMITED = "ERR_RATE_LIMITED"
    const val HOST_BUSY = "ERR_HOST_BUSY"
    const val IP_CONNECT_DISABLED = "ERR_IP_CONNECT_DISABLED"
    const val VIEW_ONLY = "ERR_VIEW_ONLY"
    const val SCREEN_CAPTURE_UNAVAILABLE = "ERR_SCREEN_CAPTURE_UNAVAILABLE"
    const val SCREEN_LOCKED = "ERR_SCREEN_LOCKED"
    const val ACCESSIBILITY_DISABLED = "ERR_ACCESSIBILITY_DISABLED"
    const val FILE_CHECKSUM_MISMATCH = "ERR_FILE_CHECKSUM_MISMATCH"
    const val FILE_IO = "ERR_FILE_IO"
    const val INTERNAL = "ERR_INTERNAL"
}

val ProtocolJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
data class MessageEnvelope(
    val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    val type: String,
    val id: String? = null,
    val ts: Long = System.currentTimeMillis(),
    val payload: JsonElement = JsonObject(emptyMap()),
)

// --- Discovery (UDP Broadcast) ---

@Serializable
data class DiscoverReqMessage(
    val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    val type: String = "discover_req",
    val targetId: String? = null,
    val senderId: String,
    val nonce: String,
)

@Serializable
data class DiscoverResMessage(
    val v: Int = ProtocolConstants.PROTOCOL_VERSION,
    val type: String = "discover_res",
    val nonce: String,
    val id: String,
    val name: String,
    val platform: String = "android",
    val role: String = "host",
    val port: Int = ProtocolConstants.DEFAULT_PORT,
    val fp: String,
    val busy: Boolean = false,
    val ipConnectEnabled: Boolean = true,
)

// --- Handshake & Auth ---

@Serializable
data class HelloPayload(
    val clientId: String,
    val clientName: String,
    val platform: String,
    val appVersion: String,
    val connectMethod: String = "id",
    val targetId: String? = null,
    val clientNonce: String = "",
    val purpose: String = "control",
    val fileTransferToken: String? = null,
)

@Serializable
data class HelloAckPayload(
    val hostUuid: String,
    val hostId: String,
    val hostName: String,
    val platform: String = "android",
    val appVersion: String,
    val serverNonce: String = "",
    val certFingerprint: String = "",
    val isTrustedClient: Boolean = false,
    val requireSasVerification: Boolean = true,
    val viewOnly: Boolean = false,
    val supportedAuthModes: List<String> = listOf("accept_reject"),
)

@Serializable
data class AuthChallengePayload(
    val modes: List<String>,
    val passwordSalt: String? = null,
    val pbkdf2Iterations: Int = ProtocolConstants.PBKDF2_ITERATIONS,
    val acceptTimeoutSeconds: Int = ProtocolConstants.ACCEPT_TIMEOUT_SECONDS,
)

@Serializable
data class AuthRequestPayload(
    val mode: String,
    val passwordProof: String? = null,
    val rememberDevice: Boolean = false,
    val sasConfirmed: Boolean = true,
)

@Serializable
data class CapabilitiesPayload(
    val touch: Boolean = true,
    val keyboard: Boolean = true,
    val clipboard: Boolean = true,
    val fileTransfer: Boolean = true,
    val emergencyScreenshot: Boolean = true,
)

@Serializable
data class AuthAcceptPayload(
    val sessionId: String,
    val fileTransferToken: String,
    val viewOnly: Boolean = false,
    val trusted: Boolean = false,
    val capabilities: CapabilitiesPayload = CapabilitiesPayload(),
)

@Serializable
data class AuthRejectPayload(
    val reason: String,
    val retryAfterSeconds: Int = 0,
)

// --- Video & Host State ---

@Serializable
data class VideoConfigPayload(
    val codec: String = "h264",
    val format: String = "annexb",
    val width: Int,
    val height: Int,
    val rotation: Int = 0,
    val fps: Int = 30,
    val bitrateBps: Int = 2_500_000,
    val preset: String = "balanced",
)

@Serializable
data class VideoControlPayload(
    val action: String,
    val preset: String? = null,
    val targetFps: Int? = null,
    val monitorIndex: Int? = null,
    val facing: String? = null,
    val enabled: Boolean? = null,
    val source: String? = null,
)

@Serializable
data class RemoteMonitorInfo(
    val index: Int,
    val name: String,
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class MonitorsListPayload(
    val monitors: List<RemoteMonitorInfo> = emptyList(),
    val activeIndex: Int = 0,
    val privacyScreen: Boolean = false,
    val inputLocked: Boolean = false,
)

@Serializable
data class HostStatePayload(
    val screenLocked: Boolean,
    val captureActive: Boolean,
    val captureMode: String,
    val accessibilityActive: Boolean,
    val viewOnly: Boolean = false,
    val privacyScreen: Boolean = false,
    val cameraFacing: String = "back",
    val torchEnabled: Boolean = false,
    val micEnabled: Boolean = true,
    val mediaSource: String = "camera",
    val batteryPercent: Int = -1,
    val batteryCharging: Boolean = false,
    val reason: String? = null,
)

@Serializable
data class LocationUpdatePayload(
    val lat: Double,
    val lng: Double,
    val accuracyM: Float = 0f,
    val provider: String = "gps",
    val timestampMs: Long = System.currentTimeMillis(),
)

// --- Input ---

@Serializable
data class TouchPointer(
    val id: Int,
    val x: Float,
    val y: Float,
)

@Serializable
data class InputTouchPayload(
    val action: String,
    val pointerIndex: Int = 0,
    val pointers: List<TouchPointer> = emptyList(),
)

@Serializable
data class InputGesturePayload(
    val gesture: String,
    val x1: Float = 0f,
    val y1: Float = 0f,
    val x2: Float? = null,
    val y2: Float? = null,
    val durationMs: Long = 50L,
    val centerX: Float? = null,
    val centerY: Float? = null,
    val startDistance: Float? = null,
    val endDistance: Float? = null,
)

@Serializable
data class InputKeyPayload(
    val kind: String,
    val action: String? = null,
    val text: String? = null,
)

// --- Clipboard ---

@Serializable
data class ClipboardSyncPayload(
    val text: String,
)

@Serializable
data class ChatMessagePayload(
    val sender: String = "",
    val text: String = "",
    val ts: Long = 0L,
)

// --- File Transfer ---

@Serializable
data class FileOfferPayload(
    val transferId: String,
    val fileName: String,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long,
    val sha256: String,
    val chunkSize: Int = ProtocolConstants.FILE_CHUNK_SIZE,
)

@Serializable
data class FileAcceptPayload(
    val transferId: String,
    val resumeOffset: Long = 0L,
)

@Serializable
data class FileRejectPayload(
    val transferId: String,
    val reason: String = "USER_REJECTED",
)

@Serializable
data class FileProgressPayload(
    val transferId: String,
    val bytesReceived: Long,
)

@Serializable
data class FileCompletePayload(
    val transferId: String,
)

@Serializable
data class FileVerifyResultPayload(
    val transferId: String,
    val ok: Boolean,
    val computedSha256: String,
)

@Serializable
data class FileCancelPayload(
    val transferId: String,
    val reason: String = "USER_CANCELLED",
)

// --- Keepalive, Disconnect & Error ---

@Serializable
data class PingPayload(
    val seq: Long,
    val sentAtMs: Long,
)

@Serializable
data class PongPayload(
    val seq: Long,
    val echoSentAtMs: Long,
)

@Serializable
data class DisconnectPayload(
    val reason: String = "USER_DISCONNECTED",
)

@Serializable
data class ErrorPayload(
    val code: String,
    val message: String,
    val recoverable: Boolean = false,
    val retryAfterSeconds: Int? = null,
)

fun isProtocolVersionCompatible(remoteVersion: Int): Boolean {
    return remoteVersion in ProtocolConstants.MIN_COMPATIBLE_VERSION..ProtocolConstants.PROTOCOL_VERSION
}
