package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AutoVoiceApplication
import com.example.data.db.VoiceClipEntity
import com.example.engine.AudioStudioUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VoiceViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AutoVoiceApplication).container
    private val repo = container.repository
    private val prefs = container.settingsPreferences
    private val studio = container.audioStudioManager

    val studioState: StateFlow<AudioStudioUiState> = studio.uiState
    val clips: StateFlow<List<VoiceClipEntity>> = repo.voiceClips
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedClipId: StateFlow<Long> = prefs.settingsFlow
        .map { it.selectedVoiceClipId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -1L)

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    fun startRecording() {
        studio.startRecording()
    }

    fun stopRecording() {
        studio.stopRecording()
    }

    fun discardDraft() {
        studio.discardDraft()
    }

    fun saveRecordedDraft(title: String) {
        val draft = studio.uiState.value.draft ?: return
        val cleanTitle = title.trim().ifBlank { "Voice Recording" }
        viewModelScope.launch {
            val id = repo.saveVoiceClip(
                title = cleanTitle,
                filePath = draft.filePath,
                sourceType = "RECORDED",
                durationMs = draft.durationMs,
                mimeType = "audio/mp4"
            )
            prefs.setSelectedVoiceClipId(id)
            studio.clearDraftReferenceOnly()
            _bannerMessage.value = "Saved & selected \"$cleanTitle\""
        }
    }

    fun importAudioFile(uri: Uri) {
        viewModelScope.launch {
            studio.importAudioUri(uri)
                .onSuccess { (title, path, durationMs) ->
                    val id = repo.saveVoiceClip(
                        title = title,
                        filePath = path,
                        sourceType = "IMPORTED",
                        durationMs = durationMs,
                        mimeType = "audio/*"
                    )
                    prefs.setSelectedVoiceClipId(id)
                    _bannerMessage.value = "Imported & selected \"$title\""
                }
                .onFailure { err ->
                    _bannerMessage.value = err.message ?: "Failed to import audio file"
                }
        }
    }

    fun togglePreview(path: String) {
        studio.togglePreview(path)
    }

    fun seekPreview(ms: Long) {
        studio.seekPreview(ms)
    }

    fun stopPreview() {
        studio.stopPreview()
    }

    fun selectActiveClip(clipId: Long) {
        viewModelScope.launch {
            prefs.setSelectedVoiceClipId(clipId)
            _bannerMessage.value = "Active campaign audio updated"
        }
    }

    fun deleteClip(clip: VoiceClipEntity) {
        viewModelScope.launch {
            if (studio.uiState.value.playingPath == clip.filePath) {
                studio.stopPreview()
            }
            if (selectedClipId.value == clip.id) {
                prefs.setSelectedVoiceClipId(-1L)
            }
            repo.deleteVoiceClip(clip)
            _bannerMessage.value = "Deleted \"${clip.title}\""
        }
    }

    fun clearMessages() {
        _bannerMessage.value = null
        studio.clearError()
    }
}
