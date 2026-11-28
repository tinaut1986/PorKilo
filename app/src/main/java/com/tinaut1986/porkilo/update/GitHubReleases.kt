package com.tinaut1986.porkilo.update

import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object GitHubReleases {
    private const val RELEASES_URL = "https://api.github.com/repos/tinaut1986/PorKilo/releases?per_page=30"
    private const val TIMEOUT_MS = 15_000

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "PorKilo-Android")
        }

    /** Blocking; call from a background dispatcher. */
    fun fetchReleases(): List<ReleaseInfo> {
        val connection = open(RELEASES_URL)
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            val json = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            return (0 until json.length()).map { index ->
                val release = json.getJSONObject(index)
                val assets = release.optJSONArray("assets") ?: JSONArray()
                val apk = (0 until assets.length())
                    .map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                ReleaseInfo(
                    tag = release.optString("tag_name"),
                    isPrerelease = release.optBoolean("prerelease"),
                    isDraft = release.optBoolean("draft"),
                    apkUrl = apk?.optString("browser_download_url")?.takeIf { it.isNotBlank() },
                    apkSize = apk?.optLong("size") ?: 0L,
                    body = release.optString("body")
                )
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Blocking download to [target]; [onProgress] receives 0..1, or -1 when the size is unknown. */
    fun download(url: String, expectedSize: Long, target: File, onProgress: (Float) -> Unit) {
        target.parentFile?.mkdirs()
        val partial = File(target.path + ".part")
        val connection = open(url)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            val total = connection.contentLength.toLong().takeIf { it > 0 } ?: expectedSize
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    var lastReported = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) {
                            val percent = (written * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress(written.toFloat() / total)
                            }
                        } else {
                            onProgress(-1f)
                        }
                    }
                    if (expectedSize > 0 && written != expectedSize) {
                        throw IOException("Incomplete download: $written of $expectedSize bytes")
                    }
                }
            }
            target.delete()
            if (!partial.renameTo(target)) throw IOException("Cannot move ${partial.name}")
        } finally {
            connection.disconnect()
            partial.delete()
        }
    }
}
