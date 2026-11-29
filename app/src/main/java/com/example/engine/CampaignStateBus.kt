package com.example.engine

import com.example.data.db.CampaignRunStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CampaignCommand {
    PAUSE,
    RESUME,
    STOP,
    SKIP_CURRENT,
    PLAY_AUDIO_NOW
}

data class ActiveCampaignSnapshot(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val campaignId: Long? = null,
    val channel: String? = null,
    val groupName: String = "",
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentContactName: String = "",
    val currentContactPhone: String = "",
    val callStateLabel: String = "IDLE",
    val phaseLabel: String = "",
    val lastEventMessage: String = "",
    val status: String = CampaignRunStatus.COMPLETED
)

class CampaignStateBus {
    private val _state = MutableStateFlow(ActiveCampaignSnapshot())
    val state: StateFlow<ActiveCampaignSnapshot> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<CampaignCommand>(extraBufferCapacity = 16)
    val commands: SharedFlow<CampaignCommand> = _commands.asSharedFlow()

    fun update(transform: (ActiveCampaignSnapshot) -> ActiveCampaignSnapshot) {
        _state.value = transform(_state.value)
    }

    fun reset() {
        _state.value = ActiveCampaignSnapshot()
    }

    fun sendCommand(command: CampaignCommand) {
        _commands.tryEmit(command)
    }
}
