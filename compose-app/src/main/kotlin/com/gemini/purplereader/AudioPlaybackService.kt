package com.gemini.purplereader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder

object AppHolder {
    @Volatile
    private var instance: ReaderController? = null

    fun controller(context: Context): ReaderController {
        return instance ?: synchronized(this) {
            instance ?: ReaderController(context.applicationContext).also { instance = it }
        }
    }
}

class AudioPlaybackService : Service() {
    private lateinit var session: MediaSession
    private lateinit var nm: NotificationManager
    private var lastTitle: String = "紫阅听书"
    private var lastBook: String = "紫阅阅读"
    private var lastPosMs: Int = 0
    private var lastDurMs: Int = 0
    private var lastSpeed: Float = 1.0f
    private var lastPlaying: Boolean = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel()
        session = MediaSession(this, "PurpleReadAudio").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    val c = AppHolder.controller(applicationContext)
                    if (!c.audioPlaying) c.toggleAudioPlayPause()
                }

                override fun onPause() {
                    val c = AppHolder.controller(applicationContext)
                    if (c.audioPlaying) c.toggleAudioPlayPause()
                    else if (c.ttsPlaying) c.speech.toggle()
                }

                override fun onSkipToNext() {
                    AppHolder.controller(applicationContext).playNextChapterAudio()
                }

                override fun onSkipToPrevious() {
                    AppHolder.controller(applicationContext).playPrevChapterAudio()
                }

                override fun onSeekTo(pos: Long) {
                    AppHolder.controller(applicationContext).audio.seekTo(pos.toInt())
                }

                override fun onStop() {
                    AppHolder.controller(applicationContext).stopAllAudio()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val c = AppHolder.controller(applicationContext)
        when (intent?.action) {
            ACTION_PREV -> c.playPrevChapterAudio()
            ACTION_TOGGLE -> {
                if (c.ttsPlaying) c.speech.toggle()
                else c.toggleAudioPlayPause()
            }
            ACTION_NEXT -> c.playNextChapterAudio()
            ACTION_STOP -> {
                c.stopAllAudio()
                if (!c.keepAlive) {
                    stopSelf()
                }
                return if (c.keepAlive) START_STICKY else START_NOT_STICKY
            }
            ACTION_DISABLE_KEEP_ALIVE -> {
                c.toggleKeepAlive(false)
                return START_NOT_STICKY
            }
            ACTION_SYNC -> {
                val playing = intent.getBooleanExtra(EXTRA_PLAYING, false)
                val paused = intent.getBooleanExtra(EXTRA_PAUSED, false)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "紫阅听书"
                val book = intent.getStringExtra(EXTRA_BOOK) ?: "紫阅阅读"
                val pos = intent.getIntExtra(EXTRA_POS, 0)
                val dur = intent.getIntExtra(EXTRA_DUR, 0)
                val speed = intent.getFloatExtra(EXTRA_SPEED, 1.0f)
                val keepAlive = intent.getBooleanExtra(EXTRA_KEEP_ALIVE, c.keepAlive)
                val keepAliveSub = intent.getStringExtra(EXTRA_KEEP_ALIVE_SUB) ?: "点击返回阅读 · 可在设置中关闭"
                applyState(playing, paused, title, book, pos, dur, speed, keepAlive, keepAliveSub)
            }
        }
        return if (c.keepAlive) START_STICKY else START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "紫阅听书播放",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun promoteForeground(notif: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(
                    NOTIF_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Throwable) {
            nm.notify(NOTIF_ID, notif)
        }
    }

    fun applyState(
        playing: Boolean,
        paused: Boolean,
        title: String,
        bookTitle: String,
        posMs: Int,
        durMs: Int,
        speed: Float,
        keepAlive: Boolean = false,
        keepAliveSub: String = "点击返回阅读 · 可在设置中关闭",
    ) {
        if (!playing && !paused) {
            try {
                session.setPlaybackState(
                    PlaybackState.Builder()
                        .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                        .build()
                )
            } catch (_: Throwable) {}
            if (keepAlive) {
                promoteForeground(buildKeepAliveNotification(keepAliveSub))
                return
            }
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Throwable) {}
            nm.cancel(NOTIF_ID)
            stopSelf()
            return
        }

        lastTitle = title.ifBlank { "紫阅听书" }
        lastBook = bookTitle.ifBlank { "紫阅阅读" }
        lastPosMs = posMs.coerceAtLeast(0)
        lastDurMs = durMs.coerceAtLeast(0)
        lastSpeed = speed
        lastPlaying = playing

        val meta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, lastTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, lastBook)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "紫阅阅读")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, lastDurMs.toLong())
            .build()
        session.setMetadata(meta)

        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val pbState = PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                lastPosMs.toLong(),
                if (playing) lastSpeed else 0f,
            )
            .build()
        session.setPlaybackState(pbState)
        session.isActive = true

        val notif = buildNotification(playing)
        if (playing || keepAlive) {
            promoteForeground(notif)
        } else {
            try {
                stopForeground(STOP_FOREGROUND_DETACH)
            } catch (_: Throwable) {}
            nm.notify(NOTIF_ID, notif)
        }
    }

    private fun buildKeepAliveNotification(subText: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, ComposeMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("紫阅阅读 · 后台保活中")
            .setContentText(subText.ifBlank { "点击返回阅读 · 可在设置中关闭" })
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "关闭保活",
                    actionPendingIntent(ACTION_DISABLE_KEEP_ALIVE, 5),
                ).build()
            )
            .build()
    }

    private fun actionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, AudioPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildNotification(playing: Boolean): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, ComposeMainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val style = Notification.MediaStyle()
            .setMediaSession(session.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(lastTitle)
            .setContentText(lastBook)
            .setContentIntent(contentIntent)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setStyle(style)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "上一章",
                    actionPendingIntent(ACTION_PREV, 1),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (playing) "暂停" else "播放",
                    actionPendingIntent(ACTION_TOGGLE, 2),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "下一章",
                    actionPendingIntent(ACTION_NEXT, 3),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "停止",
                    actionPendingIntent(ACTION_STOP, 4),
                ).build()
            )
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (instance === this) instance = null
        try {
            session.isActive = false
            session.release()
        } catch (_: Throwable) {}
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "purpleread_audio"
        private const val NOTIF_ID = 1001
        private const val ACTION_SYNC = "com.gemini.purplereader.ACTION_SYNC"
        private const val ACTION_PREV = "com.gemini.purplereader.ACTION_PREV"
        private const val ACTION_TOGGLE = "com.gemini.purplereader.ACTION_TOGGLE"
        private const val ACTION_NEXT = "com.gemini.purplereader.ACTION_NEXT"
        private const val ACTION_STOP = "com.gemini.purplereader.ACTION_STOP"
        private const val ACTION_DISABLE_KEEP_ALIVE = "com.gemini.purplereader.ACTION_DISABLE_KEEP_ALIVE"
        private const val EXTRA_PLAYING = "playing"
        private const val EXTRA_PAUSED = "paused"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_BOOK = "book"
        private const val EXTRA_POS = "pos"
        private const val EXTRA_DUR = "dur"
        private const val EXTRA_SPEED = "speed"
        private const val EXTRA_KEEP_ALIVE = "keep_alive"
        private const val EXTRA_KEEP_ALIVE_SUB = "keep_alive_sub"

        @Volatile
        var instance: AudioPlaybackService? = null

        fun sync(
            context: Context,
            playing: Boolean,
            paused: Boolean,
            title: String,
            bookTitle: String,
            posMs: Int,
            durMs: Int,
            speed: Float,
            keepAlive: Boolean = false,
            keepAliveSub: String = "点击返回阅读 · 可在设置中关闭",
        ) {
            val active = instance
            if (active != null) {
                active.applyState(playing, paused, title, bookTitle, posMs, durMs, speed, keepAlive, keepAliveSub)
                return
            }
            if (!playing && !keepAlive) return
            val i = Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_SYNC
                putExtra(EXTRA_PLAYING, playing)
                putExtra(EXTRA_PAUSED, paused)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_BOOK, bookTitle)
                putExtra(EXTRA_POS, posMs)
                putExtra(EXTRA_DUR, durMs)
                putExtra(EXTRA_SPEED, speed)
                putExtra(EXTRA_KEEP_ALIVE, keepAlive)
                putExtra(EXTRA_KEEP_ALIVE_SUB, keepAliveSub)
            }
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    context.startForegroundService(i)
                } else {
                    context.startService(i)
                }
            } catch (_: Throwable) {
                try {
                    context.startService(i)
                } catch (_: Throwable) {}
            }
        }
    }
}
