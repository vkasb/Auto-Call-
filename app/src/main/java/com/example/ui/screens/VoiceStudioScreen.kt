package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.VoiceClipEntity
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDurationDetailed
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatTimestamp
import com.example.ui.viewmodel.VoiceViewModel
import com.example.util.PermissionHelper

@Composable
fun VoiceStudioScreen(
    viewModel: VoiceViewModel
) {
    val context = LocalContext.current
    val studio by viewModel.studioState.collectAsStateWithLifecycle()
    val clips by viewModel.clips.collectAsStateWithLifecycle()
    val selectedClipId by viewModel.selectedClipId.collectAsStateWithLifecycle()
    val banner by viewModel.bannerMessage.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(PermissionHelper.hasPermission(context, Manifest.permission.RECORD_AUDIO))
    }
    var draftTitle by remember { mutableStateOf("Outreach Voice Clip") }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            viewModel.startRecording()
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAudioFile(uri)
        }
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopPreview() }
    }

    val activeClip = clips.firstOrNull { it.id == selectedClipId }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SectionHeader(
                    title = "Voice Studio & Audio Library",
                    subtitle = "Record via MediaRecorder or import .mp3 / .wav / .m4a audio"
                )
            }

            if (banner != null || studio.errorMessage != null) {
                item {
                    InfoBannerCard(
                        icon = Icons.Default.AudioFile,
                        title = "Studio Status",
                        body = studio.errorMessage ?: banner.orEmpty(),
                        accentColor = if (studio.errorMessage != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }

            // Active Audio Summary Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AudioFile,
                                contentDescription = "Active audio",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Selected for Call Campaigns",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = activeClip?.title ?: "No Audio Selected",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                        if (activeClip != null) {
                            StatusPill(
                                text = formatDurationMs(activeClip.durationMs),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            // Recorder Card
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (studio.isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Microphone Recorder",
                                style = MaterialTheme.typography.titleMedium
                            )
                            StatusPill(
                                text = when {
                                    studio.isRecording -> "RECORDING"
                                    studio.draft != null -> "DRAFT READY"
                                    else -> "IDLE"
                                },
                                color = when {
                                    studio.isRecording -> MaterialTheme.colorScheme.error
                                    studio.draft != null -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        // Real-time amplitude waveform Canvas
                        val barColor = if (studio.isRecording) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(72.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(trackColor.copy(alpha = 0.55f))
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val bars = studio.amplitudeBars
                                val maxBars = 40
                                val barWidth = (size.width / (maxBars * 1.5f)).coerceAtLeast(3f)
                                val gap = barWidth * 0.5f
                                val centerY = size.height / 2f
                                if (bars.isEmpty()) {
                                    drawLine(
                                        color = barColor.copy(alpha = 0.35f),
                                        start = Offset(0f, centerY),
                                        end = Offset(size.width, centerY),
                                        strokeWidth = 3f
                                    )
                                } else {
                                    bars.forEachIndexed { idx, amp ->
                                        val x = idx * (barWidth + gap)
                                        if (x + barWidth <= size.width) {
                                            val h = (size.height * amp).coerceAtLeast(6f)
                                            drawRoundRect(
                                                color = barColor,
                                                topLeft = Offset(x, centerY - h / 2f),
                                                size = Size(barWidth, h),
                                                cornerRadius = CornerRadius(4f, 4f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = if (studio.isRecording) {
                                formatDurationDetailed(studio.recordingElapsedMs)
                            } else if (studio.draft != null) {
                                "Draft Duration: ${formatDurationDetailed(studio.draft!!.durationMs)}"
                            } else {
                                "00:00.0"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (studio.isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )

                        if (studio.draft == null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (!studio.isRecording) {
                                    Button(
                                        onClick = {
                                            viewModel.clearMessages()
                                            if (hasMicPermission) {
                                                viewModel.startRecording()
                                            } else {
                                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("record_start_button")
                                    ) {
                                        Icon(Icons.Default.Mic, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(if (hasMicPermission) "Start Recording" else "Grant Mic & Record")
                                    }
                                } else {
                                    Button(
                                        onClick = { viewModel.stopRecording() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("record_stop_button")
                                    ) {
                                        Icon(Icons.Default.Stop, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Stop Recording")
                                    }
                                }
                            }
                        } else {
                            val draft = studio.draft!!
                            val isPlayingDraft = studio.playingPath == draft.filePath && studio.isPlaying
                            OutlinedTextField(
                                value = draftTitle,
                                onValueChange = { draftTitle = it },
                                label = { Text("Clip Title") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("draft_title_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { viewModel.togglePreview(draft.filePath) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("preview_draft_button")
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingDraft) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isPlayingDraft) "Pause" else "Preview")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.discardDraft() },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("rerecord_button")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Re-record")
                                }
                            }
                            Button(
                                onClick = {
                                    viewModel.saveRecordedDraft(draftTitle)
                                    draftTitle = "Outreach Voice Clip"
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("save_recording_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Save & Select for Calls")
                            }
                        }
                    }
                }
            }

            // Pick Audio File Button
            item {
                FilledTonalButton(
                    onClick = {
                        viewModel.clearMessages()
                        audioPickerLauncher.launch(arrayOf("audio/*"))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("pick_audio_file_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick Existing Audio (.mp3 / .wav / .m4a)")
                }
            }

            // Saved Clips List
            item {
                SectionHeader(
                    title = "Saved Audio Clips (${clips.size})",
                    subtitle = "Tap Use to set active voice clip for Auto-Call campaigns"
                )
            }

            if (clips.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Default.Mic,
                        title = "No Audio Selected",
                        description = "Record a message with your microphone or import an existing audio file above."
                    )
                }
            } else {
                items(clips, key = { it.id }) { clip ->
                    VoiceClipCard(
                        clip = clip,
                        isSelected = clip.id == selectedClipId,
                        isPlaying = studio.playingPath == clip.filePath && studio.isPlaying,
                        isActivePreview = studio.playingPath == clip.filePath,
                        playbackPosMs = studio.playbackPositionMs,
                        playbackDurationMs = studio.playbackDurationMs,
                        onTogglePlay = { viewModel.togglePreview(clip.filePath) },
                        onSeek = { viewModel.seekPreview(it) },
                        onSelect = { viewModel.selectActiveClip(clip.id) },
                        onDelete = { viewModel.deleteClip(clip) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun VoiceClipCard(
    clip: VoiceClipEntity,
    isSelected: Boolean,
    isPlaying: Boolean,
    isActivePreview: Boolean,
    playbackPosMs: Long,
    playbackDurationMs: Long,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            if (isSelected) 2.dp else 1.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .testTag("play_clip_${clip.id}")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clip.title,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatDurationMs(clip.durationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "• ${clip.sourceType} • ${formatTimestamp(clip.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_clip_${clip.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete clip",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (isActivePreview && playbackDurationMs > 0L) {
                Spacer(modifier = Modifier.height(6.dp))
                Slider(
                    value = playbackPosMs.toFloat().coerceIn(0f, playbackDurationMs.toFloat()),
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..playbackDurationMs.toFloat()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatDurationMs(playbackPosMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatDurationMs(playbackDurationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (isSelected) {
                    StatusPill(
                        text = "ACTIVE FOR CALLS",
                        color = MaterialTheme.colorScheme.secondary
                    )
                } else {
                    FilledTonalButton(
                        onClick = onSelect,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("select_clip_${clip.id}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Use for Calls")
                    }
                }
            }
        }
    }
}
