package com.gemini.purplereader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String,
)

object AppUpdater {
    const val DEFAULT_MANIFEST_URL = "https://114514hi-joy.github.io/downloads/purpleread-version.json"
    const val AUTHOR_SITE = "https://114514hi-joy.github.io/"

    fun currentVersionCode(ctx: Context): Int {
        return try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else @Suppress("DEPRECATION") pi.versionCode
        } catch (_: Throwable) {
            1
        }
    }

    fun currentVersionName(ctx: Context): String {
        return try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "2.0.0"
        } catch (_: Throwable) {
            "2.0.0"
        }
    }

    /**
     * Checks either:
     * 1) Custom JSON: {"versionCode": 3, "versionName": "2.1.0", "apkUrl": "https://...", "changelog": "..."}
     * 2) GitHub Releases latest API JSON (assets[i].browser_download_url ending in .apk)
     */
    fun checkUpdate(ctx: Context, feedUrl: String): UpdateInfo? {
        val url = feedUrl.trim()
        if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            throw IllegalArgumentException("请先在关于页填写有效的更新源 URL")
        }
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "PurpleRead-WearOS")
        conn.setRequestProperty("Accept", "application/json")
        val code = conn.responseCode
        if (code !in 200..299) {
            throw IllegalStateException("检查更新失败（HTTP $code）")
        }
        val body = conn.inputStream.use { it.bufferedReader(Charsets.UTF_8).readText() }
        val json = JSONObject(body)
        val curCode = currentVersionCode(ctx)

        // Custom manifest format
        if (json.has("apkUrl") || json.has("apk_url")) {
            val vc = json.optInt("versionCode", json.optInt("version_code", curCode))
            val vn = json.optString("versionName", json.optString("version_name", "$vc"))
            val apk = json.optString("apkUrl", json.optString("apk_url", ""))
            val log = json.optString("changelog", json.optString("notes", ""))
            if (apk.isBlank()) throw IllegalStateException("更新源缺少 APK 下载地址")
            return if (vc > curCode) UpdateInfo(vc, vn, apk, log) else null
        }

        // GitHub Releases API format
        val tag = json.optString("tag_name", "").trim()
        val notes = json.optString("body", "").trim()
        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val dl = a.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && dl.startsWith("http")) {
                    apkUrl = dl
                    break
                }
            }
        }
        if (apkUrl.isBlank()) throw IllegalStateException("未在 Release 中找到 .apk 安装包")
        val curName = currentVersionName(ctx).removePrefix("v").substringBefore("-")
        val remoteName = tag.removePrefix("v").substringBefore("-")
        return if (compareVersions(remoteName, curName) > 0) {
            UpdateInfo(curCode + 1, tag.ifBlank { remoteName }, apkUrl, notes)
        } else {
            null
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.toIntOrNull() ?: 0 }
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun downloadApk(
        ctx: Context,
        info: UpdateInfo,
        onProgress: (percent: Float, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File {
        val dir = ctx.getExternalFilesDir("updates") ?: File(ctx.cacheDir, "updates")
        if (!dir.exists()) dir.mkdirs()
        val tmp = File(dir, "update.apk.part")
        val dest = File(dir, "update.apk")

        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "PurpleRead-WearOS")
        val code = conn.responseCode
        if (code !in 200..299) throw IllegalStateException("下载安装包失败（HTTP $code）")

        val total = conn.contentLengthLong.coerceAtLeast(-1L)
        var got = 0L
        var lastReport = 0L
        conn.inputStream.use { input ->
            FileOutputStream(tmp).use { out ->
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    out.write(buf, 0, n)
                    got += n
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 120 || got == total) {
                        lastReport = now
                        val pct = if (total > 0) (got.toFloat() / total).coerceIn(0f, 1f) else 0f
                        onProgress(pct, got, total)
                    }
                }
            }
        }
        if (tmp.length() < 64 * 1024) {
            tmp.delete()
            throw IllegalStateException("下载到的安装包无效")
        }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) throw IllegalStateException("保存安装包失败")
        return dest
    }

    fun installApk(ctx: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            val perm = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${ctx.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(perm)
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(intent)
        return true
    }
}
