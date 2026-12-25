package com.moremta.app.util

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.moremta.app.protocol.ProtocolJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    val browser_download_url: String = "",
    val size: Long = 0L,
)

@Serializable
private data class GitHubReleaseDto(
    val tag_name: String = "",
    val name: String = "",
    val body: String = "",
    val html_url: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

data class AndroidUpdateInfo(
    val ok: Boolean,
    val currentVersion: String,
    val latestVersion: String,
    val hasUpdate: Boolean,
    val releaseName: String = "",
    val releaseNotes: String = "",
    val downloadUrl: String? = null,
    val assetName: String? = null,
    val errorMessage: String? = null,
)

object GitHubUpdater {
    private const val REPO = "hamdanherta/moremta"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    fun compareSemver(a: String, b: String): Int {
        val pa = a.removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.removePrefix("v").removePrefix("V").split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0..2) {
            val diff = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    suspend fun checkLatestRelease(currentVersion: String): AndroidUpdateInfo = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$REPO/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Moremta-Android/$currentVersion")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext AndroidUpdateInfo(
                        ok = false,
                        currentVersion = currentVersion,
                        latestVersion = currentVersion,
                        hasUpdate = false,
                        errorMessage = if (res.code == 404) "Belum ada rilis GitHub." else "HTTP ${res.code}",
                    )
                }
                val bodyStr = res.body?.string().orEmpty()
                val dto = ProtocolJson.decodeFromString<GitHubReleaseDto>(bodyStr)
                val latest = dto.tag_name.removePrefix("v").removePrefix("V").ifBlank { currentVersion }
                val apkAsset = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                AndroidUpdateInfo(
                    ok = true,
                    currentVersion = currentVersion,
                    latestVersion = latest,
                    hasUpdate = compareSemver(latest, currentVersion) > 0,
                    releaseName = dto.name.ifBlank { "v$latest" },
                    releaseNotes = dto.body.take(400),
                    downloadUrl = apkAsset?.browser_download_url,
                    assetName = apkAsset?.name ?: "Moremta.apk",
                )
            }
        } catch (e: Exception) {
            AndroidUpdateInfo(
                ok = false,
                currentVersion = currentVersion,
                latestVersion = currentVersion,
                hasUpdate = false,
                errorMessage = "Tidak ada koneksi internet atau GitHub tidak dapat dijangkau (${e.message}).",
            )
        }
    }

    fun enqueueApkDownload(context: Context, url: String, fileName: String): Boolean {
        return runCatching {
            val dm = context.getSystemService(DownloadManager::class.java) ?: return false
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("Mengunduh Pembaruan Moremta")
                .setDescription(fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .setMimeType("application/vnd.android.package-archive")
            dm.enqueue(request)
            true
        }.getOrDefault(false)
    }
}
