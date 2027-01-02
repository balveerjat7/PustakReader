package com.pustak.reader.data.update

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val latestVersionName: String,
    val latestTag: String,
    val releaseUrl: String,
    val apkUrl: String?,
    val notes: String
)

object AppUpdateChecker {
    private const val RELEASES_URL = "https://api.github.com/repos/balveerjat7/PustakReader/releases/latest"

    suspend fun checkForUpdate(context: Context): AppUpdateInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PustakReader-UpdateCheck")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name").trim()
                val latestName = tag.removePrefix("v").ifBlank { json.optString("name").removePrefix("PustakReader ").trim() }
                val releaseUrl = json.optString("html_url").ifBlank { "https://github.com/balveerjat7/PustakReader/releases/latest" }
                val notes = json.optString("body").take(500)
                val assets = json.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name")
                        val url = a.optString("browser_download_url")
                        if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                            apkUrl = url
                            break
                        }
                    }
                }
                if (latestName.isBlank()) return@runCatching null
                val current = currentVersionName(context)
                if (isNewerVersion(latestName, current)) {
                    AppUpdateInfo(latestName, tag, releaseUrl, apkUrl, notes)
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    fun currentVersionName(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            val info = if (android.os.Build.VERSION.SDK_INT >= 33) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION") pm.getPackageInfo(pkg, 0)
            }
            info.versionName ?: "0.0.0"
        }.getOrDefault("0.0.0")
    }

    internal fun isNewerVersion(latest: String, current: String): Boolean {
        fun parse(v: String): List<Int> = v.removePrefix("v").trim().split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        val l = parse(latest)
        val c = parse(current)
        val max = maxOf(l.size, c.size, 3)
        for (i in 0 until max) {
            val lv = l.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (lv != cv) return lv > cv
        }
        return false
    }
}
