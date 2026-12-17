package com.lowkey.music

import android.Manifest
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.lowkey.music.ui.LowkeyViewModel
import com.lowkey.music.ui.screens.LowkeyAppScreen
import com.lowkey.music.ui.theme.LowkeyTheme

class MainActivity : ComponentActivity() {
    private val viewModel: LowkeyViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Media3 PlaybackService automatically posts notification once permission is granted */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()

        setContent {
            LowkeyTheme {
                val state by viewModel.uiState.collectAsState()
                LowkeyAppScreen(
                    state = state,
                    viewModel = viewModel,
                    onEnterPiP = { enterYouTubePiP() },
                    onRequestNotificationPermission = { requestNotificationPermissionIfNeeded(forcePrompt = true) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshGreetingFromPhoneClock()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (viewModel.uiState.value.activeYouTubeVideo != null) {
            enterYouTubePiP()
        }
    }

    private fun enterYouTubePiP() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    private fun requestNotificationPermissionIfNeeded(forcePrompt: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted || forcePrompt) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
