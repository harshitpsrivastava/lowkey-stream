package com.lowkey.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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

    private val localAudioPicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        val persistedUris = mutableListOf<Uri>()
        uris.forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                persistedUris += uri
            } catch (error: SecurityException) {
                viewModel.reportStatusMessage("Could not keep access to ${uri.lastPathSegment ?: "one selected file"}. Try choosing it again.")
            }
        }
        viewModel.addLocalAudio(persistedUris)
    }

    private val localFolderPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            viewModel.addLocalFolder(treeUri)
        } catch (error: SecurityException) {
            viewModel.reportStatusMessage("Could not keep access to that folder. Try choosing a different audio folder.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()

        setContent {
            val state by viewModel.uiState.collectAsState()
            LowkeyTheme(themeId = state.appearanceThemeId) {
                LowkeyAppScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestNotificationPermission = { requestNotificationPermissionIfNeeded(forcePrompt = true) },
                    onPickLocalAudio = { localAudioPicker.launch(arrayOf("audio/*")) },
                    onPickLocalFolder = { localFolderPicker.launch(null) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshGreetingFromPhoneClock()
        viewModel.retryPendingUpdateInstallIfPermitted()
        viewModel.checkGitHubUpdatesIfStale()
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
