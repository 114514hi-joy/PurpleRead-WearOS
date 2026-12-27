package com.gemini.purplereader

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

class ComposeMainActivity : ComponentActivity() {
    private lateinit var controller: ReaderController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = AppHolder.controller(applicationContext)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !controller.prefs.getBoolean("notif_perm_asked", false)
        ) {
            controller.prefs.edit().putBoolean("notif_perm_asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1002)
        }
        setContent {
            val baseDensity = LocalDensity.current
            val scaledDensity = Density(
                density = baseDensity.density * controller.uiScale,
                fontScale = baseDensity.fontScale * controller.uiScale,
            )
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                PurpleWearTheme {
                    PurpleReadWearApp(controller)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Keep ReaderController alive while audio/TTS playback is active in foreground service.
        if (::controller.isInitialized &&
            !controller.keepAlive &&
            controller.dlProgress == null &&
            !controller.audioPlaying &&
            !controller.audioPaused &&
            !controller.ttsPlaying
        ) {
            controller.stopAllAudio()
        }
    }
}
