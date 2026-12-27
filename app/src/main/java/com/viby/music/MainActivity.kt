package com.viby.music

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.viby.music.ui.navigation.VibyApp
import com.viby.music.ui.theme.VibyAmoledTheme
import com.viby.music.ui.viewmodel.VibyViewModel
import com.viby.music.ui.viewmodel.VibyViewModelFactory

class MainActivity : ComponentActivity() {

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Media3 gracefully handles notification visibility if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )

        ensureNotificationPermission()

        val app = application as VibyApplication

        setContent {
            val settings by app.preferences.settings.collectAsState()
            VibyAmoledTheme(accentPreset = settings.accentPreset) {
                val viewModel: VibyViewModel = viewModel(
                    factory = VibyViewModelFactory(
                        repository = app.repository,
                        playerController = app.playerController,
                        preferences = app.preferences,
                        downloadManager = app.downloadManager
                    )
                )
                VibyApp(
                    viewModel = viewModel,
                    audioProcessor = app.audioProcessor
                )
            }
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
