package com.lowkey.music

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.lowkey.music.ui.LowkeyViewModel
import com.lowkey.music.ui.screens.LowkeyAppScreen
import com.lowkey.music.ui.theme.LowkeyTheme
import com.lowkey.music.voice.VoiceSearchController
import com.lowkey.music.voice.VoiceSearchPhase
import com.lowkey.music.voice.VoiceSearchState

class MainActivity : ComponentActivity() {
    private val viewModel: LowkeyViewModel by viewModels()
    private var voiceSearchState by mutableStateOf(VoiceSearchState())
    private lateinit var voiceSearchController: VoiceSearchController
    private var expectingInAppResult = false

    private inline fun launchInAppPicker(action: () -> Unit) {
        expectingInAppResult = true
        try {
            action()
        } catch (err: Exception) {
            expectingInAppResult = false
            throw err
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Media3 PlaybackService automatically posts notification once permission is granted */ }

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginInlineVoiceSearch()
        } else {
            // Permission declined: automatically fall back to system voice prompt (no RECORD_AUDIO needed).
            if (hasSystemVoicePrompt()) {
                launchSystemVoicePrompt()
            } else {
                voiceSearchState = VoiceSearchState(
                    phase = VoiceSearchPhase.ERROR,
                    errorMessage = "Microphone permission is required for voice search.",
                    canFallbackToSystem = false
                )
            }
        }
    }

    private val systemVoiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotBlank()) {
            viewModel.searchAll(spoken)
        }
    }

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

    private val exportPlaylistsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportPlaylistsToUri(uri)
    }

    private val importPlaylistsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importPlaylistsFromUri(uri)
    }

    private fun hasSystemVoicePrompt(): Boolean {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        return intent.resolveActivity(packageManager) != null
    }

    private fun launchSystemVoicePrompt() {
        voiceSearchController.cancel()
        viewModel.pauseIfPlaying()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a song, artist, or playlist")
        }
        try {
            launchInAppPicker { systemVoiceLauncher.launch(intent) }
        } catch (_: ActivityNotFoundException) {
            viewModel.reportStatusMessage("Voice search is not available on this device.")
        }
    }

    private fun beginInlineVoiceSearch() {
        viewModel.pauseIfPlaying()
        if (!voiceSearchController.isAvailable() && hasSystemVoicePrompt()) {
            launchSystemVoicePrompt()
            return
        }
        voiceSearchController.startListening()
    }

    private fun handleVoiceSearchToggle() {
        if (voiceSearchState.phase == VoiceSearchPhase.LISTENING) {
            voiceSearchController.stopAndFinish()
            return
        }
        if (voiceSearchState.phase == VoiceSearchPhase.PROCESSING) {
            voiceSearchController.cancel()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            beginInlineVoiceSearch()
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voiceSearchController = VoiceSearchController(
            context = this,
            canFallbackToSystem = ::hasSystemVoicePrompt,
            onStateChanged = { voiceSearchState = it },
            onFinalQuery = { spoken -> viewModel.searchAll(spoken) }
        )
        requestNotificationPermissionIfNeeded()

        setContent {
            val state by viewModel.uiState.collectAsState()
            LowkeyTheme(themeId = state.appearanceThemeId) {
                LowkeyAppScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestNotificationPermission = { requestNotificationPermissionIfNeeded(forcePrompt = true) },
                    onPickLocalAudio = { launchInAppPicker { localAudioPicker.launch(arrayOf("audio/*")) } },
                    onPickLocalFolder = { launchInAppPicker { localFolderPicker.launch(null) } },
                    onExportPlaylists = { launchInAppPicker { exportPlaylistsLauncher.launch("lowkey-playlists.json") } },
                    onImportPlaylists = { launchInAppPicker { importPlaylistsLauncher.launch(arrayOf("application/json", "text/plain")) } },
                    voiceSearchState = voiceSearchState,
                    onStartVoiceSearch = { handleVoiceSearchToggle() },
                    onCancelVoiceSearch = { voiceSearchController.cancel() }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppStarted()
    }

    override fun onResume() {
        super.onResume()
        expectingInAppResult = false
        viewModel.refreshGreetingFromPhoneClock()
        viewModel.retryPendingUpdateInstallIfPermitted()
        viewModel.runStartupStorageMaintenance()
        viewModel.checkGitHubUpdatesIfStale()
    }

    override fun onStop() {
        // Re-show the notice when returning from background, not on config changes or in-app pickers.
        viewModel.onAppStopped(isChangingConfigurations || expectingInAppResult)
        // Release the microphone immediately when app goes to background.
        if (::voiceSearchController.isInitialized) {
            voiceSearchController.cancel()
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (::voiceSearchController.isInitialized) {
            voiceSearchController.release()
        }
        super.onDestroy()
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
