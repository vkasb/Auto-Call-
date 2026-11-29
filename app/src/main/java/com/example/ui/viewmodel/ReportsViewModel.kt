package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AutoVoiceApplication
import com.example.data.db.CampaignWithLogs
import com.example.data.db.LogStatus
import com.example.util.CsvExporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReportsAggregate(
    val totalCampaigns: Int = 0,
    val totalAttempts: Int = 0,
    val successCount: Int = 0,
    val failedOrNoAnswerCount: Int = 0,
    val skippedCount: Int = 0
)

class ReportsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AutoVoiceApplication).container
    private val repo = container.repository

    private val _channelFilter = MutableStateFlow<String?>(null) // null = ALL
    val channelFilter: StateFlow<String?> = _channelFilter.asStateFlow()

    val campaigns: StateFlow<List<CampaignWithLogs>> = combine(
        repo.campaignsWithLogs,
        _channelFilter
    ) { all, filter ->
        if (filter == null) all else all.filter { it.run.channel == filter }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aggregate: StateFlow<ReportsAggregate> = campaigns.combine(_channelFilter) { list, _ ->
        val logs = list.flatMap { it.logs }
        ReportsAggregate(
            totalCampaigns = list.size,
            totalAttempts = logs.size,
            successCount = logs.count { LogStatus.isSuccess(it.status) },
            failedOrNoAnswerCount = logs.count {
                it.status == LogStatus.FAILED ||
                    it.status == LogStatus.NO_ANSWER ||
                    it.status == LogStatus.INTERRUPTED
            },
            skippedCount = logs.count { it.status == LogStatus.SKIPPED }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReportsAggregate())

    private val _exportMessage = MutableStateFlow<String?>(null)
    val exportMessage: StateFlow<String?> = _exportMessage.asStateFlow()

    fun setChannelFilter(channel: String?) {
        _channelFilter.value = channel
    }

    fun clearExportMessage() {
        _exportMessage.value = null
    }

    fun exportToDownloads(singleCampaign: CampaignWithLogs? = null) {
        val targetList = if (singleCampaign != null) listOf(singleCampaign) else campaigns.value
        if (targetList.isEmpty()) {
            _exportMessage.value = "No report data to export."
            return
        }
        viewModelScope.launch {
            val csv = CsvExporter.buildCampaignCsv(targetList)
            val prefix = if (singleCampaign != null) {
                "campaign_${singleCampaign.run.id}_${singleCampaign.run.channel.lowercase()}"
            } else {
                "autovoice_report_${_channelFilter.value?.lowercase() ?: "all"}"
            }
            val fileName = "${prefix}_${System.currentTimeMillis()}.csv"
            CsvExporter.saveToDownloads(getApplication(), fileName, csv)
                .onSuccess { location ->
                    _exportMessage.value = "Saved CSV to $location"
                }
                .onFailure { err ->
                    _exportMessage.value = "CSV export failed: ${err.message ?: "Error"}"
                }
        }
    }

    fun exportToUri(uri: Uri, singleCampaign: CampaignWithLogs? = null) {
        val targetList = if (singleCampaign != null) listOf(singleCampaign) else campaigns.value
        if (targetList.isEmpty()) {
            _exportMessage.value = "No report data to export."
            return
        }
        viewModelScope.launch {
            val csv = CsvExporter.buildCampaignCsv(targetList)
            CsvExporter.writeToUri(getApplication(), uri, csv)
                .onSuccess { _exportMessage.value = "CSV report exported successfully." }
                .onFailure { err -> _exportMessage.value = "Export failed: ${err.message}" }
        }
    }

    fun deleteCampaign(campaignId: Long) {
        viewModelScope.launch {
            repo.deleteCampaignRun(campaignId)
            _exportMessage.value = "Campaign report deleted."
        }
    }
}
