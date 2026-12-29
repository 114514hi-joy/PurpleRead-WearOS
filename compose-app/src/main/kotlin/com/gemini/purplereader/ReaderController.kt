package com.gemini.purplereader

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class ReaderController(private val appContext: Context) {
    val prefs: SharedPreferences = appContext.getSharedPreferences("purple_reader_prefs", Context.MODE_PRIVATE)
    val store = LocalStore(appContext)
    val sourceManager = BookSourceManager(appContext)
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(4)
    private val coverLru = object : LruCache<String, Bitmap>(48) {}

    val coverBitmaps = mutableStateMapOf<String, Bitmap>()

    // Global settings
    var fontSizeSp by mutableIntStateOf(prefs.getInt("font_size", 17))
    var lineMult by mutableFloatStateOf(prefs.getFloat("line_mult", 1.52f))
    var themeIdx by mutableIntStateOf(prefs.getInt("theme_idx", 0)) // 0=AMOLED, 1=Slate, 2=Paper
    var uiScale by mutableFloatStateOf(prefs.getFloat("ui_scale", 1.0f))
    var onboarded by mutableStateOf(prefs.getBoolean("onboarded", false))
    val detectedRoundWatch: Boolean = appContext.resources.configuration.isScreenRound
    var isRoundWatch by mutableStateOf(prefs.getBoolean("watch_round", detectedRoundWatch))
    var tapToTurn by mutableStateOf(prefs.getBoolean("tap_to_turn", true))
    var keepAlive by mutableStateOf(prefs.getBoolean("keep_alive", false))

    // Current book / reader state
    var currentBook by mutableStateOf<Models.BookItem?>(null)
    var currentIntro by mutableStateOf("")
    val catalog = mutableStateListOf<Models.ChapterItem>()
    var chapterIdx by mutableIntStateOf(0)
    var chapterText by mutableStateOf("")
    val comicPages = mutableStateListOf<Models.ComicPage>()
    var loadingMessage by mutableStateOf<String?>(null)
    var errorMessage by mutableStateOf<String?>(null)
    private var requestSeq = 0

    // Discover state
    var discoverComic by mutableStateOf(false)
    var discoverCategory by mutableStateOf("全部推荐")
    var discoverStatus by mutableStateOf("")
    var discoverLoading by mutableStateOf(false)
    var discoverOffline by mutableStateOf(false)
    val discoverGroups = mutableStateListOf<Pair<String, List<Models.BookItem>>>()
    private var discoverSeq = 0
    private var lastDiscoverKey = ""

    // Search state
    var selectedSourceId by mutableStateOf(Models.SRC_FQ_NOVEL)
    var searchQuery by mutableStateOf("")
    var searchOffset by mutableIntStateOf(0)
    var searchNextOffset by mutableIntStateOf(-1)
    var searchLoading by mutableStateOf(false)
    var searchError by mutableStateOf<String?>(null)
    val searchResults = mutableStateListOf<Models.BookItem>()

    // Audio / TTS state
    var selectedToneId by mutableStateOf(prefs.getString("tone_id", "0") ?: "0")
    var selectedToneName by mutableStateOf(prefs.getString("tone_name", "默认音色") ?: "默认音色")
    var audioPlaying by mutableStateOf(false)
    var audioPaused by mutableStateOf(false)
    var audioStatus by mutableStateOf("未播放")
    var audioPosMs by mutableIntStateOf(0)
    var audioDurMs by mutableIntStateOf(0)
    var audioSpeed by mutableFloatStateOf(prefs.getFloat("audio_speed", 1.0f))
    val tones = mutableStateListOf<AudioEngine.VoiceTone>()

    var ttsPlaying by mutableStateOf(false)
    var ttsStatus by mutableStateOf("系统朗读就绪")
    var ttsPreview by mutableStateOf("")

    // Sleep timer state: 0=off, -1=end of chapter, >0=minutes
    var sleepMode by mutableIntStateOf(0)
    var sleepRemainingSec by mutableIntStateOf(0)
    private var lastServiceSyncMs = 0L
    private var lastServicePlaying = false
    private var lastServicePaused = false
    private var lastServiceTitle = ""
    private var lastServiceKeepAlive = false
    private var lastServiceKeepAliveSub = ""
    private val sleepTicker = object : Runnable {
        override fun run() {
            if (sleepMode <= 0) return
            if (sleepRemainingSec <= 1) {
                sleepMode = 0
                sleepRemainingSec = 0
                if (audioPlaying) audio.togglePause()
                if (ttsPlaying) speech.stop()
                toast("定时关闭：已暂停播放")
                syncAudioService(force = true)
                return
            }
            sleepRemainingSec--
            main.postDelayed(this, 1000L)
        }
    }

    // Download picker state
    val dlSelected = mutableStateMapOf<Int, Boolean>()
    var dlRangeStart by mutableIntStateOf(-1)
    var dlPickerPage by mutableIntStateOf(0)
    var dlProgress by mutableStateOf<String?>(null)
    var dlDoneCount by mutableIntStateOf(0)
    var dlTotalCount by mutableIntStateOf(0)
    var dlPercent by mutableFloatStateOf(0f)
    var dlSpeedText by mutableStateOf("")
    var singleAudioDownloading by mutableStateOf(false)
    @Volatile private var dlCancelFlag = false
    private var dlActivePool: java.util.concurrent.ExecutorService? = null
    private val dlBytesTotal = java.util.concurrent.atomic.AtomicLong(0L)
    private var dlLastSpeedTimeMs = 0L
    private var dlLastSpeedBytes = 0L

    private fun fmtTransferSpeed(bytesPerSec: Double): String {
        return when {
            bytesPerSec >= 1024.0 * 1024.0 -> "%.2f MB/s".format(bytesPerSec / (1024.0 * 1024.0))
            bytesPerSec >= 1024.0 -> "%.0f KB/s".format(bytesPerSec / 1024.0)
            else -> "%.0f B/s".format(bytesPerSec.coerceAtLeast(0.0))
        }
    }

    private val dlSpeedTicker = object : Runnable {
        override fun run() {
            if (dlProgress == null) {
                dlSpeedText = ""
                return
            }
            val now = System.currentTimeMillis()
            val curBytes = dlBytesTotal.get()
            val dtMs = (now - dlLastSpeedTimeMs).coerceAtLeast(1L)
            val dBytes = (curBytes - dlLastSpeedBytes).coerceAtLeast(0L)
            if (curBytes > 0L && dlLastSpeedTimeMs > 0L) {
                val bps = dBytes * 1000.0 / dtMs.toDouble()
                dlSpeedText = if (dBytes > 0L) fmtTransferSpeed(bps) else dlSpeedText
            }
            dlLastSpeedTimeMs = now
            dlLastSpeedBytes = curBytes
            main.postDelayed(this, 700L)
        }
    }

    // App update state
    var updateUrl by mutableStateOf(prefs.getString("update_url", AppUpdater.DEFAULT_MANIFEST_URL) ?: AppUpdater.DEFAULT_MANIFEST_URL)
    var autoCheckUpdate by mutableStateOf(prefs.getBoolean("auto_check_update", true))
    var updateChecking by mutableStateOf(false)
    var updateDownloading by mutableStateOf(false)
    var updateDownloadPct by mutableFloatStateOf(0f)
    var updateStatus by mutableStateOf("点击检查线上最新版本")
    var availableUpdate by mutableStateOf<UpdateInfo?>(null)

    // Anonymous Feedback state (Supabase REST)
    data class FeedbackItem(
        val id: Long,
        val category: String,
        val content: String,
        val status: String,
        val reply: String,
        val createdAt: String,
    )

    val feedbackList = mutableStateListOf<FeedbackItem>()
    var feedbackLoading by mutableStateOf(false)
    var feedbackSubmitting by mutableStateOf(false)
    var feedbackStatusText by mutableStateOf("")
    private val sbFeedbackUrl = "https://wdomabasqxjhqskzpmeq.supabase.co/rest/v1/purpleread_feedback"
    private val sbPublishableKey = "sb_publishable_BwcKH4Pk65p1WpAZB0dTFg_bsgWnCtG"

    private var pendingSeekMs = 0
    private var lastAudioProgSaveMs = 0L
    private var resumeToastPending = false

    private fun fmtShortMs(ms: Int): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    val audio: AudioEngine = AudioEngine(appContext, object : AudioEngine.Listener {
        override fun onAudioState(playing: Boolean, status: String, posMs: Int, durMs: Int) {
            main.post {
                audioPlaying = playing
                audioPaused = !playing && durMs > 0
                audioStatus = status
                audioPosMs = posMs
                audioDurMs = durMs
                if (playing && pendingSeekMs > 0 && durMs > pendingSeekMs + 1000) {
                    val target = pendingSeekMs
                    pendingSeekMs = 0
                    audio.seekTo(target)
                    if (resumeToastPending) {
                        resumeToastPending = false
                        toast("已续播至 ${fmtShortMs(target)}")
                    }
                }
                if (durMs > 0 && posMs > 0 && pendingSeekMs == 0) {
                    val now = System.currentTimeMillis()
                    if (!playing || now - lastAudioProgSaveMs >= 3000L) {
                        lastAudioProgSaveMs = now
                        saveAudioProgress(currentBook, catalog.getOrNull(chapterIdx), posMs, durMs)
                    }
                }
                syncAudioService(force = false)
            }
        }

        override fun onTrackEnded() {
            main.post {
                val bk = currentBook
                val endedCh = catalog.getOrNull(chapterIdx)
                if (bk != null && endedCh != null) {
                    saveAudioProgress(bk, endedCh, audioDurMs, audioDurMs, completed = true)
                }
                if (sleepMode == -1) {
                    sleepMode = 0
                    sleepRemainingSec = 0
                    toast("播完本章：已停止播放")
                    syncAudioService(force = true)
                    return@post
                }
                if (bk != null && !bk.isComic && chapterIdx + 1 < catalog.size) {
                    chapterIdx++
                    saveProgress(bk, chapterIdx, catalog[chapterIdx].title, isAudio = true)
                    playOfficialAudio(downloadOnly = false)
                } else {
                    syncAudioService(force = true)
                }
            }
        }
    })

    val speech = SpeechPlayer(appContext, object : SpeechPlayer.Listener {
        override fun onStateChanged(playing: Boolean, status: String, paragraphIndex: Int, preview: String) {
            main.post {
                ttsPlaying = playing
                ttsStatus = status
                ttsPreview = preview
                syncAudioService(force = true)
            }
        }

        override fun onChapterFinished() {
            main.post {
                if (sleepMode == -1) {
                    sleepMode = 0
                    sleepRemainingSec = 0
                    toast("播完本章：已停止播放")
                    syncAudioService(force = true)
                    return@post
                }
                val bk = currentBook ?: return@post
                if (!bk.isComic && chapterIdx + 1 < catalog.size) {
                    chapterIdx++
                    openChapter(chapterIdx, autoTts = true, onReady = {})
                } else {
                    syncAudioService(force = true)
                }
            }
        }
    })

    init {
        if (audioSpeed in 0.5f..3.5f && kotlin.math.abs(audioSpeed - 1.0f) > 0.01f) {
            audio.setSpeed(audioSpeed)
            speech.setSpeed(audioSpeed)
        }
        if (keepAlive) {
            syncAudioService(force = true)
        }
        // Defer update check until after first frame renders to keep cold start snappy.
        if (onboarded && autoCheckUpdate && updateUrl.isNotBlank()) {
            main.postDelayed({
                if (autoCheckUpdate && updateUrl.isNotBlank() && isOnline()) {
                    checkForUpdate(silent = true)
                }
            }, 2500L)
        }
    }

    fun toggleKeepAlive(enabled: Boolean) {
        keepAlive = enabled
        prefs.edit().putBoolean("keep_alive", enabled).apply()
        syncAudioService(force = true)
        toast(if (enabled) "已开启后台保活" else "已关闭后台保活")
    }

    fun saveUpdateUrl(url: String) {
        val trimmed = url.trim()
        updateUrl = trimmed
        prefs.edit().putString("update_url", trimmed).apply()
    }

    fun toggleAutoCheckUpdate(enabled: Boolean) {
        autoCheckUpdate = enabled
        prefs.edit().putBoolean("auto_check_update", enabled).apply()
    }

    fun loadFeedbackList() {
        if (feedbackLoading) return
        if (!isOnline()) {
            feedbackStatusText = "未联网，暂无法加载历史反馈"
            return
        }
        feedbackLoading = true
        feedbackStatusText = "正在同步反馈列表…"
        io.execute {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$sbFeedbackUrl?select=id,category,content,status,reply,created_at&order=created_at.desc&limit=20")
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 12000
                conn.setRequestProperty("apikey", sbPublishableKey)
                conn.setRequestProperty("Authorization", "Bearer $sbPublishableKey")
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "[]"
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }
                val arr = JSONArray(body)
                val out = mutableListOf<FeedbackItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    out.add(
                        FeedbackItem(
                            id = o.optLong("id", 0L),
                            category = o.optString("category", "Bug 反馈"),
                            content = o.optString("content", ""),
                            status = o.optString("status", "open"),
                            reply = if (o.isNull("reply")) "" else o.optString("reply", ""),
                            createdAt = o.optString("created_at", "").take(10),
                        )
                    )
                }
                main.post {
                    feedbackLoading = false
                    feedbackList.clear()
                    feedbackList.addAll(out)
                    feedbackStatusText = if (out.isEmpty()) "暂无反馈记录" else "共 ${out.size} 条最新反馈"
                }
            } catch (e: Throwable) {
                main.post {
                    feedbackLoading = false
                    feedbackStatusText = "加载失败（${e.message ?: "网络异常"}）"
                }
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun submitFeedback(category: String, content: String, onSuccess: () -> Unit) {
        val trimmed = content.trim()
        if (trimmed.length < 2) {
            toast("请至少输入 2 个字")
            return
        }
        if (feedbackSubmitting) return
        if (!isOnline()) {
            feedbackStatusText = "手表未联网，请先打开 Wi-Fi"
            toast(feedbackStatusText)
            return
        }
        feedbackSubmitting = true
        feedbackStatusText = "正在提交…"
        io.execute {
            var conn: HttpURLConnection? = null
            try {
                val payload = JSONObject()
                    .put("category", category)
                    .put("content", trimmed.take(500))
                    .put("app_version", AppUpdater.currentVersionName(appContext))
                    .put("device_model", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim())
                    .put("status", "open")
                    .toString()
                    .toByteArray(Charsets.UTF_8)
                conn = URL(sbFeedbackUrl).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 12000
                conn.readTimeout = 15000
                conn.setRequestProperty("apikey", sbPublishableKey)
                conn.setRequestProperty("Authorization", "Bearer $sbPublishableKey")
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("Prefer", "return=minimal")
                conn.outputStream.use { it.write(payload) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                    Log.w("PurpleRead", "feedback POST HTTP $code: $err")
                    throw IllegalStateException("HTTP $code")
                }
                main.post {
                    feedbackSubmitting = false
                    feedbackStatusText = "提交成功（默认：未解决）"
                    toast("反馈已提交（状态：未解决）")
                    onSuccess()
                    loadFeedbackList()
                }
            } catch (e: Throwable) {
                main.post {
                    feedbackSubmitting = false
                    feedbackStatusText = "提交失败：${e.message ?: "请稍后重试"}"
                    toast(feedbackStatusText)
                }
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun checkForUpdate(silent: Boolean = false) {
        if (updateChecking || updateDownloading) return
        val url = updateUrl.trim()
        if (url.isEmpty()) {
            if (!silent) {
                updateStatus = "请先在「关于」页填写更新源 URL"
                toast(updateStatus)
            }
            return
        }
        if (!isOnline()) {
            if (!silent) {
                updateStatus = "手表未联网，请先打开 Wi-Fi"
                toast(updateStatus)
            }
            return
        }
        updateChecking = true
        if (!silent) updateStatus = "正在检查更新…"
        io.execute {
            try {
                val info = AppUpdater.checkUpdate(appContext, url)
                main.post {
                    updateChecking = false
                    availableUpdate = info
                    updateStatus = if (info != null) {
                        "发现新版本 v${info.versionName}"
                    } else {
                        "已是最新版本 v${AppUpdater.currentVersionName(appContext)}"
                    }
                    if (!silent || info != null) toast(updateStatus)
                }
            } catch (e: Throwable) {
                val msg = e.message ?: "检查更新失败"
                main.post {
                    updateChecking = false
                    updateStatus = msg
                    if (!silent) toast(msg)
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val info = availableUpdate ?: return
        if (updateDownloading) return
        if (!isOnline()) {
            toast("手表未联网，请先打开 Wi-Fi")
            return
        }
        updateDownloading = true
        updateDownloadPct = 0f
        updateStatus = "正在下载 v${info.versionName}…"
        io.execute {
            try {
                val apk = AppUpdater.downloadApk(appContext, info) { pct, got, total ->
                    val mbGot = "%.1f".format(got / (1024f * 1024f))
                    val mbTot = if (total > 0) "%.1f".format(total / (1024f * 1024f)) else "?"
                    main.post {
                        updateDownloadPct = pct
                        updateStatus = "下载中 $mbGot / $mbTot MB"
                    }
                }
                main.post {
                    updateDownloading = false
                    updateDownloadPct = 1f
                    val launched = AppUpdater.installApk(appContext, apk)
                    if (launched) {
                        updateStatus = "已拉起系统安装器"
                    } else {
                        updateStatus = "请先允许「安装未知应用」权限后重试"
                        toast(updateStatus)
                    }
                }
            } catch (e: Throwable) {
                val msg = e.message ?: "更新下载失败"
                main.post {
                    updateDownloading = false
                    updateStatus = msg
                    toast(msg)
                }
            }
        }
    }

    fun toast(msg: String) {
        main.post { Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show() }
    }

    fun isOnline(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {
            false
        }
    }

    fun savedCoverUrl(sourceId: String, bookId: String): String {
        return prefs.getString("cover_${sourceId}_$bookId", "") ?: ""
    }

    fun persistCoverUrl(book: Models.BookItem, url: String) {
        if (url.isBlank()) return
        val ed = prefs.edit().putString("cover_${book.sourceId}_${book.id}", url)
        if (prefs.getString("last_id", "") == book.id) {
            ed.putString("last_cover", url)
        }
        if (prefs.getString("last_audio_id", "") == book.id) {
            ed.putString("last_audio_cover", url)
        }
        ed.apply()
    }

    fun lastReadingBook(): Triple<Models.BookItem, Int, String>? {
        val id = prefs.getString("last_id", "") ?: ""
        if (id.isEmpty()) return null
        val src = prefs.getString("last_src", Models.SRC_FQ_NOVEL) ?: Models.SRC_FQ_NOVEL
        val title = prefs.getString("last_title", "继续阅读") ?: "继续阅读"
        val ch = prefs.getString("last_ch", "") ?: ""
        val idx = prefs.getInt("last_idx", 0)
        val comic = prefs.getBoolean("last_comic", false)
        val cover = (prefs.getString("last_cover", "") ?: "").ifBlank { savedCoverUrl(src, id) }
        if (cover.isNotBlank()) loadCover(cover)
        return Triple(Models.BookItem(src, id, title, "", comic, cover), idx, ch)
    }

    fun lastAudioBook(): Triple<Models.BookItem, Int, String>? {
        val id = prefs.getString("last_audio_id", "") ?: ""
        if (id.isEmpty()) return lastReadingBook()?.takeIf { !it.first.isComic }
        val src = prefs.getString("last_audio_src", Models.SRC_FQ_NOVEL) ?: Models.SRC_FQ_NOVEL
        val title = prefs.getString("last_audio_title", "继续听书") ?: "继续听书"
        val ch = prefs.getString("last_audio_ch", "") ?: ""
        val idx = prefs.getInt("last_audio_idx", 0)
        val cover = (prefs.getString("last_audio_cover", "") ?: "").ifBlank { savedCoverUrl(src, id) }
        if (cover.isNotBlank()) loadCover(cover)
        return Triple(Models.BookItem(src, id, title, "", false, cover), idx, ch)
    }

    fun saveProgress(book: Models.BookItem, idx: Int, chTitle: String, isAudio: Boolean = false) {
        val ed = prefs.edit()
            .putString("last_src", book.sourceId)
            .putString("last_id", book.id)
            .putString("last_title", book.title)
            .putString("last_ch", chTitle)
            .putInt("last_idx", idx)
            .putBoolean("last_comic", book.isComic)
        if (book.coverUrl.isNotBlank()) {
            ed.putString("last_cover", book.coverUrl)
            ed.putString("cover_${book.sourceId}_${book.id}", book.coverUrl)
        }
        if (isAudio && !book.isComic) {
            ed.putString("last_audio_src", book.sourceId)
                .putString("last_audio_id", book.id)
                .putString("last_audio_title", book.title)
                .putString("last_audio_ch", chTitle)
                .putInt("last_audio_idx", idx)
            if (book.coverUrl.isNotBlank()) ed.putString("last_audio_cover", book.coverUrl)
        }
        ed.putInt("prog_${book.sourceId}_${book.id}", idx).apply()
        saveHistory(book, idx, chTitle)
    }

    private fun saveHistory(book: Models.BookItem, idx: Int, chTitle: String) {
        try {
            val oldArr = JSONArray(prefs.getString("history_json", "[]"))
            val newArr = JSONArray()
            val cur = JSONObject()
                .put("src", book.sourceId)
                .put("id", book.id)
                .put("title", book.title)
                .put("sub", book.subtitle)
                .put("comic", book.isComic)
                .put("idx", idx)
                .put("ch", chTitle)
                .put("t", System.currentTimeMillis())
            newArr.put(cur)
            for (i in 0 until oldArr.length()) {
                if (newArr.length() >= 40) break
                val o = oldArr.optJSONObject(i) ?: continue
                if (o.optString("src") == book.sourceId && o.optString("id") == book.id) continue
                newArr.put(o)
            }
            prefs.edit().putString("history_json", newArr.toString()).apply()
        } catch (_: Throwable) {}
    }

    data class HistoryEntry(val book: Models.BookItem, val idx: Int, val chTitle: String)

    fun historyList(): List<HistoryEntry> {
        val out = mutableListOf<HistoryEntry>()
        try {
            val arr = JSONArray(prefs.getString("history_json", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val src = o.optString("src", Models.SRC_FQ_NOVEL)
                val id = o.optString("id", "")
                val cover = savedCoverUrl(src, id)
                if (cover.isNotBlank()) loadCover(cover)
                out.add(
                    HistoryEntry(
                        Models.BookItem(
                            src,
                            id,
                            o.optString("title", "未命名"),
                            o.optString("sub", ""),
                            o.optBoolean("comic", false),
                            cover,
                        ),
                        o.optInt("idx", 0),
                        o.optString("ch", ""),
                    )
                )
            }
        } catch (_: Throwable) {}
        return out
    }

    private fun saveCatalogCache(book: Models.BookItem, list: List<Models.ChapterItem>) {
        try {
            val arr = JSONArray()
            for (c in list) {
                arr.put(JSONObject().put("id", c.id).put("t", c.title))
            }
            prefs.edit().putString("toc_cache_${book.sourceId}_${book.id}", arr.toString()).apply()
        } catch (_: Throwable) {}
    }

    private fun loadCatalogCache(book: Models.BookItem): List<Models.ChapterItem> {
        val out = mutableListOf<Models.ChapterItem>()
        try {
            val arr = JSONArray(prefs.getString("toc_cache_${book.sourceId}_${book.id}", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(Models.ChapterItem(o.optString("id"), o.optString("t")))
            }
        } catch (_: Throwable) {}
        return out
    }

    fun sourceName(id: String): String {
        return sourceManager.findById(id)?.name ?: when (id) {
            "local" -> "本地 TXT"
            Models.SRC_FQ_NOVEL -> "番茄小说"
            Models.SRC_FQ_MANGA -> "番茄漫画"
            else -> id
        }
    }

    fun loadCover(url: String) {
        if (url.isBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) return
        if (coverBitmaps.containsKey(url)) return
        val cached = coverLru.get(url)
        if (cached != null && !cached.isRecycled) {
            coverBitmaps[url] = cached
            return
        }
        io.execute {
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 12000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                val bytes = conn.inputStream.use { it.readBytes() }
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                var sample = 1
                while (opts.outWidth / sample > 180) sample *= 2
                opts.inJustDecodeBounds = false
                opts.inSampleSize = sample
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (bmp != null) {
                    coverLru.put(url, bmp)
                    main.post { coverBitmaps[url] = bmp }
                }
            } catch (_: Throwable) {}
        }
    }

    // ---------- Settings ----------

    fun updateFontSize(v: Int) {
        fontSizeSp = v.coerceIn(12, 28)
        prefs.edit().putInt("font_size", fontSizeSp).apply()
    }

    fun updateLineMult(v: Float) {
        lineMult = v.coerceIn(1.2f, 2.0f)
        prefs.edit().putFloat("line_mult", lineMult).apply()
    }

    fun updateTheme(idx: Int) {
        themeIdx = idx.coerceIn(0, 2)
        prefs.edit().putInt("theme_idx", themeIdx).apply()
    }

    fun updateUiScale(v: Float) {
        uiScale = v.coerceIn(0.75f, 1.35f)
        prefs.edit().putFloat("ui_scale", uiScale).apply()
    }

    fun completeOnboarding() {
        onboarded = true
        prefs.edit().putBoolean("onboarded", true).apply()
    }

    fun updateWatchShape(round: Boolean) {
        isRoundWatch = round
        prefs.edit().putBoolean("watch_round", round).apply()
    }

    fun horizontalInsetDp(): Int = if (isRoundWatch) 10 else 6

    fun verticalExtraTopDp(): Int = if (isRoundWatch) 4 else 2

    fun verticalExtraBottomDp(): Int = if (isRoundWatch) 16 else 10

    fun toggleTapToTurn(enabled: Boolean) {
        tapToTurn = enabled
        prefs.edit().putBoolean("tap_to_turn", enabled).apply()
    }

    // ---------- Chapter Scroll Breakpoint Memory (Novel & Comic) ----------

    private fun scrollKey(book: Models.BookItem?, chapter: Models.ChapterItem?): String? {
        if (book == null || chapter == null) return null
        return "${book.sourceId}|${book.id}|${chapter.id}"
    }

    fun getChapterScroll(book: Models.BookItem?, chapter: Models.ChapterItem?): Int {
        val key = scrollKey(book, chapter) ?: return 0
        return try {
            val obj = JSONObject(prefs.getString("chapter_scroll_map", "{}") ?: "{}")
            obj.optInt(key, 0).coerceAtLeast(0)
        } catch (_: Throwable) {
            0
        }
    }

    fun saveChapterScroll(book: Models.BookItem?, chapter: Models.ChapterItem?, scrollY: Int) {
        val key = scrollKey(book, chapter) ?: return
        val clamped = scrollY.coerceAtLeast(0)
        try {
            val raw = prefs.getString("chapter_scroll_map", "{}") ?: "{}"
            val obj = JSONObject(raw)
            if (obj.has(key) && obj.optInt(key, -1) == clamped) return
            // Move updated key to the end for simple LRU trimming
            obj.remove(key)
            obj.put(key, clamped)
            val keys = mutableListOf<String>()
            val it = obj.keys()
            while (it.hasNext()) keys.add(it.next())
            if (keys.size > 120) {
                for (i in 0 until (keys.size - 120)) {
                    obj.remove(keys[i])
                }
            }
            prefs.edit().putString("chapter_scroll_map", obj.toString()).apply()
        } catch (_: Throwable) {}
    }

    // ---------- Per-Chapter Read & Audio Progress Maps (LRU 200) ----------

    private fun readProgObj(): JSONObject = try {
        JSONObject(prefs.getString("chapter_read_prog_map", "{}") ?: "{}")
    } catch (_: Throwable) {
        JSONObject()
    }

    private fun writeLruJson(prefKey: String, obj: JSONObject, maxEntries: Int = 200) {
        val keys = mutableListOf<String>()
        val it = obj.keys()
        while (it.hasNext()) keys.add(it.next())
        if (keys.size > maxEntries) {
            for (i in 0 until (keys.size - maxEntries)) {
                obj.remove(keys[i])
            }
        }
        prefs.edit().putString(prefKey, obj.toString()).apply()
    }

    fun getChapterReadPct(book: Models.BookItem?, chapter: Models.ChapterItem?): Int {
        val key = scrollKey(book, chapter) ?: return 0
        return readProgObj().optInt(key, 0).coerceIn(0, 100)
    }

    fun saveChapterReadProgress(book: Models.BookItem?, chapter: Models.ChapterItem?, scrollY: Int, maxScroll: Int) {
        saveChapterScroll(book, chapter, scrollY)
        val key = scrollKey(book, chapter) ?: return
        if (maxScroll <= 0 || scrollY <= 0) return
        val rawPct = ((scrollY.toFloat() / maxScroll.toFloat()) * 100f).toInt().coerceIn(0, 100)
        val nextPct = if (rawPct >= 90) 100 else rawPct
        try {
            val obj = readProgObj()
            val prev = obj.optInt(key, 0)
            if (prev >= 100) return
            if (prev == nextPct) return
            if (nextPct <= 0) return
            obj.remove(key)
            obj.put(key, nextPct)
            writeLruJson("chapter_read_prog_map", obj)
        } catch (_: Throwable) {}
    }

    fun markChapterReadDone(book: Models.BookItem?, chapter: Models.ChapterItem?) {
        val key = scrollKey(book, chapter) ?: return
        try {
            val obj = readProgObj()
            if (obj.optInt(key, 0) == 100) return
            obj.remove(key)
            obj.put(key, 100)
            writeLruJson("chapter_read_prog_map", obj)
        } catch (_: Throwable) {}
    }

    private fun audioProgObj(): JSONObject = try {
        JSONObject(prefs.getString("chapter_audio_prog_map", "{}") ?: "{}")
    } catch (_: Throwable) {
        JSONObject()
    }

    fun getAudioProgress(book: Models.BookItem?, chapter: Models.ChapterItem?): Triple<Int, Int, Boolean> {
        val key = scrollKey(book, chapter) ?: return Triple(0, 0, false)
        val o = audioProgObj().optJSONObject(key) ?: return Triple(0, 0, false)
        return Triple(o.optInt("pos", 0).coerceAtLeast(0), o.optInt("dur", 0).coerceAtLeast(0), o.optBoolean("done", false))
    }

    fun saveAudioProgress(
        book: Models.BookItem?,
        chapter: Models.ChapterItem?,
        posMs: Int,
        durMs: Int,
        completed: Boolean = false,
    ) {
        val key = scrollKey(book, chapter) ?: return
        try {
            val obj = audioProgObj()
            val prev = obj.optJSONObject(key)
            val prevDone = prev?.optBoolean("done", false) == true
            val safeDur = durMs.coerceAtLeast(prev?.optInt("dur", 0) ?: 0)
            val doneNow = prevDone || completed || (safeDur > 10_000 && posMs >= safeDur * 0.95f)
            val nextPos = if (completed) 0 else posMs.coerceAtLeast(0)
            val entry = JSONObject()
                .put("pos", nextPos)
                .put("dur", safeDur)
                .put("done", doneNow)
            obj.remove(key)
            obj.put(key, entry)
            writeLruJson("chapter_audio_prog_map", obj)
        } catch (_: Throwable) {}
    }

    fun chapterProgressBadge(book: Models.BookItem?, chapter: Models.ChapterItem?): String? {
        if (book == null || chapter == null) return null
        val parts = mutableListOf<String>()
        val readPct = getChapterReadPct(book, chapter)
        if (readPct >= 100) parts.add("已看")
        else if (readPct > 0) parts.add("看到 $readPct%")

        if (!book.isComic) {
            val (posMs, _, done) = getAudioProgress(book, chapter)
            if (done) parts.add("已听")
            else if (posMs > 3000) parts.add("听到 ${fmtShortMs(posMs)}")
        }

        val textCached = isItemDownloaded(book, chapter, isAudio = false)
        val audioCached = !book.isComic && isItemDownloaded(book, chapter, isAudio = true)
        if (textCached) parts.add("已缓存")
        if (audioCached) parts.add("音频已下")

        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    // ---------- Sleep Timer & MediaSession Sync ----------

    fun setSleepTimer(mode: Int) {
        main.removeCallbacks(sleepTicker)
        sleepMode = mode
        if (mode > 0) {
            sleepRemainingSec = mode * 60
            main.postDelayed(sleepTicker, 1000L)
            toast("已设定时关闭：${mode} 分钟后暂停")
        } else if (mode == -1) {
            sleepRemainingSec = 0
            toast("已设定时关闭：播完本章停止")
        } else {
            sleepRemainingSec = 0
            toast("已关闭定时停止")
        }
    }

    fun sleepTimerLabel(): String {
        return when {
            sleepMode == -1 -> "播完本章"
            sleepMode > 0 -> {
                val m = sleepRemainingSec / 60
                val s = sleepRemainingSec % 60
                "%d:%02d".format(m, s)
            }
            else -> "关闭"
        }
    }

    fun syncAudioService(force: Boolean = false) {
        val isPlaying = audioPlaying || ttsPlaying
        val isPaused = !isPlaying && audioPaused
        val title = catalog.getOrNull(chapterIdx)?.title ?: "紫阅听书"
        val bookTitle = currentBook?.title ?: "紫阅阅读"
        val kaSub = if (dlProgress != null) "后台下载中：$dlDoneCount/$dlTotalCount" else "点击返回阅读 · 可在设置中关闭"
        val now = System.currentTimeMillis()
        val stateChanged = isPlaying != lastServicePlaying ||
            isPaused != lastServicePaused ||
            title != lastServiceTitle ||
            keepAlive != lastServiceKeepAlive ||
            kaSub != lastServiceKeepAliveSub
        if (!force && !stateChanged && now - lastServiceSyncMs < 2500L) return
        lastServiceSyncMs = now
        lastServicePlaying = isPlaying
        lastServicePaused = isPaused
        lastServiceTitle = title
        lastServiceKeepAlive = keepAlive
        lastServiceKeepAliveSub = kaSub
        AudioPlaybackService.sync(
            context = appContext,
            playing = isPlaying,
            paused = isPaused,
            title = title,
            bookTitle = bookTitle,
            posMs = audioPosMs,
            durMs = audioDurMs,
            speed = audioSpeed,
            keepAlive = keepAlive,
            keepAliveSub = kaSub,
        )
    }

    fun playNextChapterAudio() {
        val bk = currentBook ?: return
        if (bk.isComic || chapterIdx + 1 >= catalog.size) return
        if (audioDurMs > 0 && audioPosMs > 1000) {
            saveAudioProgress(bk, catalog.getOrNull(chapterIdx), audioPosMs, audioDurMs)
        }
        chapterIdx++
        saveProgress(bk, chapterIdx, catalog[chapterIdx].title, isAudio = true)
        val isFq = bk.sourceId == Models.SRC_FQ_NOVEL || bk.sourceId == Models.SRC_FQ_MANGA
        if (isFq) playOfficialAudio(downloadOnly = false)
        else openChapter(chapterIdx, autoTts = true) {}
    }

    fun playPrevChapterAudio() {
        val bk = currentBook ?: return
        if (bk.isComic || chapterIdx <= 0) return
        if (audioDurMs > 0 && audioPosMs > 1000) {
            saveAudioProgress(bk, catalog.getOrNull(chapterIdx), audioPosMs, audioDurMs)
        }
        chapterIdx--
        saveProgress(bk, chapterIdx, catalog[chapterIdx].title, isAudio = true)
        val isFq = bk.sourceId == Models.SRC_FQ_NOVEL || bk.sourceId == Models.SRC_FQ_MANGA
        if (isFq) playOfficialAudio(downloadOnly = false)
        else openChapter(chapterIdx, autoTts = true) {}
    }

    fun stopAllAudio() {
        if (audioDurMs > 0 && audioPosMs > 1000) {
            saveAudioProgress(currentBook, catalog.getOrNull(chapterIdx), audioPosMs, audioDurMs)
        }
        main.removeCallbacks(sleepTicker)
        sleepMode = 0
        sleepRemainingSec = 0
        audio.stop()
        speech.stop()
        audioPlaying = false
        audioPaused = false
        ttsPlaying = false
        audioStatus = "未播放"
        syncAudioService(force = true)
    }

    // ---------- Discover ----------

    fun loadDiscover(force: Boolean = false) {
        val key = "${if (discoverComic) "c" else "n"}:$discoverCategory"
        if (!force && key == lastDiscoverKey && discoverGroups.isNotEmpty()) return
        lastDiscoverKey = key
        val seq = ++discoverSeq
        discoverGroups.clear()
        discoverOffline = false
        if (!isOnline()) {
            discoverLoading = false
            discoverOffline = true
            discoverStatus = "手表当前未联网（Wi-Fi 已关闭）"
            return
        }
        discoverLoading = true
        val isComic = discoverComic
        val cat = discoverCategory
        val targets = sourceManager.allSources().filter {
            it.isComic == isComic && sourceManager.isEnabled(it.id) && it.id != Models.SRC_CLASSIC
        }
        if (targets.isEmpty()) {
            discoverLoading = false
            discoverStatus = "暂无已启用的书源"
            return
        }
        discoverStatus = "正在加载 ${targets.size} 个${if (isComic) "漫画" else "小说"}书源…"
        val remaining = AtomicInteger(targets.size)
        val allMode = cat == "全部推荐"
        val catKw = if (allMode) (if (isComic) "热血" else "玄幻") else cat

        for (src in targets) {
            io.execute {
                val res = try {
                    when {
                        src.id == Models.SRC_FQ_NOVEL ->
                            if (allMode) SourceClient.homepageRecommend(appContext, false, 0)
                            else SourceClient.search(appContext, Models.SourceItem(src.id, src.name, src.desc, false), catKw, 0)
                        src.id == Models.SRC_FQ_MANGA ->
                            if (allMode) SourceClient.homepageRecommend(appContext, true, 0)
                            else SourceClient.search(appContext, Models.SourceItem(src.id, src.name, src.desc, true), catKw, 0)
                        src.kind == BookSourceManager.KIND_LEGADO -> LegadoEngine.search(src, catKw, 1)
                        allMode -> JsSourceEngine.recommendSource(appContext, src)
                        src.kind == BookSourceManager.KIND_MYACG -> {
                            val r = JsSourceEngine.findMyAcg(appContext, src, catKw)
                            if (r.items.isEmpty()) JsSourceEngine.searchMyAcg(appContext, src, catKw) else r
                        }
                        else -> JsSourceEngine.recommendSource(appContext, src)
                    }
                } catch (e: Throwable) {
                    Log.w("PurpleRead", "discover skip ${src.name}: ${e.message}")
                    null
                }
                val items = res?.items?.take(6)
                val left = remaining.decrementAndGet()
                main.post {
                    if (seq != discoverSeq) return@post
                    if (!items.isNullOrEmpty()) {
                        discoverGroups.add(src.name to items)
                        items.forEach { if (it.coverUrl.isNotBlank()) loadCover(it.coverUrl) }
                    }
                    if (left > 0) {
                        discoverStatus = "已加载 ${discoverGroups.size} 个书源 · 剩余 $left 个…"
                    } else {
                        discoverLoading = false
                        discoverStatus = if (discoverGroups.isEmpty()) {
                            "未获取到推荐，请检查网络后重试"
                        } else {
                            "已加载 ${discoverGroups.size} 个可用书源"
                        }
                    }
                }
            }
        }
    }

    // ---------- Search ----------

    fun performSearch(query: String, offset: Int = 0) {
        val q = query.trim()
        if (q.isEmpty()) {
            toast("请输入关键词")
            return
        }
        searchQuery = q
        searchOffset = offset
        searchError = null
        if (!isOnline()) {
            searchLoading = false
            searchError = "手表未联网，请打开 Wi-Fi 后重试"
            return
        }
        searchLoading = true
        if (offset == 0) searchResults.clear()
        val srcId = selectedSourceId
        io.execute {
            try {
                val ms = sourceManager.findById(srcId)
                val srcItem = if (ms != null) {
                    Models.SourceItem(ms.id, ms.name, ms.desc, ms.isComic)
                } else {
                    Models.SourceItem(Models.SRC_FQ_NOVEL, "番茄小说", "", false)
                }
                val res = SourceClient.search(appContext, srcItem, q, offset)
                main.post {
                    searchLoading = false
                    if (offset == 0) searchResults.clear()
                    searchResults.addAll(res.items)
                    searchNextOffset = res.nextOffset
                    res.items.forEach { if (it.coverUrl.isNotBlank()) loadCover(it.coverUrl) }
                }
            } catch (e: Throwable) {
                main.post {
                    searchLoading = false
                    searchError = e.message ?: "搜索失败"
                }
            }
        }
    }

    // ---------- Book Detail & Catalog ----------

    fun openBook(book: Models.BookItem, preferredIdx: Int = -1, onReady: () -> Unit) {
        val seq = ++requestSeq
        val initialCover = book.coverUrl.ifBlank { savedCoverUrl(book.sourceId, book.id) }
        val initialBook = if (initialCover != book.coverUrl) {
            Models.BookItem(book.sourceId, book.id, book.title, book.subtitle, book.isComic, initialCover)
        } else book
        currentBook = initialBook
        store.saveBookTitleForCache(book.sourceId, book.id, book.title)
        store.saveBookMetaForCache(initialBook)
        loadingMessage = "正在读取《${book.title}》目录…"
        errorMessage = null
        if (initialCover.isNotBlank()) {
            persistCoverUrl(initialBook, initialCover)
            loadCover(initialCover)
        }
        io.execute {
            val savedIdx = if (preferredIdx >= 0) preferredIdx else prefs.getInt("prog_${book.sourceId}_${book.id}", 0)
            try {
                val list = when {
                    book.sourceId == "local" -> store.localCatalog(book.id)
                    !isOnline() -> {
                        val cached = loadCatalogCache(book)
                        if (cached.isNotEmpty()) cached
                        else throw IllegalStateException("手表未联网且无本地缓存目录")
                    }
                    else -> try {
                        val fetched = SourceClient.catalog(appContext, book)
                        if (fetched.isNotEmpty()) saveCatalogCache(book, fetched)
                        fetched
                    } catch (e: Throwable) {
                        val cached = loadCatalogCache(book)
                        if (cached.isNotEmpty()) cached else throw e
                    }
                }
                val meta = if (isOnline()) {
                    try {
                        SourceClient.bookMeta(appContext, initialBook)
                    } catch (_: Throwable) {
                        arrayOf(book.subtitle.ifBlank { "离线目录已就绪" }, initialCover)
                    }
                } else {
                    arrayOf("离线模式 · 使用本地缓存目录", initialCover)
                }
                val intro = meta[0]
                val fetchedCover = meta[1].ifBlank { initialCover }
                val finalBook = if (fetchedCover != initialBook.coverUrl) {
                    Models.BookItem(book.sourceId, book.id, book.title, book.subtitle, book.isComic, fetchedCover)
                } else initialBook
                main.post {
                    if (seq != requestSeq) return@post
                    if (fetchedCover.isNotBlank()) {
                        persistCoverUrl(finalBook, fetchedCover)
                        loadCover(fetchedCover)
                    }
                    currentBook = finalBook
                    store.saveBookMetaForCache(finalBook)
                    catalog.clear()
                    catalog.addAll(list)
                    chapterIdx = savedIdx.coerceIn(0, (list.size - 1).coerceAtLeast(0))
                    currentIntro = intro
                    loadingMessage = null
                    onReady()
                }
            } catch (e: Throwable) {
                main.post {
                    if (seq != requestSeq) return@post
                    loadingMessage = null
                    errorMessage = if (!isOnline()) "手表未联网且无本地缓存目录，请打开 Wi-Fi 后重试" else (e.message ?: "读取目录失败")
                }
            }
        }
    }

    fun openChapter(idx: Int, autoTts: Boolean = false, onReady: () -> Unit) {
        val bk = currentBook ?: return
        if (catalog.isEmpty()) return
        val safeIdx = idx.coerceIn(0, catalog.size - 1)
        val ch = catalog[safeIdx]
        val seq = ++requestSeq
        chapterIdx = safeIdx
        saveProgress(bk, safeIdx, ch.title)
        loadingMessage = "正在打开 ${ch.title}…"
        errorMessage = null

        io.execute {
            try {
                if (bk.isComic) {
                    val localFiles = store.comicChapterDirReadOnly(bk.sourceId, bk.id, ch.id).listFiles()
                        ?.filter { it.isFile && it.length() > 512 && it.name.startsWith("p_") }
                        ?.sortedBy { it.name.removePrefix("p_").substringBefore(".").toIntOrNull() ?: 0 }
                        .orEmpty()
                    val pages = if (localFiles.isNotEmpty()) {
                        localFiles.map { Models.ComicPage("file://${it.absolutePath}", 0, 0) }
                    } else {
                        SourceClient.comicPages(appContext, bk, ch)
                    }
                    main.post {
                        if (seq != requestSeq) return@post
                        comicPages.clear()
                        comicPages.addAll(pages)
                        loadingMessage = null
                        onReady()
                    }
                } else {
                    val cached = store.readCachedChapter(bk.sourceId, bk.id, ch.id)
                    val text = if (!cached.isNullOrBlank()) {
                        cached
                    } else if (bk.sourceId == "local") {
                        throw IllegalStateException("本地章节文件缺失")
                    } else {
                        val fetched = SourceClient.novelContent(appContext, bk, ch)
                        store.writeCachedChapter(bk.sourceId, bk.id, ch.id, fetched)
                        fetched
                    }
                    main.post {
                        if (seq != requestSeq) return@post
                        chapterText = text
                        speech.loadChapter(ch.title, text)
                        loadingMessage = null
                        if (autoTts) speech.play()
                        onReady()
                    }
                }
            } catch (e: Throwable) {
                main.post {
                    if (seq != requestSeq) return@post
                    loadingMessage = null
                    errorMessage = if (!isOnline()) "未联网且本章未缓存" else (e.message ?: "加载章节失败")
                }
            }
        }
    }

    // ---------- Audio & Tones ----------

    fun resolveCachedBook(cacheKey: String, isComic: Boolean): Models.BookItem {
        val loaded = store.loadBookMetaForCache(cacheKey)
        val candidates = historyList().map { it.book } + store.shelf() + listOfNotNull(currentBook)
        val matched = loaded ?: candidates.firstOrNull {
            "${LocalStore.safe(it.sourceId)}_${LocalStore.safe(it.id)}" == cacheKey
        }
        val base = if (matched != null) {
            matched
        } else {
            val (src, id) = when {
                cacheKey.startsWith("fq_novel_") -> Models.SRC_FQ_NOVEL to cacheKey.removePrefix("fq_novel_")
                cacheKey.startsWith("fq_manga_") -> Models.SRC_FQ_MANGA to cacheKey.removePrefix("fq_manga_")
                cacheKey.startsWith("local_") -> "local" to cacheKey.removePrefix("local_")
                else -> (if (isComic) Models.SRC_FQ_MANGA else Models.SRC_FQ_NOVEL) to cacheKey
            }
            val title = store.cacheDisplayTitle(cacheKey).ifBlank { cacheKey }
            Models.BookItem(src, id, title, "", isComic, "")
        }
        val cover = base.coverUrl.ifBlank { savedCoverUrl(base.sourceId, base.id) }
        if (cover.isNotBlank()) loadCover(cover)
        return if (cover != base.coverUrl) {
            Models.BookItem(base.sourceId, base.id, base.title, base.subtitle, base.isComic, cover)
        } else base
    }

    fun resolveAudioBook(bookId: String): Models.BookItem {
        val candidates = historyList().map { it.book } + store.shelf() + listOfNotNull(currentBook)
        val matched = candidates.firstOrNull { it.id == bookId || LocalStore.safe(it.id) == bookId }
            ?: store.loadBookMetaForCache("fq_novel_$bookId")
        val base = if (matched != null) {
            matched
        } else {
            val fallbackTitle = prefs.getString("ameta_bkname_$bookId", null)
                ?.takeIf { it.isNotBlank() }
                ?: store.cacheDisplayTitle("fq_novel_$bookId").takeIf { it != "fq_novel_$bookId" }
                ?: "书籍 $bookId"
            Models.BookItem(Models.SRC_FQ_NOVEL, bookId, fallbackTitle, "", false, "")
        }
        val cover = base.coverUrl.ifBlank { savedCoverUrl(base.sourceId, base.id) }
        if (cover.isNotBlank()) loadCover(cover)
        return if (cover != base.coverUrl) {
            Models.BookItem(base.sourceId, base.id, base.title, base.subtitle, base.isComic, cover)
        } else base
    }

    fun isItemDownloaded(bk: Models.BookItem, ch: Models.ChapterItem, isAudio: Boolean): Boolean {
        return if (isAudio) {
            val f = store.findDownloadedAudioForTone(bk.id, ch.id, selectedToneId)
            f != null && f.length() > 1024 && !CencDecryptor.isEncryptedMp4(f)
        } else if (bk.isComic) {
            store.isComicChapterCached(bk.sourceId, bk.id, ch.id)
        } else {
            store.isChapterCached(bk.sourceId, bk.id, ch.id)
        }
    }

    fun audioDisplayMeta(file: File): Triple<String, String, String> {
        // File path is .../audiobooks/<bookId>/<chapterId>_<toneId>.<ext>
        val bookId = file.parentFile?.name ?: ""
        val base = file.name.substringBeforeLast(".")
        val chapterId = base.substringBefore("_")
        val toneId = base.substringAfter("_", "")
        val savedTitle = prefs.getString("ameta_ch_${bookId}_$chapterId", null)
        val savedBook = prefs.getString("ameta_bk_${bookId}_$chapterId", null)
            ?: prefs.getString("ameta_bkname_$bookId", null)
        val savedTone = prefs.getString("ameta_tone_$toneId", null)
            ?.takeIf { it.isNotBlank() && it != "升级版" }
            ?: tones.firstOrNull { it.id == toneId }?.name
            ?: AudioEngine.lookupCachedToneName(appContext, toneId).takeIf { it.isNotBlank() }
            ?: if (toneId.isNotBlank()) "音色$toneId" else ""
        if (!savedTitle.isNullOrBlank() && !savedBook.isNullOrBlank()) {
            return Triple(savedTitle, savedBook, savedTone)
        }
        // Fallback for older files downloaded before metadata persistence:
        var bookName = savedBook ?: ""
        if (bookName.isBlank() && bookId.isNotBlank()) {
            val fromCache = store.cacheDisplayTitle("fq_novel_$bookId")
            if (fromCache != "fq_novel_$bookId") bookName = fromCache
        }
        if (bookName.isBlank() && bookId.isNotBlank()) {
            bookName = store.shelf().firstOrNull { it.id == bookId }?.title
                ?: historyList().firstOrNull { it.book.id == bookId }?.book?.title
                ?: if (currentBook?.id == bookId) currentBook?.title ?: "" else ""
        }
        var chTitle = savedTitle ?: ""
        if (chTitle.isBlank() && bookId.isNotBlank() && chapterId.isNotBlank()) {
            val tocJson = prefs.getString("toc_cache_fq_novel_$bookId", "[]")
            try {
                val arr = JSONArray(tocJson)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("id") == chapterId) {
                        chTitle = o.optString("t")
                        break
                    }
                }
            } catch (_: Throwable) {}
            if (chTitle.isBlank() && currentBook?.id == bookId) {
                chTitle = catalog.firstOrNull { it.id == chapterId }?.title ?: ""
            }
        }
        return Triple(chTitle.ifBlank { file.name }, bookName.ifBlank { "未知书籍" }, savedTone)
    }

    private fun saveAudioMeta(bk: Models.BookItem, ch: Models.ChapterItem, toneId: String = selectedToneId, toneName: String = selectedToneName) {
        val ed = prefs.edit()
            .putString("ameta_bkname_${bk.id}", bk.title)
            .putString("ameta_bk_${bk.id}_${ch.id}", bk.title)
            .putString("ameta_ch_${bk.id}_${ch.id}", ch.title)
        if (toneId.isNotBlank() && toneName.isNotBlank()) {
            ed.putString("ameta_tone_$toneId", toneName)
        }
        ed.apply()
    }

    fun isToneDownloaded(bk: Models.BookItem, ch: Models.ChapterItem, toneId: String): Boolean {
        val f = store.findDownloadedAudioForTone(bk.id, ch.id, toneId)
        return f != null && f.length() > 1024 && !CencDecryptor.isEncryptedMp4(f)
    }

    fun playOfficialAudio(downloadOnly: Boolean = false, keepPosition: Boolean = false) {
        val bk = currentBook ?: return
        if (catalog.isEmpty()) return
        val ch = catalog[chapterIdx]
        val reqTone = selectedToneId
        val reqToneName = selectedToneName
        speech.stop()
        if (!downloadOnly) {
            if (keepPosition && audioPosMs > 1000) {
                pendingSeekMs = audioPosMs
                resumeToastPending = false
            } else {
                val (savedPos, savedDur, _) = getAudioProgress(bk, ch)
                if (savedPos > 3000 && (savedDur <= 0 || savedPos < savedDur - 4000)) {
                    pendingSeekMs = savedPos
                    resumeToastPending = true
                } else {
                    pendingSeekMs = 0
                    resumeToastPending = false
                }
            }
            audio.stop()
        }
        saveProgress(bk, chapterIdx, ch.title, isAudio = true)

        if (!downloadOnly) {
            val local = store.findDownloadedAudioForTone(bk.id, ch.id, reqTone)
            if (local != null && !CencDecryptor.isEncryptedMp4(local)) {
                audioStatus = "离线播放 · $reqToneName"
                audio.playSource(local.absolutePath, true)
                return
            }
        }
        if (!isOnline()) {
            audioStatus = "未联网且「$reqToneName」音色未下载"
            toast(audioStatus)
            return
        }
        audioStatus = if (downloadOnly) "正在下载「$reqToneName」…" else "正在切换至「$reqToneName」…"
        if (downloadOnly) singleAudioDownloading = true
        io.execute {
            try {
                val track = AudioEngine.fetchAudioTrack(appContext, bk.id, ch.id, reqTone)
                val dest = store.audioFile(bk.id, ch.id, track.toneId, track.mimeOrExt)
                if (!dest.exists() || dest.length() < 1024 || CencDecryptor.isEncryptedMp4(dest)) {
                    AudioEngine.downloadAudio(track.url, dest, track.encryptionKey, track.isEncrypt)
                }
                val fellBack = track.toneId != reqTone
                val actualName = tones.firstOrNull { it.id == track.toneId }?.name
                    ?: if (fellBack) "音色 ${track.toneId}" else reqToneName
                saveAudioMeta(bk, ch, track.toneId, actualName)
                main.post {
                    singleAudioDownloading = false
                    if (fellBack) {
                        toast("本章暂不支持「$reqToneName」，已回退到「$actualName」")
                    }
                    if (downloadOnly) {
                        audioStatus = "下载完成 · $actualName · ${dest.length() / 1024} KB"
                        toast("已下载离线音频（$actualName）")
                    } else {
                        audioStatus = "播放中 · $actualName"
                        audio.playSource(dest.absolutePath, true)
                    }
                }
            } catch (e: Throwable) {
                val msg = e.message ?: "官方朗读暂不可用"
                main.post {
                    singleAudioDownloading = false
                    audioStatus = msg
                    toast(msg)
                }
            }
        }
    }

    fun toggleAudioPlayPause() {
        if (audio.isPlaying || audio.isPaused) audio.togglePause()
        else playOfficialAudio(downloadOnly = false)
    }

    fun setSpeed(rate: Float) {
        audioSpeed = rate
        audio.setSpeed(rate)
        speech.setSpeed(rate)
        prefs.edit().putFloat("audio_speed", rate).apply()
        toast("语速 ${fmtSpeed(rate)}")
    }

    fun fmtSpeed(s: Float): String = if (kotlin.math.abs(s - Math.round(s)) < 0.01f) "${Math.round(s)}.0x" else "${s}x"

    fun loadTones() {
        val bk = currentBook ?: return
        io.execute {
            val list = AudioEngine.fetchTones(appContext, bk.id)
            main.post {
                tones.clear()
                tones.addAll(list)
            }
        }
    }

    fun pickTone(t: AudioEngine.VoiceTone) {
        selectedToneId = t.id
        selectedToneName = t.name
        prefs.edit().putString("tone_id", t.id).putString("tone_name", t.name).apply()
        toast("正在切换：${t.name}")
        playOfficialAudio(downloadOnly = false, keepPosition = true)
    }

    // ---------- Batch / Selected Chapter Download ----------

    fun cancelDownload() {
        dlCancelFlag = true
        main.removeCallbacks(dlSpeedTicker)
        dlActivePool?.shutdownNow()
        dlActivePool = null
        dlProgress = null
        dlSpeedText = ""
        dlDoneCount = 0
        dlTotalCount = 0
        dlPercent = 0f
    }

    fun startSelectedDownload(isAudio: Boolean, onDone: () -> Unit) {
        val bk = currentBook ?: return
        val rawIndices = dlSelected.entries.filter { it.value }.map { it.key }.sorted()
        if (rawIndices.isEmpty()) {
            toast("请先选择章节")
            return
        }
        val indices = rawIndices.filter { it in catalog.indices && !isItemDownloaded(bk, catalog[it], isAudio) }
        if (indices.isEmpty()) {
            toast("所选章节均已下载")
            return
        }
        dlCancelFlag = false
        dlDoneCount = 0
        dlTotalCount = indices.size
        dlPercent = 0f
        dlSpeedText = ""
        dlBytesTotal.set(0L)
        dlLastSpeedTimeMs = System.currentTimeMillis()
        dlLastSpeedBytes = 0L
        dlProgress = "准备并发下载…"
        main.removeCallbacks(dlSpeedTicker)
        main.postDelayed(dlSpeedTicker, 700L)
        val unit = if (!isAudio && bk.isComic) "话" else "章"
        val hook = object : AudioEngine.DownloadHook {
            override fun isCancelled(): Boolean = dlCancelFlag
            override fun onBytes(delta: Int) {
                if (delta > 0) dlBytesTotal.addAndGet(delta.toLong())
            }
        }
        io.execute {
            val okCount = AtomicInteger(0)
            val doneCount = AtomicInteger(0)
            val total = indices.size.coerceAtLeast(1)
            try {
                if (isAudio) {
                    val workers = minOf(3, indices.size).coerceAtLeast(1)
                    val pool = Executors.newFixedThreadPool(workers)
                    dlActivePool = pool
                    try {
                        val futures = indices.map { idx ->
                            pool.submit {
                                if (dlCancelFlag || idx !in catalog.indices) return@submit
                                val ch = catalog[idx]
                                try {
                                    val existing = store.findDownloadedAudioForTone(bk.id, ch.id, selectedToneId)
                                    if (existing != null && existing.length() > 1024 && !CencDecryptor.isEncryptedMp4(existing)) {
                                        okCount.incrementAndGet()
                                    } else {
                                        val track = AudioEngine.fetchAudioTrack(appContext, bk.id, ch.id, selectedToneId)
                                        if (dlCancelFlag) return@submit
                                        val dest = store.audioFile(bk.id, ch.id, track.toneId, track.mimeOrExt)
                                        AudioEngine.downloadAudio(track.url, dest, track.encryptionKey, track.isEncrypt, hook)
                                        val tName = tones.firstOrNull { it.id == track.toneId }?.name ?: selectedToneName
                                        saveAudioMeta(bk, ch, track.toneId, tName)
                                        okCount.incrementAndGet()
                                    }
                                } catch (e: Throwable) {
                                    if (!dlCancelFlag) Log.w("PurpleRead", "audio dl err idx=$idx: ${e.message}")
                                } finally {
                                    if (!dlCancelFlag) {
                                        val done = doneCount.incrementAndGet()
                                        main.post {
                                            dlDoneCount = done
                                            dlPercent = (done.toFloat() / total).coerceIn(0f, 1f)
                                            dlProgress = "并发${workers}路 · ${ch.title}"
                                        }
                                    }
                                }
                            }
                        }
                        futures.forEach {
                            try {
                                it.get()
                            } catch (_: Throwable) {}
                        }
                    } finally {
                        pool.shutdownNow()
                        if (dlActivePool === pool) dlActivePool = null
                    }
                } else if (bk.isComic) {
                    val referer = sourceManager.findById(bk.sourceId)?.let {
                        try {
                            JSONObject(it.rawJson).optString("baseUrl", "")
                        } catch (_: Throwable) {
                            ""
                        }
                    }.orEmpty()
                    for ((k, idx) in indices.withIndex()) {
                        if (dlCancelFlag) break
                        if (idx !in catalog.indices) continue
                        val ch = catalog[idx]
                        main.post {
                            dlDoneCount = k
                            dlPercent = (k.toFloat() / total).coerceIn(0f, 1f)
                            dlProgress = ch.title
                        }
                        try {
                            val pages = SourceClient.comicPages(appContext, bk, ch)
                            val pTotal = pages.size.coerceAtLeast(1)
                            val pageOk = AtomicInteger(0)
                            val pageDone = AtomicInteger(0)
                            val workers = minOf(4, pages.size).coerceAtLeast(1)
                            val pool = Executors.newFixedThreadPool(workers)
                            dlActivePool = pool
                            try {
                                val futures = pages.indices.map { p ->
                                    pool.submit {
                                        if (dlCancelFlag) return@submit
                                        val dest = store.comicPageFile(bk.sourceId, bk.id, ch.id, p)
                                        if (dest.exists() && dest.length() > 512) {
                                            pageOk.incrementAndGet()
                                        } else {
                                            var conn: HttpURLConnection? = null
                                            try {
                                                dest.parentFile?.let { parent ->
                                                    if (!parent.exists()) parent.mkdirs()
                                                }
                                                conn = URL(pages[p].url).openConnection() as HttpURLConnection
                                                conn.connectTimeout = 12000
                                                conn.readTimeout = 20000
                                                conn.setRequestProperty(
                                                    "User-Agent",
                                                    "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0 Mobile Safari/537.36"
                                                )
                                                conn.setRequestProperty("Accept", "image/webp,image/apng,image/*,*/*;q=0.8")
                                                conn.setRequestProperty("Connection", "keep-alive")
                                                if (referer.isNotBlank()) {
                                                    conn.setRequestProperty("Referer", referer)
                                                }
                                                val code = conn.responseCode
                                                val ctype = (conn.contentType ?: "").lowercase()
                                                if (code !in 200..299 || ctype.startsWith("text/")) {
                                                    dest.delete()
                                                } else {
                                                    conn.inputStream.use { input ->
                                                        java.io.BufferedOutputStream(FileOutputStream(dest), 65536).use { out ->
                                                            val buf = ByteArray(65536)
                                                            while (true) {
                                                                if (dlCancelFlag) {
                                                                    dest.delete()
                                                                    return@submit
                                                                }
                                                                val n = input.read(buf)
                                                                if (n == -1) break
                                                                out.write(buf, 0, n)
                                                                dlBytesTotal.addAndGet(n.toLong())
                                                            }
                                                        }
                                                    }
                                                    if (dest.length() > 512) pageOk.incrementAndGet() else dest.delete()
                                                }
                                            } catch (_: Throwable) {
                                                dest.delete()
                                            } finally {
                                                conn?.disconnect()
                                            }
                                        }
                                        if (!dlCancelFlag) {
                                            val curPageDone = pageDone.incrementAndGet()
                                            val subPct = ((k + curPageDone.toFloat() / pTotal) / total).coerceIn(0f, 1f)
                                            main.post {
                                                dlPercent = subPct
                                                dlProgress = "${ch.title} ($curPageDone/${pages.size}页)"
                                            }
                                        }
                                    }
                                }
                                futures.forEach {
                                    try {
                                        it.get()
                                    } catch (_: Throwable) {}
                                }
                            } finally {
                                pool.shutdownNow()
                                if (dlActivePool === pool) dlActivePool = null
                            }
                            if (pageOk.get() > 0) {
                                okCount.incrementAndGet()
                            } else {
                                store.deleteRecursive(store.comicChapterDirReadOnly(bk.sourceId, bk.id, ch.id))
                            }
                        } catch (e: Throwable) {
                            if (!dlCancelFlag) Log.w("PurpleRead", "comic dl err idx=$idx: ${e.message}")
                        }
                        if (!dlCancelFlag) {
                            val done = doneCount.incrementAndGet()
                            main.post {
                                dlDoneCount = done
                                dlPercent = (done.toFloat() / total).coerceIn(0f, 1f)
                            }
                        }
                    }
                } else {
                    val workers = minOf(4, indices.size).coerceAtLeast(1)
                    val pool = Executors.newFixedThreadPool(workers)
                    dlActivePool = pool
                    try {
                        val futures = indices.map { idx ->
                            pool.submit {
                                if (dlCancelFlag || idx !in catalog.indices) return@submit
                                val ch = catalog[idx]
                                try {
                                    if (!store.isChapterCached(bk.sourceId, bk.id, ch.id)) {
                                        val text = SourceClient.novelContent(appContext, bk, ch)
                                        if (dlCancelFlag) return@submit
                                        store.writeCachedChapter(bk.sourceId, bk.id, ch.id, text)
                                        dlBytesTotal.addAndGet(text.toByteArray(Charsets.UTF_8).size.toLong())
                                    }
                                    okCount.incrementAndGet()
                                } catch (e: Throwable) {
                                    if (!dlCancelFlag) Log.w("PurpleRead", "novel dl err idx=$idx: ${e.message}")
                                } finally {
                                    if (!dlCancelFlag) {
                                        val done = doneCount.incrementAndGet()
                                        main.post {
                                            dlDoneCount = done
                                            dlPercent = (done.toFloat() / total).coerceIn(0f, 1f)
                                            dlProgress = "并发${workers}路 · ${ch.title}"
                                        }
                                    }
                                }
                            }
                        }
                        futures.forEach {
                            try {
                                it.get()
                            } catch (_: Throwable) {}
                        }
                    } finally {
                        pool.shutdownNow()
                        if (dlActivePool === pool) dlActivePool = null
                    }
                }
            } finally {
                val ok = okCount.get()
                val cancelled = dlCancelFlag
                main.post {
                    main.removeCallbacks(dlSpeedTicker)
                    dlActivePool = null
                    dlProgress = null
                    dlSpeedText = ""
                    dlDoneCount = 0
                    dlTotalCount = 0
                    dlPercent = 0f
                    dlSelected.clear()
                    dlRangeStart = -1
                    toast(if (cancelled) "已取消（完成 $ok/${indices.size} $unit）" else "完成 $ok/${indices.size} $unit")
                    onDone()
                }
            }
        }
    }

    fun scanLocalTxtFiles(): List<File> {
        val dirs = listOfNotNull(
            appContext.getExternalFilesDir(null),
            File("/sdcard/Download"),
            File("/sdcard/Documents"),
        )
        val out = mutableListOf<File>()
        dirs.forEach { d ->
            if (d.isDirectory) {
                d.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.endsWith(".txt", ignoreCase = true) && f.length() > 10) out.add(f)
                }
            }
        }
        return out
    }

    fun importTxt(file: File, onDone: (Models.BookItem) -> Unit) {
        io.execute {
            try {
                val item = store.importTxtFile(file)
                main.post {
                    toast("导入成功：${item.title}")
                    onDone(item)
                }
            } catch (e: Throwable) {
                toast("导入失败：${e.message}")
            }
        }
    }

    fun importLegadoUrl(url: String, onDone: () -> Unit) {
        io.execute {
            try {
                val n = sourceManager.importLegadoFromUrl(url)
                main.post {
                    toast("已导入 $n 个书源")
                    onDone()
                }
            } catch (e: Throwable) {
                toast("导入失败：${e.message}")
            }
        }
    }

    fun release() {
        audio.stop()
        speech.stop()
        io.shutdownNow()
    }
}
