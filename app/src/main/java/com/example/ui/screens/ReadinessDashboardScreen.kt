package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.OutreachChannel
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.TelemetryKpiCard
import com.example.ui.components.formatDurationMs
import com.example.ui.viewmodel.ReadinessViewModel
import com.example.util.PermissionHelper

@Composable
fun ReadinessDashboardScreen(
    viewModel: ReadinessViewModel,
    onNavigateToContacts: () -> Unit,
    onNavigateToVoice: () -> Unit,
    onNavigateToCampaigns: (String) -> Unit,
    onNavigateToReports: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshReadiness()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshReadiness()
    }

    val singlePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshReadiness()
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                val primary = MaterialTheme.colorScheme.primary
                val secondary = MaterialTheme.colorScheme.secondary
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                drawRect(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            primary.copy(alpha = 0.16f),
                                            secondary.copy(alpha = 0.08f),
                                            Color.Transparent
                                        ),
                                        start = Offset.Zero,
                                        end = Offset(size.width, size.height)
                                    )
                                )
                            }
                            .padding(18.dp)
                    ) {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                StatusPill(
                                    text = if (readiness.missingRuntimePermissions.isEmpty()) {
                                        "ALL PERMISSIONS GRANTED"
                                    } else {
                                        "${readiness.missingRuntimePermissions.size} PERMISSIONS PENDING"
                                    },
                                    color = if (readiness.missingRuntimePermissions.isEmpty()) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    }
                                )
                                IconButton(
                                    onClick = { viewModel.refreshReadiness() },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("refresh_readiness_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Refresh device readiness"
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "AutoVoice & Outreach Suite",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Real OS telephony, SmsManager carrier callbacks, guided WhatsApp FileProvider runner, and local Room reports.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (summary.activeCampaign.isRunning) {
                item {
                    val active = summary.activeCampaign
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNavigateToCampaigns(active.channel ?: OutreachChannel.CALL) }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = "Active campaign",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "LIVE ${active.channel} · ${active.currentIndex}/${active.totalCount}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "${active.currentContactName} — ${active.phaseLabel}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Text(
                                text = "Open",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // 2x2 Real Empty-by-Default Telemetry Grid
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TelemetryKpiCard(
                            label = "Contacts Stored",
                            value = if (summary.contactCount == 0) "0 Contacts" else "${summary.contactCount}",
                            icon = Icons.Default.Contacts,
                            accentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onNavigateToContacts() }
                                .testTag("kpi_contacts")
                        )
                        TelemetryKpiCard(
                            label = "Reusable Groups",
                            value = if (summary.groupCount == 0) "0 Groups" else "${summary.groupCount}",
                            icon = Icons.Default.Folder,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onNavigateToContacts() }
                                .testTag("kpi_groups")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val clip = summary.selectedVoiceClip
                        TelemetryKpiCard(
                            label = "Active Voice Audio",
                            value = clip?.title ?: "No Audio Selected",
                            sublabel = clip?.let { formatDurationMs(it.durationMs) },
                            icon = Icons.Default.Mic,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onNavigateToVoice() }
                                .testTag("kpi_audio")
                        )
                        TelemetryKpiCard(
                            label = "Campaign Reports",
                            value = if (summary.reportCount == 0) "No Reports Yet" else "${summary.reportCount} Runs",
                            icon = Icons.Default.Assessment,
                            accentColor = Color(0xFF8B5CF6),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onNavigateToReports() }
                                .testTag("kpi_reports")
                        )
                    }
                }
            }

            // Quick Channel Launchers
            item {
                SectionHeader(
                    title = "Outreach Engines",
                    subtitle = "Choose a channel to configure and execute sequentially"
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChannelLaunchChip(
                        title = "Auto-Call",
                        ready = readiness.callReady,
                        icon = Icons.Default.Call,
                        onClick = { onNavigateToCampaigns(OutreachChannel.CALL) },
                        modifier = Modifier.weight(1f).testTag("launch_call_card")
                    )
                    ChannelLaunchChip(
                        title = "SMS Blast",
                        ready = readiness.smsReady,
                        icon = Icons.Default.Sms,
                        onClick = { onNavigateToCampaigns(OutreachChannel.SMS) },
                        modifier = Modifier.weight(1f).testTag("launch_sms_card")
                    )
                    ChannelLaunchChip(
                        title = "WhatsApp",
                        ready = readiness.whatsAppReady,
                        icon = Icons.AutoMirrored.Filled.Send,
                        onClick = { onNavigateToCampaigns(OutreachChannel.WHATSAPP) },
                        modifier = Modifier.weight(1f).testTag("launch_whatsapp_card")
                    )
                }
            }

            // Permissions & Hardware Readiness Check
            item {
                SectionHeader(
                    title = "Permissions & OS Readiness",
                    subtitle = "Live Android permission & hardware state",
                    trailing = {
                        OutlinedButton(
                            onClick = { PermissionHelper.openAppSettings(context) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("open_app_settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Settings")
                        }
                    }
                )
            }

            if (readiness.missingRuntimePermissions.isNotEmpty()) {
                item {
                    Button(
                        onClick = {
                            multiPermLauncher.launch(readiness.missingRuntimePermissions.toTypedArray())
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("request_all_permissions_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Grant All Missing Permissions (${readiness.missingRuntimePermissions.size})")
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        readiness.permissions.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (item.isGranted) Icons.Default.CheckCircle else Icons.Default.Warning,
                                    contentDescription = if (item.isGranted) "Granted" else "Missing",
                                    tint = if (item.isGranted) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = if (!item.isRequiredOnThisOs) {
                                            "Not required on this Android version"
                                        } else {
                                            item.purpose
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                if (item.isGranted) {
                                    StatusPill(
                                        text = "GRANTED",
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                } else {
                                    FilledTonalButton(
                                        onClick = { singlePermLauncher.launch(item.permission) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("grant_${item.permission.substringAfterLast('.')}")
                                    ) {
                                        Text("Grant")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Hardware & App Availability Diagnostics
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Device Hardware & App Checks",
                            style = MaterialTheme.typography.titleMedium
                        )
                        HardwareCheckRow(
                            icon = Icons.Default.PhoneAndroid,
                            label = "Cellular Telephony Radio",
                            available = readiness.hasTelephonyHardware,
                            availableLabel = "Present",
                            missingLabel = "Not detected"
                        )
                        HardwareCheckRow(
                            icon = Icons.Default.Mic,
                            label = "Microphone Hardware",
                            available = readiness.hasMicrophoneHardware,
                            availableLabel = "Present",
                            missingLabel = "Not detected"
                        )
                        HardwareCheckRow(
                            icon = Icons.AutoMirrored.Filled.Send,
                            label = "WhatsApp / WA Business",
                            available = readiness.whatsAppReady,
                            availableLabel = buildString {
                                if (readiness.isWhatsAppInstalled) append("WhatsApp")
                                if (readiness.isWhatsAppInstalled && readiness.isWhatsAppBusinessInstalled) append(" + ")
                                if (readiness.isWhatsAppBusinessInstalled) append("WA Business")
                            },
                            missingLabel = "Not installed (share sheet fallback)"
                        )
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ChannelLaunchChip(
    title: String,
    ready: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(4.dp))
            StatusPill(
                text = if (ready) "READY" else "SETUP",
                color = if (ready) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
            )
        }
    }
}

@Composable
private fun HardwareCheckRow(
    icon: ImageVector,
    label: String,
    available: Boolean,
    availableLabel: String,
    missingLabel: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        StatusPill(
            text = if (available) availableLabel else missingLabel,
            color = if (available) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
        )
    }
}
