package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.CampaignLogEntity
import com.example.data.db.CampaignWithLogs
import com.example.data.db.OutreachChannel
import com.example.ui.components.ChannelBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryKpiCard
import com.example.ui.components.formatTimestamp
import com.example.ui.components.logStatusColor
import com.example.ui.components.runStatusColor
import com.example.ui.viewmodel.ReportsViewModel

@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel
) {
    val campaigns by viewModel.campaigns.collectAsStateWithLifecycle()
    val aggregate by viewModel.aggregate.collectAsStateWithLifecycle()
    val channelFilter by viewModel.channelFilter.collectAsStateWithLifecycle()
    val exportMessage by viewModel.exportMessage.collectAsStateWithLifecycle()

    var expandedCampaignId by remember { mutableStateOf<Long?>(null) }
    var pendingSaveAsCampaign by remember { mutableStateOf<CampaignWithLogs?>(null) }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.exportToUri(uri, pendingSaveAsCampaign)
        }
        pendingSaveAsCampaign = null
    }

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
                    title = "Campaign Reports",
                    subtitle = "Real Room-persisted outcomes & RFC-4180 CSV export"
                )
            }

            if (exportMessage != null) {
                item {
                    InfoBannerCard(
                        icon = Icons.Default.FileDownload,
                        title = "Export Status",
                        body = exportMessage.orEmpty(),
                        accentColor = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            // Channel Filter Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = listOf(
                        null to "All Channels",
                        OutreachChannel.CALL to "Voice Call",
                        OutreachChannel.SMS to "SMS",
                        OutreachChannel.WHATSAPP to "WhatsApp"
                    )
                    items(options) { (key, label) ->
                        FilterChip(
                            selected = channelFilter == key,
                            onClick = { viewModel.setChannelFilter(key) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Summary KPI Row
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryKpiCard(
                            label = "Total Attempts",
                            value = "${aggregate.totalAttempts}",
                            sublabel = "${aggregate.totalCampaigns} Runs",
                            icon = Icons.Default.Assessment,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryKpiCard(
                            label = "Completed / Sent",
                            value = "${aggregate.successCount}",
                            icon = Icons.Default.CheckCircle,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryKpiCard(
                            label = "Failed / No Ans",
                            value = "${aggregate.failedOrNoAnswerCount + aggregate.skippedCount}",
                            sublabel = "${aggregate.skippedCount} Skipped",
                            icon = Icons.Default.ErrorOutline,
                            accentColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (campaigns.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.clearExportMessage()
                                viewModel.exportToDownloads(null)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_all_downloads_button")
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save CSV to Downloads")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.clearExportMessage()
                                pendingSaveAsCampaign = null
                                saveAsLauncher.launch("autovoice_report_${System.currentTimeMillis()}.csv")
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("export_all_saf_button")
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save As")
                        }
                    }
                }
            }

            if (campaigns.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Default.Assessment,
                        title = "No Reports Yet",
                        description = "Run a Call, SMS, or WhatsApp campaign to generate contact-by-contact delivery and playback reports."
                    )
                }
            } else {
                items(campaigns, key = { it.run.id }) { bundle ->
                    val expanded = expandedCampaignId == bundle.run.id
                    CampaignReportCard(
                        bundle = bundle,
                        expanded = expanded,
                        onToggleExpand = {
                            expandedCampaignId = if (expanded) null else bundle.run.id
                        },
                        onExportDownloads = {
                            viewModel.clearExportMessage()
                            viewModel.exportToDownloads(bundle)
                        },
                        onDelete = { viewModel.deleteCampaign(bundle.run.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun CampaignReportCard(
    bundle: CampaignWithLogs,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onExportDownloads: () -> Unit,
    onDelete: () -> Unit
) {
    val run = bundle.run
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChannelBadge(run.channel)
                        StatusPill(text = run.status, color = runStatusColor(run.status))
                    }
                    Text(text = run.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${run.groupName} • ${formatTimestamp(run.startedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (run.configSummary.isNotBlank()) {
                        Text(
                            text = run.configSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onToggleExpand, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse details" else "Expand details"
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total: ${run.totalCount} · OK: ${run.completedCount} · Fail/NoAns: ${run.failedCount} · Skip: ${run.skippedCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportDownloads,
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export CSV")
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete report",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    if (bundle.logs.isEmpty()) {
                        Text(
                            text = "No contact attempt logs recorded for this campaign.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        bundle.logs.sortedBy { it.timestamp }.forEachIndexed { idx, log ->
                            ContactLogRow(log)
                            if (idx < bundle.logs.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactLogRow(log: CampaignLogEntity) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = log.contactName, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = log.phoneNumber,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            StatusPill(text = log.status, color = logStatusColor(log.status))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = log.notes.ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = buildString {
                    if (log.durationSec > 0) append("${log.durationSec}s · ")
                    append(formatTimestamp(log.timestamp))
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
