package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AutoVoiceApplication
import com.example.data.db.VoiceClipEntity
import com.example.engine.ActiveCampaignSnapshot
import com.example.util.DeviceReadinessSnapshot
import com.example.util.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DashboardSummary(
    val contactCount: Int = 0,
    val groupCount: Int = 0,
    val voiceClipCount: Int = 0,
    val selectedVoiceClip: VoiceClipEntity? = null,
    val reportCount: Int = 0,
    val activeCampaign: ActiveCampaignSnapshot = ActiveCampaignSnapshot()
)

class ReadinessViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AutoVoiceApplication).container

    private val _readiness = MutableStateFlow(PermissionHelper.inspectReadiness(application))
    val readiness: StateFlow<DeviceReadinessSnapshot> = _readiness

    val summary: StateFlow<DashboardSummary> = combine(
        container.repository.contactCount,
        container.repository.groupCount,
        container.repository.voiceClips,
        container.repository.campaignRunCount,
        container.settingsPreferences.settingsFlow,
        container.campaignStateBus.state
    ) { values ->
        val contacts = values[0] as Int
        val groups = values[1] as Int
        @Suppress("UNCHECKED_CAST")
        val clips = values[2] as List<VoiceClipEntity>
        val runs = values[3] as Int
        val settings = values[4] as com.example.data.repository.OutreachSettings
        val active = values[5] as ActiveCampaignSnapshot
        val selectedClip = clips.firstOrNull { it.id == settings.selectedVoiceClipId }
        DashboardSummary(
            contactCount = contacts,
            groupCount = groups,
            voiceClipCount = clips.size,
            selectedVoiceClip = selectedClip,
            reportCount = runs,
            activeCampaign = active
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardSummary()
    )

    fun refreshReadiness() {
        _readiness.value = PermissionHelper.inspectReadiness(getApplication())
    }
}
