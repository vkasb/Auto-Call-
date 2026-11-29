package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AutoVoiceApplication
import com.example.data.db.CampaignLogEntity
import com.example.data.db.CampaignRunStatus
import com.example.data.db.ContactEntity
import com.example.data.db.GroupWithCount
import com.example.data.db.LogStatus
import com.example.data.db.OutreachChannel
import com.example.data.db.VoiceClipEntity
import com.example.data.repository.OutreachSettings
import com.example.engine.ActiveCampaignSnapshot
import com.example.engine.CallCampaignService
import com.example.engine.CampaignCommand
import com.example.engine.SmsCampaignService
import com.example.engine.WhatsAppAttachment
import com.example.engine.WhatsAppLauncher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class WhatsAppRunnerState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val campaignId: Long? = null,
    val groupName: String = "",
    val contacts: List<ContactEntity> = emptyList(),
    val currentIndex: Int = 0,
    val messageTemplate: String = "",
    val attachment: WhatsAppAttachment? = null,
    val targetPackage: String? = "com.whatsapp", // "com.whatsapp", "com.whatsapp.w4b", or null
    val waitingForReturnConfirm: Boolean = false,
    val returnedFromWhatsApp: Boolean = false,
    val completedCount: Int = 0,
    val failedCount: Int = 0,
    val skippedCount: Int = 0
) {
    val currentContact: ContactEntity?
        get() = contacts.getOrNull(currentIndex)
}

class CampaignsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AutoVoiceApplication).container
    private val repo = container.repository
    private val prefs = container.settingsPreferences
    private val bus = container.campaignStateBus

    val groups: StateFlow<List<GroupWithCount>> = repo.groupsWithCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceClips: StateFlow<List<VoiceClipEntity>> = repo.voiceClips
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<OutreachSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OutreachSettings())

    val activeServiceState: StateFlow<ActiveCampaignSnapshot> = bus.state

    private val _whatsAppState = MutableStateFlow(WhatsAppRunnerState())
    val whatsAppState: StateFlow<WhatsAppRunnerState> = _whatsAppState.asStateFlow()

    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    fun clearBanner() {
        _bannerMessage.value = null
    }

    fun selectVoiceClip(clipId: Long) {
        viewModelScope.launch { prefs.setSelectedVoiceClipId(clipId) }
    }

    fun updateCallSettings(answerWait: Int, ringTimeout: Int, gap: Int, volume: Int) {
        viewModelScope.launch {
            prefs.updateCallSettings(answerWait, ringTimeout, gap, volume)
        }
    }

    fun updateSmsDelay(delaySec: Int) {
        viewModelScope.launch { prefs.setSmsDelaySec(delaySec) }
    }

    fun startCallCampaign(
        campaignName: String,
        group: GroupWithCount,
        voiceClip: VoiceClipEntity,
        answerWaitSec: Int,
        ringTimeoutSec: Int,
        gapSec: Int,
        volumePercent: Int
    ) {
        if (activeServiceState.value.isRunning) {
            _bannerMessage.value = "Another background campaign is already running."
            return
        }
        if (group.memberCount == 0) {
            _bannerMessage.value = "Selected group has 0 contacts."
            return
        }
        viewModelScope.launch {
            prefs.updateCallSettings(answerWaitSec, ringTimeoutSec, gapSec, volumePercent)
            val title = campaignName.trim().ifBlank { "Voice Call · ${group.group.name}" }
            val config = "Wait ${answerWaitSec}s · Max ${ringTimeoutSec}s · Gap ${gapSec}s · Audio: ${voiceClip.title}"
            val campaignId = repo.createCampaignRun(
                name = title,
                channel = OutreachChannel.CALL,
                groupId = group.group.id,
                groupName = group.group.name,
                totalCount = group.memberCount,
                configSummary = config
            )
            CallCampaignService.start(
                context = getApplication(),
                campaignId = campaignId,
                groupId = group.group.id,
                voicePath = voiceClip.filePath,
                answerWaitSec = answerWaitSec,
                ringTimeoutSec = ringTimeoutSec,
                gapSec = gapSec,
                volumePercent = volumePercent
            )
        }
    }

    fun startSmsCampaign(
        campaignName: String,
        group: GroupWithCount,
        template: String,
        delaySec: Int
    ) {
        if (activeServiceState.value.isRunning) {
            _bannerMessage.value = "Another background campaign is already running."
            return
        }
        if (group.memberCount == 0) {
            _bannerMessage.value = "Selected group has 0 contacts."
            return
        }
        if (template.isBlank()) {
            _bannerMessage.value = "Enter an SMS message template first."
            return
        }
        viewModelScope.launch {
            prefs.setSmsDelaySec(delaySec)
            val title = campaignName.trim().ifBlank { "SMS Blast · ${group.group.name}" }
            val config = "Delay ${delaySec}s · Length ${template.length} chars"
            val campaignId = repo.createCampaignRun(
                name = title,
                channel = OutreachChannel.SMS,
                groupId = group.group.id,
                groupName = group.group.name,
                totalCount = group.memberCount,
                configSummary = config
            )
            SmsCampaignService.start(
                context = getApplication(),
                campaignId = campaignId,
                groupId = group.group.id,
                template = template,
                delaySec = delaySec
            )
        }
    }

    fun sendServiceCommand(command: CampaignCommand) {
        bus.sendCommand(command)
    }

    // --- Guided WhatsApp Runner ---
    fun pickWhatsAppAttachment(uri: Uri) {
        viewModelScope.launch {
            WhatsAppLauncher.copyAttachmentToAppStorage(getApplication(), uri)
                .onSuccess { attachment ->
                    _whatsAppState.value = _whatsAppState.value.copy(attachment = attachment)
                    _bannerMessage.value = "Attached \"${attachment.displayName}\""
                }
                .onFailure { err ->
                    _bannerMessage.value = err.message ?: "Failed to attach file"
                }
        }
    }

    fun clearWhatsAppAttachment() {
        _whatsAppState.value = _whatsAppState.value.copy(attachment = null)
    }

    fun setWhatsAppTargetPackage(pkg: String?) {
        _whatsAppState.value = _whatsAppState.value.copy(targetPackage = pkg)
    }

    fun startWhatsAppCampaign(
        campaignName: String,
        group: GroupWithCount,
        messageTemplate: String
    ) {
        if (group.memberCount == 0) {
            _bannerMessage.value = "Selected group has 0 contacts."
            return
        }
        if (messageTemplate.isBlank() && _whatsAppState.value.attachment == null) {
            _bannerMessage.value = "Enter a message or attach a file before starting."
            return
        }
        viewModelScope.launch {
            val withContacts = repo.getGroupWithContactsOnce(group.group.id)
            val contacts = withContacts?.contacts.orEmpty()
            if (contacts.isEmpty()) {
                _bannerMessage.value = "No contacts found in group."
                return@launch
            }
            val att = _whatsAppState.value.attachment
            val title = campaignName.trim().ifBlank { "WhatsApp · ${group.group.name}" }
            val config = buildString {
                append("Guided Sequential")
                if (att != null) append(" · Attachment: ${att.displayName}")
            }
            val campaignId = repo.createCampaignRun(
                name = title,
                channel = OutreachChannel.WHATSAPP,
                groupId = group.group.id,
                groupName = group.group.name,
                totalCount = contacts.size,
                configSummary = config
            )
            _whatsAppState.value = _whatsAppState.value.copy(
                isRunning = true,
                isPaused = false,
                campaignId = campaignId,
                groupName = group.group.name,
                contacts = contacts,
                currentIndex = 0,
                messageTemplate = messageTemplate,
                waitingForReturnConfirm = false,
                returnedFromWhatsApp = false,
                completedCount = 0,
                failedCount = 0,
                skippedCount = 0
            )
        }
    }

    fun openCurrentContactInWhatsApp() {
        val st = _whatsAppState.value
        if (!st.isRunning || st.isPaused) return
        val contact = st.currentContact ?: return
        val personalized = st.messageTemplate
            .replace("{name}", contact.name, ignoreCase = true)
            .replace("{phone}", contact.phoneNormalized, ignoreCase = true)

        WhatsAppLauncher.launchWhatsAppSend(
            context = getApplication(),
            phoneNormalized = contact.phoneNormalized,
            messageText = personalized,
            attachment = st.attachment,
            targetPackage = st.targetPackage
        ).onSuccess {
            _whatsAppState.value = st.copy(
                waitingForReturnConfirm = true,
                returnedFromWhatsApp = false
            )
        }.onFailure { err ->
            _bannerMessage.value = "Could not open WhatsApp: ${err.message ?: "No compatible app"}"
        }
    }

    fun onHostLifecycleResumed() {
        val st = _whatsAppState.value
        if (st.isRunning && st.waitingForReturnConfirm) {
            _whatsAppState.value = st.copy(returnedFromWhatsApp = true)
        }
    }

    fun confirmWhatsAppContact(status: String, notes: String = "") {
        val st = _whatsAppState.value
        val campaignId = st.campaignId ?: return
        val contact = st.currentContact ?: return

        viewModelScope.launch {
            repo.insertCampaignLog(
                CampaignLogEntity(
                    campaignId = campaignId,
                    contactId = contact.id,
                    contactName = contact.name,
                    phoneNumber = contact.phoneNormalized,
                    channel = OutreachChannel.WHATSAPP,
                    status = status,
                    notes = notes.ifBlank {
                        when (status) {
                            LogStatus.SENT -> "Sent via WhatsApp (${st.attachment?.displayName ?: "Text"})"
                            LogStatus.FAILED -> "Marked failed by operator"
                            else -> "Skipped by operator"
                        }
                    }
                )
            )

            val newCompleted = st.completedCount + if (status == LogStatus.SENT) 1 else 0
            val newFailed = st.failedCount + if (status == LogStatus.FAILED) 1 else 0
            val newSkipped = st.skippedCount + if (status == LogStatus.SKIPPED) 1 else 0
            val nextIdx = st.currentIndex + 1

            if (nextIdx >= st.contacts.size) {
                repo.updateCampaignRunStatus(campaignId, CampaignRunStatus.COMPLETED, System.currentTimeMillis())
                _whatsAppState.value = st.copy(
                    isRunning = false,
                    isPaused = false,
                    waitingForReturnConfirm = false,
                    returnedFromWhatsApp = false,
                    completedCount = newCompleted,
                    failedCount = newFailed,
                    skippedCount = newSkipped
                )
                _bannerMessage.value = "WhatsApp campaign completed ($newCompleted sent, $newFailed failed, $newSkipped skipped)."
            } else {
                _whatsAppState.value = st.copy(
                    currentIndex = nextIdx,
                    waitingForReturnConfirm = false,
                    returnedFromWhatsApp = false,
                    completedCount = newCompleted,
                    failedCount = newFailed,
                    skippedCount = newSkipped
                )
            }
        }
    }

    fun toggleWhatsAppPause() {
        val st = _whatsAppState.value
        if (!st.isRunning) return
        val newPaused = !st.isPaused
        _whatsAppState.value = st.copy(isPaused = newPaused)
        st.campaignId?.let { cid ->
            viewModelScope.launch {
                repo.updateCampaignRunStatus(
                    cid,
                    if (newPaused) CampaignRunStatus.PAUSED else CampaignRunStatus.RUNNING
                )
            }
        }
    }

    fun stopWhatsAppCampaign() {
        val st = _whatsAppState.value
        val cid = st.campaignId
        viewModelScope.launch {
            if (cid != null) {
                repo.updateCampaignRunStatus(cid, CampaignRunStatus.STOPPED, System.currentTimeMillis())
            }
            _whatsAppState.value = WhatsAppRunnerState(
                attachment = st.attachment,
                targetPackage = st.targetPackage
            )
            _bannerMessage.value = "WhatsApp campaign stopped."
        }
    }
}
