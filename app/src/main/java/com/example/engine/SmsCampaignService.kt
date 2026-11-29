package com.example.engine

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AutoVoiceApplication
import com.example.MainActivity
import com.example.R
import com.example.data.db.CampaignLogEntity
import com.example.data.db.CampaignRunStatus
import com.example.data.db.LogStatus
import com.example.data.db.OutreachChannel
import com.example.util.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SmsCampaignService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var campaignJob: Job? = null
    private var commandJob: Job? = null

    private lateinit var notificationManager: NotificationManager

    @Volatile private var isPaused = false
    @Volatile private var isStopped = false
    @Volatile private var skipRequested = false
    @Volatile private var activeCampaignId: Long = -1L

    private val sentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val logId = intent?.getLongExtra(EXTRA_LOG_ID, -1L) ?: -1L
            val name = intent?.getStringExtra(EXTRA_CONTACT_NAME).orEmpty()
            if (logId <= 0L) return

            val (status, note) = when (resultCode) {
                Activity.RESULT_OK -> LogStatus.SENT to "Carrier accepted SMS"
                SmsManager.RESULT_ERROR_GENERIC_FAILURE -> LogStatus.FAILED to "Carrier generic failure"
                SmsManager.RESULT_ERROR_NO_SERVICE -> LogStatus.FAILED to "No cellular service"
                SmsManager.RESULT_ERROR_NULL_PDU -> LogStatus.FAILED to "Null PDU error"
                SmsManager.RESULT_ERROR_RADIO_OFF -> LogStatus.FAILED to "Cellular radio is off"
                else -> LogStatus.FAILED to "SMS error code: $resultCode"
            }

            serviceScope.launch {
                appRepo().updateCampaignLogStatus(logId, status, note)
                appBus().update { it.copy(lastEventMessage = "$name: $status ($note)") }
            }
        }
    }

    private val deliveredReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val logId = intent?.getLongExtra(EXTRA_LOG_ID, -1L) ?: -1L
            val name = intent?.getStringExtra(EXTRA_CONTACT_NAME).orEmpty()
            if (logId <= 0L) return

            if (resultCode == Activity.RESULT_OK) {
                serviceScope.launch {
                    appRepo().updateCampaignLogStatus(logId, LogStatus.DELIVERED, "Delivered to handset")
                    appBus().update { it.copy(lastEventMessage = "$name: DELIVERED") }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createNotificationChannel()
        ContextCompat.registerReceiver(
            this,
            sentReceiver,
            IntentFilter(ACTION_SMS_SENT),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            this,
            deliveredReceiver,
            IntentFilter(ACTION_SMS_DELIVERED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        observeCommands()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                isPaused = true
                appBus().update { it.copy(isPaused = true, status = CampaignRunStatus.PAUSED, phaseLabel = "Paused") }
                updateNotification("SMS campaign paused", "Tap Resume to continue")
                activeCampaignId.takeIf { it > 0 }?.let { cid ->
                    serviceScope.launch { appRepo().updateCampaignRunStatus(cid, CampaignRunStatus.PAUSED) }
                }
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                isPaused = false
                appBus().update { it.copy(isPaused = false, status = CampaignRunStatus.RUNNING) }
                activeCampaignId.takeIf { it > 0 }?.let { cid ->
                    serviceScope.launch { appRepo().updateCampaignRunStatus(cid, CampaignRunStatus.RUNNING) }
                }
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                isStopped = true
                isPaused = false
                return START_NOT_STICKY
            }
        }

        val campaignId = intent?.getLongExtra(EXTRA_CAMPAIGN_ID, -1L) ?: -1L
        val groupId = intent?.getLongExtra(EXTRA_GROUP_ID, -1L) ?: -1L
        val template = intent?.getStringExtra(EXTRA_TEMPLATE).orEmpty()
        val delaySec = intent?.getIntExtra(EXTRA_DELAY_SEC, 4) ?: 4

        if (campaignId <= 0L || groupId <= 0L || template.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        activeCampaignId = campaignId
        isPaused = false
        isStopped = false
        skipRequested = false

        val notification = buildNotification("Starting SMS campaign", "Preparing messages...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        campaignJob?.cancel()
        campaignJob = serviceScope.launch {
            runSmsCampaign(campaignId, groupId, template, delaySec)
        }
        return START_NOT_STICKY
    }

    private fun observeCommands() {
        commandJob = serviceScope.launch {
            appBus().commands.collect { cmd ->
                when (cmd) {
                    CampaignCommand.PAUSE -> {
                        isPaused = true
                        appBus().update { it.copy(isPaused = true, status = CampaignRunStatus.PAUSED, phaseLabel = "Paused") }
                        activeCampaignId.takeIf { it > 0 }?.let {
                            appRepo().updateCampaignRunStatus(it, CampaignRunStatus.PAUSED)
                        }
                    }
                    CampaignCommand.RESUME -> {
                        isPaused = false
                        appBus().update { it.copy(isPaused = false, status = CampaignRunStatus.RUNNING) }
                        activeCampaignId.takeIf { it > 0 }?.let {
                            appRepo().updateCampaignRunStatus(it, CampaignRunStatus.RUNNING)
                        }
                    }
                    CampaignCommand.STOP -> {
                        isStopped = true
                        isPaused = false
                    }
                    CampaignCommand.SKIP_CURRENT -> skipRequested = true
                    CampaignCommand.PLAY_AUDIO_NOW -> Unit
                }
            }
        }
    }

    private suspend fun runSmsCampaign(
        campaignId: Long,
        groupId: Long,
        template: String,
        delaySec: Int
    ) {
        val repo = appRepo()
        val bus = appBus()
        val group = repo.getGroupWithContactsOnce(groupId)
        val contacts = group?.contacts.orEmpty()
        if (contacts.isEmpty()) {
            repo.updateCampaignRunStatus(campaignId, CampaignRunStatus.STOPPED, System.currentTimeMillis())
            bus.reset()
            stopSelfCleanly()
            return
        }

        @Suppress("DEPRECATION")
        val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
        } else {
            SmsManager.getDefault()
        }

        bus.update {
            ActiveCampaignSnapshot(
                isRunning = true,
                isPaused = false,
                campaignId = campaignId,
                channel = OutreachChannel.SMS,
                groupName = group?.group?.name.orEmpty(),
                currentIndex = 0,
                totalCount = contacts.size,
                phaseLabel = "Starting SMS queue",
                status = CampaignRunStatus.RUNNING
            )
        }

        for ((idx, contact) in contacts.withIndex()) {
            while (isPaused && !isStopped) delay(250)
            if (isStopped) break

            skipRequested = false

            if (!PermissionHelper.hasPermission(this, Manifest.permission.SEND_SMS)) {
                repo.insertCampaignLog(
                    CampaignLogEntity(
                        campaignId = campaignId,
                        contactId = contact.id,
                        contactName = contact.name,
                        phoneNumber = contact.phoneNormalized,
                        channel = OutreachChannel.SMS,
                        status = LogStatus.FAILED,
                        notes = "SEND_SMS permission missing"
                    )
                )
                break
            }

            val personalizedBody = template
                .replace("{name}", contact.name, ignoreCase = true)
                .replace("{phone}", contact.phoneNormalized, ignoreCase = true)

            bus.update {
                it.copy(
                    currentIndex = idx + 1,
                    currentContactName = contact.name,
                    currentContactPhone = contact.phoneNormalized,
                    phaseLabel = "Sending SMS (${idx + 1}/${contacts.size})",
                    lastEventMessage = "Dispatching SMS to ${contact.name}"
                )
            }
            updateNotification("Sending SMS (${idx + 1}/${contacts.size})", contact.name)

            if (skipRequested) {
                repo.insertCampaignLog(
                    CampaignLogEntity(
                        campaignId = campaignId,
                        contactId = contact.id,
                        contactName = contact.name,
                        phoneNumber = contact.phoneNormalized,
                        channel = OutreachChannel.SMS,
                        status = LogStatus.SKIPPED,
                        notes = "Skipped by operator"
                    )
                )
                continue
            }

            val logId = repo.insertCampaignLog(
                CampaignLogEntity(
                    campaignId = campaignId,
                    contactId = contact.id,
                    contactName = contact.name,
                    phoneNumber = contact.phoneNormalized,
                    channel = OutreachChannel.SMS,
                    status = LogStatus.QUEUED,
                    notes = "Dispatched to carrier; awaiting SENT callback"
                )
            )

            val sentIntent = PendingIntent.getBroadcast(
                this,
                (logId * 2).toInt(),
                Intent(ACTION_SMS_SENT).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_LOG_ID, logId)
                    putExtra(EXTRA_CONTACT_NAME, contact.name)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val deliveredIntent = PendingIntent.getBroadcast(
                this,
                (logId * 2 + 1).toInt(),
                Intent(ACTION_SMS_DELIVERED).apply {
                    setPackage(packageName)
                    putExtra(EXTRA_LOG_ID, logId)
                    putExtra(EXTRA_CONTACT_NAME, contact.name)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            runCatching {
                val parts = smsManager.divideMessage(personalizedBody)
                if (parts.size > 1) {
                    val sentList = ArrayList<PendingIntent>(parts.size)
                    val delivList = ArrayList<PendingIntent>(parts.size)
                    parts.forEachIndexed { partIdx, _ ->
                        if (partIdx == parts.lastIndex) {
                            sentList.add(sentIntent)
                            delivList.add(deliveredIntent)
                        } else {
                            sentList.add(
                                PendingIntent.getBroadcast(
                                    this,
                                    (logId * 100 + partIdx).toInt(),
                                    Intent(ACTION_SMS_SENT).setPackage(packageName),
                                    PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                            delivList.add(
                                PendingIntent.getBroadcast(
                                    this,
                                    (logId * 100 + 50 + partIdx).toInt(),
                                    Intent(ACTION_SMS_DELIVERED).setPackage(packageName),
                                    PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                    }
                    smsManager.sendMultipartTextMessage(
                        contact.phoneNormalized,
                        null,
                        parts,
                        sentList,
                        delivList
                    )
                } else {
                    smsManager.sendTextMessage(
                        contact.phoneNormalized,
                        null,
                        personalizedBody,
                        sentIntent,
                        deliveredIntent
                    )
                }
            }.onFailure { err ->
                repo.updateCampaignLogStatus(
                    logId,
                    LogStatus.FAILED,
                    "SmsManager exception: ${err.message ?: "Unable to send"}"
                )
            }

            if (idx < contacts.lastIndex && !isStopped) {
                for (sec in delaySec downTo 1) {
                    if (isStopped || skipRequested) break
                    while (isPaused && !isStopped) delay(250)
                    bus.update { it.copy(phaseLabel = "Next SMS in ${sec}s") }
                    delay(1000)
                }
            }
        }

        // Allow trailing carrier SENT/DELIVERED callbacks up to 4 seconds to settle
        if (!isStopped) {
            bus.update { it.copy(phaseLabel = "Finalizing carrier receipts...") }
            delay(4000)
        }

        val finalStatus = if (isStopped) CampaignRunStatus.STOPPED else CampaignRunStatus.COMPLETED
        repo.updateCampaignRunStatus(campaignId, finalStatus, System.currentTimeMillis())
        bus.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                status = finalStatus,
                phaseLabel = if (isStopped) "Stopped" else "Completed"
            )
        }
        stopSelfCleanly()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Voice & SMS Campaigns",
                NotificationManager.IMPORTANCE_LOW
            )
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val pauseResumeIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, SmsCampaignService::class.java).apply {
                action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, SmsCampaignService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, if (isPaused) "Resume" else "Pause", pauseResumeIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(title: String, body: String) {
        notificationManager.notify(NOTIFICATION_ID, buildNotification(title, body))
    }

    private fun stopSelfCleanly() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isStopped = true
        runCatching { unregisterReceiver(sentReceiver) }
        runCatching { unregisterReceiver(deliveredReceiver) }
        commandJob?.cancel()
        campaignJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun appRepo() = (application as AutoVoiceApplication).container.repository
    private fun appBus() = (application as AutoVoiceApplication).container.campaignStateBus

    companion object {
        private const val CHANNEL_ID = "autovoice_campaign_channel"
        private const val NOTIFICATION_ID = 1002

        const val ACTION_SMS_SENT = "com.example.action.SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.example.action.SMS_DELIVERED"

        const val ACTION_PAUSE = "com.example.action.SMS_PAUSE"
        const val ACTION_RESUME = "com.example.action.SMS_RESUME"
        const val EXTRA_LOG_ID = "extra_log_id"
        const val EXTRA_CONTACT_NAME = "extra_contact_name"
        const val ACTION_STOP = "com.example.action.SMS_STOP"

        const val EXTRA_CAMPAIGN_ID = "extra_campaign_id"
        const val EXTRA_GROUP_ID = "extra_group_id"
        const val EXTRA_TEMPLATE = "extra_template"
        const val EXTRA_DELAY_SEC = "extra_delay_sec"

        fun start(
            context: Context,
            campaignId: Long,
            groupId: Long,
            template: String,
            delaySec: Int
        ) {
            val intent = Intent(context, SmsCampaignService::class.java).apply {
                putExtra(EXTRA_CAMPAIGN_ID, campaignId)
                putExtra(EXTRA_GROUP_ID, groupId)
                putExtra(EXTRA_TEMPLATE, template)
                putExtra(EXTRA_DELAY_SEC, delaySec)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
