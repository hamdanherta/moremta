package com.moremta.app.security

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.moremta.app.protocol.ProtocolConstants
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

data class QrConnectPayload(
    val version: Int,
    val id: String,
    val ip: String,
    val port: Int,
    val fp: String,
    val name: String,
)

/**
 * Format QR Code resmi PROTOCOL.md §7 (TIDAK PERNAH menyertakan password):
 * moremta://connect?v=1&id=482917305&ip=192.168.1.12&port=47800&fp=<64-hex>&name=Pixel%208
 */
object QrPayloadCodec {
    fun encode(payload: QrConnectPayload): String {
        val encName = URLEncoder.encode(payload.name, "UTF-8").replace("+", "%20")
        return "moremta://connect?v=${payload.version}&id=${payload.id}&ip=${payload.ip}&port=${payload.port}&fp=${payload.fp}&name=$encName"
    }

    fun decode(uriString: String): QrConnectPayload? {
        return runCatching {
            val uri = URI(uriString.trim())
            if (uri.scheme != "moremta" || uri.host != "connect") return null
            val params = (uri.rawQuery ?: "").split("&").mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null else pair.substring(0, idx) to URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            }.toMap()

            val v = params["v"]?.toIntOrNull() ?: return null
            val id = params["id"]?.filter { it.isDigit() }?.takeIf { it.length == 9 } ?: return null
            val ip = params["ip"]?.takeIf { it.isNotBlank() } ?: return null
            val port = params["port"]?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: ProtocolConstants.DEFAULT_PORT
            val fp = params["fp"]?.lowercase()?.takeIf { it.length == 64 } ?: return null
            val name = params["name"]?.ifBlank { "Moremta Device" } ?: "Moremta Device"

            QrConnectPayload(
                version = v,
                id = id,
                ip = ip,
                port = port,
                fp = fp,
                name = name,
            )
        }.getOrNull()
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }
}
