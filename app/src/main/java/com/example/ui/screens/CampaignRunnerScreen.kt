package com.example.ui.screens

import android.Manifest
import android.os.Build
import android.telephony.SmsMessage
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SpeakerPhone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.GroupWithCount
import com.example.data.db.LogStatus
import com.example.data.db.OutreachChannel
import com.example.data.db.VoiceClipEntity
import com.example.engine.ActiveCampaignSnapshot
import com.example.engine.CampaignCommand
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatDurationMs
import com.example.ui.viewmodel.CampaignsViewModel
import com.example.ui.viewmodel.WhatsAppRunnerState
import com.example.util.PermissionHelper
import kotlin.math.roundToInt

@Composable
fun CampaignRunnerScreen(
    viewModel: CampaignsViewModel,
    initialChannel: String,
    initialGroupId: Long?,
    onGoToContacts: () -> Unit,
    onGoToVoice: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val voiceClips by viewModel.voiceClips.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeService by viewModel.activeServiceState.collectAsStateWithLifecycle()
    val whatsAppState by viewModel.whatsAppState.collectAsStateWithLifecycle()
    val banner by viewModel.bannerMessage.collectAsStateWithLifecycle()

    var selectedChannel by remember { mutableStateOf(initialChannel) }
    var selectedGroupId by remember { mutableStateOf(initialGroupId) }

    LaunchedEffect(initialChannel) { selectedChannel = initialChannel }
    LaunchedEffect(initialGroupId) { if (initialGroupId != null) selectedGroupId = initialGroupId }

    var readiness by remember { mutableStateOf(PermissionHelper.inspectReadiness(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                readiness = PermissionHelper.inspectReadiness(context)
                viewModel.onHostLifecycleResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        readiness = PermissionHelper.inspectReadiness(context)
    }

    val attachmentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.pickWhatsAppAttachment(uri)
    }

    val selectedGroup: GroupWithCount? = groups.firstOrNull { it.group.id == selectedGroupId }
    val selectedVoiceClip: VoiceClipEntity? = voiceClips.firstOrNull { it.id == settings.selectedVoiceClipId }

    // Form state per channel
    var callCampaignName by remember { mutableStateOf("") }
    var answerWaitSec by remember(settings.callAnswerWaitSec) { mutableIntStateOf(settings.callAnswerWaitSec) }
    var ringTimeoutSec by remember(settings.callRingTimeoutSec) { mutableIntStateOf(settings.callRingTimeoutSec) }
    var callGapSec by remember(settings.callGapSec) { mutableIntStateOf(settings.callGapSec) }
    var speakerVolPct by remember(settings.callVolumePercent) { mutableIntStateOf(settings.callVolumePercent) }

    var smsCampaignName by remember { mutableStateOf("") }
    var smsTemplate by remember { mutableStateOf("Hello {name}, ") }
    var smsDelaySec by remember(settings.smsDelaySec) { mutableIntStateOf(settings.smsDelaySec) }

    var waCampaignName by remember { mutableStateOf("") }
    var waTemplate by remember { mutableStateOf("Hello {name}, ") }
    var waOutcomeNote by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionHeader(
                    title = "Campaign Runner",
                    subtitle = "Sequential Call, SMS, and Guided WhatsApp execution"
                )
            }

            if (banner != null) {
                item {
                    InfoBannerCard(
                        icon = Icons.Default.Info,
                        title = "Campaign Notice",
                        body = banner.orEmpty(),
                        accentColor = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item {
                val channels = listOf(OutreachChannel.CALL, OutreachChannel.SMS, OutreachChannel.WHATSAPP)
                val labels = listOf("Voice Call", "SMS", "WhatsApp")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    channels.forEachIndexed { idx, ch ->
                        SegmentedButton(
                            selected = selectedChannel == ch,
                            onClick = {
                                viewModel.clearBanner()
                                selectedChannel = ch
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = channels.size),
                            modifier = Modifier.testTag("channel_tab_$ch")
                        ) {
                            Text(labels[idx])
                        }
                    }
                }
            }

            // Live ForegroundService Deck if Call or SMS is currently running
            if (activeService.isRunning) {
                item {
                    ActiveBackgroundCampaignCard(
                        state = activeService,
                        onPause = { viewModel.sendServiceCommand(CampaignCommand.PAUSE) },
                        onResume = { viewModel.sendServiceCommand(CampaignCommand.RESUME) },
                        onSkip = { viewModel.sendServiceCommand(CampaignCommand.SKIP_CURRENT) },
                        onPlayNow = { viewModel.sendServiceCommand(CampaignCommand.PLAY_AUDIO_NOW) },
                        onStop = { viewModel.sendServiceCommand(CampaignCommand.STOP) }
                    )
                }
            }

            // Target Group Selector
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Target Contact Group", style = MaterialTheme.typography.titleMedium)
                        if (groups.isEmpty()) {
                            Text(
                                text = "0 Groups found. Create a group and add contacts first.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(onClick = onGoToContacts, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Text("Go to Contacts & Groups")
                            }
                        } else {
                            GroupDropdownSelector(
                                label = "Group",
                                groups = groups,
                                selectedGroupId = selectedGroupId,
                                onSelectGroup = { selectedGroupId = it }
                            )
                        }
                    }
                }
            }

            when (selectedChannel) {
                OutreachChannel.CALL -> {
                    item {
                        InfoBannerCard(
                            icon = Icons.Default.SpeakerPhone,
                            title = "Speakerphone Playback Mode",
                            body = "Speakerphone acoustic playback is used because Android restricts direct uplink audio injection into cellular calls.",
                            accentColor = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (!readiness.callReady) {
                        item {
                            val needed = buildList {
                                add(Manifest.permission.CALL_PHONE)
                                add(Manifest.permission.READ_PHONE_STATE)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    add(Manifest.permission.ANSWER_PHONE_CALLS)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }.toTypedArray()
                            InfoBannerCard(
                                icon = Icons.Default.Warning,
                                title = "Call Permissions Required",
                                body = "Grant CALL_PHONE, READ_PHONE_STATE, and ANSWER_PHONE_CALLS to place, monitor, and end calls.",
                                accentColor = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { permLauncher.launch(needed) },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("Grant Call Permissions")
                            }
                        }
                    }

                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = callCampaignName,
                                    onValueChange = { callCampaignName = it },
                                    label = { Text("Campaign Name (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("call_campaign_name_input")
                                )

                                Text("Voice Clip", style = MaterialTheme.typography.titleSmall)
                                if (voiceClips.isEmpty()) {
                                    Text(
                                        "No Audio Selected. Record or pick an audio file in Voice Studio.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    OutlinedButton(onClick = onGoToVoice, modifier = Modifier.minimumInteractiveComponentSize()) {
                                        Text("Open Voice Studio")
                                    }
                                } else {
                                    VoiceClipDropdown(
                                        clips = voiceClips,
                                        selectedClip = selectedVoiceClip,
                                        onSelect = { viewModel.selectVoiceClip(it.id) }
                                    )
                                }

                                ConfigSliderRow(
                                    label = "Answer Wait Delay",
                                    valueLabel = "${answerWaitSec}s",
                                    value = answerWaitSec.toFloat(),
                                    range = 2f..30f,
                                    onValueChange = { answerWaitSec = it.roundToInt() }
                                )
                                ConfigSliderRow(
                                    label = "Max Call / Ring Timeout",
                                    valueLabel = "${ringTimeoutSec}s",
                                    value = ringTimeoutSec.toFloat(),
                                    range = 15f..90f,
                                    onValueChange = { ringTimeoutSec = it.roundToInt() }
                                )
                                ConfigSliderRow(
                                    label = "Gap Between Calls",
                                    valueLabel = "${callGapSec}s",
                                    value = callGapSec.toFloat(),
                                    range = 1f..30f,
                                    onValueChange = { callGapSec = it.roundToInt() }
                                )
                                ConfigSliderRow(
                                    label = "Speakerphone Volume",
                                    valueLabel = "${speakerVolPct}%",
                                    value = speakerVolPct.toFloat(),
                                    range = 30f..100f,
                                    onValueChange = { speakerVolPct = it.roundToInt() }
                                )

                                Button(
                                    onClick = {
                                        val grp = selectedGroup ?: return@Button
                                        val clip = selectedVoiceClip ?: return@Button
                                        viewModel.startCallCampaign(
                                            campaignName = callCampaignName,
                                            group = grp,
                                            voiceClip = clip,
                                            answerWaitSec = answerWaitSec,
                                            ringTimeoutSec = ringTimeoutSec,
                                            gapSec = callGapSec,
                                            volumePercent = speakerVolPct
                                        )
                                    },
                                    enabled = !activeService.isRunning &&
                                        selectedGroup != null &&
                                        selectedGroup.memberCount > 0 &&
                                        selectedVoiceClip != null &&
                                        readiness.callReady,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("start_call_campaign_button")
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Start Auto-Call Campaign")
                                }
                            }
                        }
                    }
                }

                OutreachChannel.SMS -> {
                    if (!readiness.smsReady) {
                        item {
                            val needed = buildList {
                                add(Manifest.permission.SEND_SMS)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }.toTypedArray()
                            InfoBannerCard(
                                icon = Icons.Default.Warning,
                                title = "SEND_SMS Permission Required",
                                body = "Grant SEND_SMS so SmsManager can dispatch messages and log SENT / DELIVERED carrier receipts.",
                                accentColor = MaterialTheme.colorScheme.tertiary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { permLauncher.launch(needed) },
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("Grant SMS Permission")
                            }
                        }
                    }

                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = smsCampaignName,
                                    onValueChange = { smsCampaignName = it },
                                    label = { Text("Campaign Name (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("sms_campaign_name_input")
                                )
                                OutlinedTextField(
                                    value = smsTemplate,
                                    onValueChange = { smsTemplate = it },
                                    label = { Text("SMS Message Template") },
                                    minLines = 3,
                                    maxLines = 6,
                                    modifier = Modifier.fillMaxWidth().testTag("sms_template_input")
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AssistChip(
                                        onClick = { smsTemplate += "{name}" },
                                        label = { Text("+ {name}") }
                                    )
                                    AssistChip(
                                        onClick = { smsTemplate += "{phone}" },
                                        label = { Text("+ {phone}") }
                                    )
                                }
                                val smsStats = remember(smsTemplate) {
                                    SmsMessage.calculateLength(smsTemplate, false)
                                }
                                Text(
                                    text = "Segments: ${smsStats[0]} · Chars used: ${smsStats[1]} · Remaining in segment: ${smsStats[2]}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                ConfigSliderRow(
                                    label = "Delay Between SMS",
                                    valueLabel = "${smsDelaySec}s",
                                    value = smsDelaySec.toFloat(),
                                    range = 1f..30f,
                                    onValueChange = { smsDelaySec = it.roundToInt() }
                                )

                                Button(
                                    onClick = {
                                        val grp = selectedGroup ?: return@Button
                                        viewModel.startSmsCampaign(
                                            campaignName = smsCampaignName,
                                            group = grp,
                                            template = smsTemplate,
                                            delaySec = smsDelaySec
                                        )
                                    },
                                    enabled = !activeService.isRunning &&
                                        selectedGroup != null &&
                                        selectedGroup.memberCount > 0 &&
                                        smsTemplate.isNotBlank() &&
                                        readiness.smsReady,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("start_sms_campaign_button")
                                ) {
                                    Icon(Icons.Default.Sms, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Start SMS Campaign")
                                }
                            }
                        }
                    }
                }

                OutreachChannel.WHATSAPP -> {
                    item {
                        InfoBannerCard(
                            icon = Icons.AutoMirrored.Filled.Send,
                            title = "Guided Sequential WhatsApp Runner",
                            body = "Android & WhatsApp prohibit silent background bulk messaging. This runner opens WhatsApp via Intent.ACTION_SEND + FileProvider per contact, detects your return (ON_RESUME), and logs Sent / Failed / Skipped in your report.",
                            accentColor = MaterialTheme.colorScheme.secondary
                        )
                    }

                    if (whatsAppState.isRunning) {
                        item {
                            GuidedWhatsAppRunnerCard(
                                state = whatsAppState,
                                note = waOutcomeNote,
                                onNoteChange = { waOutcomeNote = it },
                                onOpenWhatsApp = { viewModel.openCurrentContactInWhatsApp() },
                                onConfirmStatus = { status ->
                                    viewModel.confirmWhatsAppContact(status, waOutcomeNote)
                                    waOutcomeNote = ""
                                },
                                onTogglePause = { viewModel.toggleWhatsAppPause() },
                                onStop = { viewModel.stopWhatsAppCampaign() }
                            )
                        }
                    } else {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = waCampaignName,
                                        onValueChange = { waCampaignName = it },
                                        label = { Text("Campaign Name (optional)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("wa_campaign_name_input")
                                    )
                                    OutlinedTextField(
                                        value = waTemplate,
                                        onValueChange = { waTemplate = it },
                                        label = { Text("WhatsApp Message") },
                                        minLines = 3,
                                        maxLines = 6,
                                        modifier = Modifier.fillMaxWidth().testTag("wa_template_input")
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        AssistChip(
                                            onClick = { waTemplate += "{name}" },
                                            label = { Text("+ {name}") }
                                        )
                                    }

                                    Text("Optional Attachment (PDF / Image / Audio / Doc)", style = MaterialTheme.typography.titleSmall)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilledTonalButton(
                                            onClick = { attachmentPicker.launch(arrayOf("*/*")) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("pick_wa_attachment_button")
                                        ) {
                                            Icon(Icons.Default.AttachFile, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(whatsAppState.attachment?.displayName ?: "Attach File")
                                        }
                                        if (whatsAppState.attachment != null) {
                                            IconButton(
                                                onClick = { viewModel.clearWhatsAppAttachment() },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Remove attachment")
                                            }
                                        }
                                    }

                                    Text("Target App", style = MaterialTheme.typography.titleSmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = whatsAppState.targetPackage == "com.whatsapp",
                                            onClick = { viewModel.setWhatsAppTargetPackage("com.whatsapp") },
                                            label = { Text("WhatsApp") }
                                        )
                                        FilterChip(
                                            selected = whatsAppState.targetPackage == "com.whatsapp.w4b",
                                            onClick = { viewModel.setWhatsAppTargetPackage("com.whatsapp.w4b") },
                                            label = { Text("WA Business") }
                                        )
                                        FilterChip(
                                            selected = whatsAppState.targetPackage == null,
                                            onClick = { viewModel.setWhatsAppTargetPackage(null) },
                                            label = { Text("Chooser") }
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            val grp = selectedGroup ?: return@Button
                                            viewModel.startWhatsAppCampaign(
                                                campaignName = waCampaignName,
                                                group = grp,
                                                messageTemplate = waTemplate
                                            )
                                        },
                                        enabled = selectedGroup != null &&
                                            selectedGroup.memberCount > 0 &&
                                            (waTemplate.isNotBlank() || whatsAppState.attachment != null),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("start_wa_campaign_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Start Guided WhatsApp Runner")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ActiveBackgroundCampaignCard(
    state: ActiveCampaignSnapshot,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSkip: () -> Unit,
    onPlayNow: () -> Unit,
    onStop: () -> Unit
) {
    val progress = if (state.totalCount > 0) {
        state.currentIndex.toFloat() / state.totalCount.toFloat()
    } else 0f

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LIVE ${state.channel} · ${state.currentIndex}/${state.totalCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (state.channel == OutreachChannel.CALL) {
                    StatusPill(
                        text = state.callStateLabel,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
            )
            Text(
                text = "${state.currentContactName} (${state.currentContactPhone})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = state.phaseLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            if (state.lastEventMessage.isNotBlank()) {
                Text(
                    text = state.lastEventMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
            if (state.channel == OutreachChannel.CALL) {
                OutlinedButton(
                    onClick = onPlayNow,
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Recipient Answered — Play Audio Now")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = if (state.isPaused) onResume else onPause,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("campaign_pause_resume_button")
                ) {
                    Icon(
                        imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (state.isPaused) "Resume" else "Pause")
                }
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier.height(48.dp).testTag("campaign_skip_button")
                ) {
                    Icon(Icons.Default.SkipNext, contentDescription = null)
                    Text("Skip")
                }
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(48.dp).testTag("campaign_stop_button")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Text("Stop")
                }
            }
        }
    }
}

@Composable
private fun GuidedWhatsAppRunnerCard(
    state: WhatsAppRunnerState,
    note: String,
    onNoteChange: (String) -> Unit,
    onOpenWhatsApp: () -> Unit,
    onConfirmStatus: (String) -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit
) {
    val contact = state.currentContact ?: return
    val progress = (state.currentIndex + 1).toFloat() / state.contacts.size.coerceAtLeast(1).toFloat()
    val previewMsg = state.messageTemplate
        .replace("{name}", contact.name, ignoreCase = true)
        .replace("{phone}", contact.phoneNormalized, ignoreCase = true)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.secondary)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CONTACT ${state.currentIndex + 1} OF ${state.contacts.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                StatusPill(
                    text = if (state.isPaused) "PAUSED" else "ACTIVE",
                    color = if (state.isPaused) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                )
            }
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())

            Text(text = contact.name, style = MaterialTheme.typography.headlineSmall)
            Text(
                text = contact.phoneNormalized,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(10.dp)
            ) {
                Column {
                    Text(
                        text = previewMsg.ifBlank { "(Attachment only)" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    state.attachment?.let { att ->
                        Spacer(modifier = Modifier.height(6.dp))
                        StatusPill(text = "FILE: ${att.displayName}", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            Button(
                onClick = onOpenWhatsApp,
                enabled = !state.isPaused,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("wa_open_current_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open in WhatsApp")
            }

            if (state.returnedFromWhatsApp || state.waitingForReturnConfirm) {
                Text(
                    text = if (state.returnedFromWhatsApp) {
                        "Returned from WhatsApp — log result for ${contact.name}:"
                    } else {
                        "After sending in WhatsApp, return here and confirm:"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            OutlinedTextField(
                value = note,
                onValueChange = onNoteChange,
                label = { Text("Optional status note") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onConfirmStatus(LogStatus.SENT) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("wa_mark_sent_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sent")
                }
                OutlinedButton(
                    onClick = { onConfirmStatus(LogStatus.FAILED) },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("wa_mark_failed_button")
                ) {
                    Text("Failed")
                }
                OutlinedButton(
                    onClick = { onConfirmStatus(LogStatus.SKIPPED) },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("wa_mark_skipped_button")
                ) {
                    Text("Skip")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onTogglePause,
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text(if (state.isPaused) "Resume" else "Pause")
                }
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Stop Campaign", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun VoiceClipDropdown(
    clips: List<VoiceClipEntity>,
    selectedClip: VoiceClipEntity?,
    onSelect: (VoiceClipEntity) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = selectedClip?.let { "${it.title} (${formatDurationMs(it.durationMs)})" }
                    ?: "No Audio Selected",
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            clips.forEach { clip ->
                DropdownMenuItem(
                    text = { Text("${clip.title} · ${formatDurationMs(clip.durationMs)}") },
                    onClick = {
                        onSelect(clip)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ConfigSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}
