package com.audionovel.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.audionovel.app.ui.debug.DebugPlayerScreen
import com.audionovel.app.ui.debug.RequestNotificationPermission
import com.audionovel.app.ui.theme.AudioNovelTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single activity. In M4 it hosts only the temporary [DebugPlayerScreen] — the real
 * Navigation Compose graph (Library / Import / Generation / Player / Settings) lands
 * in M5.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AudioNovelTheme {
                RequestNotificationPermission()
                DebugPlayerScreen()
            }
        }
    }
}
