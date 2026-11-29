package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class RecordedDraft(
    val filePath: String,
    val durationMs: Long
)

data class AudioStudioUiState(
    val isRecording: Boolean = false,
    val recordingElapsedMs: Long = 0L,
    val amplitudeBars: List<Float> = emptyList(),
    val draft: RecordedDraft? = null,
    val playingPath: String? = null,
    val isPlaying: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val playbackDurationMs: Long = 0L,
    val errorMessage: String? = null
)

class AudioStudioManager(private val appContext: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(AudioStudioUiState())
    val uiState: StateFlow<AudioStudioUiState> = _uiState.asStateFlow()

    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingStartTime: Long = 0L
    private var recordingTickerJob: Job? = null

    private var player: MediaPlayer? = null
    private var playbackTickerJob: Job? = null

    private fun audioDir(): File = File(appContext.filesDir, "audio").apply { mkdirs() }

    fun startRecording(): Boolean {
        stopPreview()
        discardDraft()
        return try {
            val outFile = File(audioDir(), "rec_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(appContext)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            recordingFile = outFile
            recordingStartTime = System.currentTimeMillis()
            _uiState.value = _uiState.value.copy(
                isRecording = true,
                recordingElapsedMs = 0L,
                amplitudeBars = emptyList(),
                errorMessage = null
            )

            recordingTickerJob?.cancel()
            recordingTickerJob = scope.launch {
                val bars = ArrayDeque<Float>(40)
                while (isActive && recorder != null) {
                    val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    val norm = (amp / 32767f).coerceIn(0.05f, 1f)
                    if (bars.size >= 40) bars.removeFirst()
                    bars.addLast(norm)
                    _uiState.value = _uiState.value.copy(
                        recordingElapsedMs = System.currentTimeMillis() - recordingStartTime,
                        amplitudeBars = bars.toList()
                    )
                    delay(100)
                }
            }
            true
        } catch (e: Exception) {
            releaseRecorder()
            _uiState.value = _uiState.value.copy(
                isRecording = false,
                errorMessage = "Microphone error: ${e.message ?: "Unable to start recording"}"
            )
            false
        }
    }

    fun stopRecording(): RecordedDraft? {
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        val file = recordingFile
        val elapsed = (System.currentTimeMillis() - recordingStartTime).coerceAtLeast(0L)
        return try {
            recorder?.stop()
            releaseRecorder()
            if (file != null && file.exists() && file.length() > 0L) {
                val measured = extractDurationMs(file.absolutePath).takeIf { it > 0L } ?: elapsed
                val draft = RecordedDraft(file.absolutePath, measured)
                _uiState.value = _uiState.value.copy(
                    isRecording = false,
                    draft = draft,
                    errorMessage = null
                )
                draft
            } else {
                _uiState.value = _uiState.value.copy(
                    isRecording = false,
                    errorMessage = "Recording was empty."
                )
                null
            }
        } catch (e: Exception) {
            releaseRecorder()
            file?.delete()
            _uiState.value = _uiState.value.copy(
                isRecording = false,
                errorMessage = "Recording stopped too early: ${e.message ?: "Error"}"
            )
            null
        }
    }

    fun discardDraft() {
        val path = _uiState.value.draft?.filePath ?: return
        if (_uiState.value.playingPath == path) stopPreview()
        runCatching { File(path).delete() }
        _uiState.value = _uiState.value.copy(draft = null)
    }

    fun clearDraftReferenceOnly() {
        _uiState.value = _uiState.value.copy(draft = null)
    }

    suspend fun importAudioUri(uri: Uri): Result<Triple<String, String, Long>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = getDisplayName(uri) ?: "audio_${System.currentTimeMillis()}.mp3"
                val ext = displayName.substringAfterLast('.', "mp3").lowercase()
                    .replace(Regex("[^a-z0-9]"), "").ifBlank { "mp3" }
                val destFile = File(audioDir(), "imp_${System.currentTimeMillis()}.$ext")
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Cannot read selected audio file")

                val durationMs = extractDurationMs(destFile.absolutePath)
                val title = displayName.substringBeforeLast('.').ifBlank { "Imported Audio" }
                Triple(title, destFile.absolutePath, durationMs)
            }
        }

    fun togglePreview(filePath: String) {
        val current = _uiState.value
        if (current.playingPath == filePath && player != null) {
            if (current.isPlaying) {
                runCatching { player?.pause() }
                playbackTickerJob?.cancel()
                _uiState.value = current.copy(isPlaying = false)
            } else {
                runCatching { player?.start() }
                _uiState.value = current.copy(isPlaying = true)
                startPlaybackTicker()
            }
            return
        }

        stopPreview()
        val file = File(filePath)
        if (!file.exists()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Audio file no longer exists on disk.")
            return
        }

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(filePath)
                prepare()
                setOnCompletionListener {
                    stopPreview()
                }
                start()
            }
            player = mp
            _uiState.value = _uiState.value.copy(
                playingPath = filePath,
                isPlaying = true,
                playbackPositionMs = 0L,
                playbackDurationMs = mp.duration.toLong().coerceAtLeast(1L),
                errorMessage = null
            )
            startPlaybackTicker()
        } catch (e: Exception) {
            stopPreview()
            _uiState.value = _uiState.value.copy(
                errorMessage = "Unable to play audio: ${e.message ?: "Unsupported format"}"
            )
        }
    }

    fun seekPreview(positionMs: Long) {
        runCatching {
            player?.seekTo(positionMs.toInt())
            _uiState.value = _uiState.value.copy(playbackPositionMs = positionMs)
        }
    }

    fun stopPreview() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        runCatching {
            player?.stop()
        }
        runCatching {
            player?.release()
        }
        player = null
        _uiState.value = _uiState.value.copy(
            playingPath = null,
            isPlaying = false,
            playbackPositionMs = 0L,
            playbackDurationMs = 0L
        )
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    private fun startPlaybackTicker() {
        playbackTickerJob?.cancel()
        playbackTickerJob = scope.launch {
            while (isActive && player != null) {
                val pos = runCatching { player?.currentPosition?.toLong() ?: 0L }.getOrDefault(0L)
                _uiState.value = _uiState.value.copy(playbackPositionMs = pos)
                delay(150)
            }
        }
    }

    private fun releaseRecorder() {
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
    }

    private fun getDisplayName(uri: Uri): String? {
        return appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
    }

    fun extractDurationMs(filePath: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
