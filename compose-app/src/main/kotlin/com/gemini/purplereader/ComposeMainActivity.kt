package com.gemini.purplereader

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
            !controller.audioPlaying &&
            !controller.audioPaused &&
            !controller.ttsPlaying
        ) {
            controller.stopAllAudio()
        }
    }
}
