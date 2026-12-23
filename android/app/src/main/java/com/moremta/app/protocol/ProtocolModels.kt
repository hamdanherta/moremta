package com.moremta.app.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

object ProtocolConstants {
    const val PROTOCOL_VERSION = 1
    const val MIN_COMPATIBLE_VERSION = 1
    const val DEFAULT_PORT = 47800
    const val WS_CONTROL_PATH = "/ws/control"
}

object ErrorCodes {
    const val PROTOCOL_VERSION_MISMATCH = "ERR_PROTOCOL_VERSION_MISMATCH"
    const val HOST_BUSY = "ERR_HOST_BUSY"
    const val ACCESSIBILITY_DISABLED = "ERR_ACCESSIBILITY_DISABLED"
    const val SCREEN_CAPTURE_UNAVAILABLE = "ERR_SCREEN_CAPTURE_UNAVAILABLE"
    const val SCREEN_LOCKED = "ERR_SCREEN_LOCKED"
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

@Serializable
data class HelloPayload(
    val clientId: String,
    val clientName: String,
    val platform: String,
    val appVersion: String,
    val connectMethod: String = "ip",
    val targetId: String? = null,
    val clientNonce: String? = null,
    val purpose: String = "control",
)

@Serializable
data class HelloAckPayload(
    val hostUuid: String,
    val hostId: String,
    val hostName: String,
    val platform: String = "android",
    val appVersion: String,
    val viewOnly: Boolean = false,
    val pocUnencrypted: Boolean = true,
)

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
)

@Serializable
data class HostStatePayload(
    val screenLocked: Boolean,
    val captureActive: Boolean,
    val captureMode: String,
    val accessibilityActive: Boolean,
    val viewOnly: Boolean = false,
    val reason: String? = null,
)

@Serializable
data class InputGesturePayload(
    val gesture: String,
    val x1: Float,
    val y1: Float,
    val x2: Float? = null,
    val y2: Float? = null,
    val durationMs: Long = 50L,
)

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
)

fun isProtocolVersionCompatible(remoteVersion: Int): Boolean {
    return remoteVersion in ProtocolConstants.MIN_COMPATIBLE_VERSION..ProtocolConstants.PROTOCOL_VERSION
}
