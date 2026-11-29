package com.example.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

class CallCampaignService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var campaignJob: Job? = null
    private var commandJob: Job? = null

    private lateinit var telecomManager: TelecomManager
    private lateinit var telephonyManager: TelephonyManager
    private lateinit var audioManager: AudioManager
    private lateinit var notificationManager: NotificationManager

    private val callStateFlow = MutableStateFlow(TelephonyManager.CALL_STATE_IDLE)
    private var telephonyCallback: Any? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null

    @Volatile private var isPaused = false
    @Volatile private var isStopped = false
    @Volatile private var skipRequested = false
    @Volatile private var playNowRequested = false
    @Volatile private var activeCampaignId: Long = -1L

    private var wakeLock: PowerManager.WakeLock? = null
    private var activeMediaPlayer: MediaPlayer? = null

    // Saved audio state to restore cleanly after every call
    private var savedSpeakerphone = false
    private var savedMode = AudioManager.MODE_NORMAL
    private var savedMusicVol = -1
    private var savedVoiceVol = -1

    override fun onCreate() {
        super.onCreate()
        telecomManager = getSystemService(TelecomManager::class.java)
        telephonyManager = getSystemService(TelephonyManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)
        notificationManager = getSystemService(NotificationManager::class.java)
        createNotificationChannel()
        registerCallStateObserver()
        observeCommands()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                isPaused = true
                appBus().update { it.copy(isPaused = true, status = CampaignRunStatus.PAUSED, phaseLabel = "Paused") }
                updateNotification("Campaign paused", "Tap Resume to continue dialing")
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
                requestStop()
                return START_NOT_STICKY
            }
        }

        val campaignId = intent?.getLongExtra(EXTRA_CAMPAIGN_ID, -1L) ?: -1L
        val groupId = intent?.getLongExtra(EXTRA_GROUP_ID, -1L) ?: -1L
        val clipPath = intent?.getStringExtra(EXTRA_VOICE_PATH).orEmpty()
        val answerWaitSec = intent?.getIntExtra(EXTRA_ANSWER_WAIT_SEC, 8) ?: 8
        val ringTimeoutSec = intent?.getIntExtra(EXTRA_RING_TIMEOUT_SEC, 35) ?: 35
        val gapSec = intent?.getIntExtra(EXTRA_GAP_SEC, 4) ?: 4
        val volumePercent = intent?.getIntExtra(EXTRA_VOLUME_PERCENT, 95) ?: 95

        if (campaignId <= 0L || groupId <= 0L || clipPath.isBlank() || !File(clipPath).exists()) {
            stopSelf()
            return START_NOT_STICKY
        }

        activeCampaignId = campaignId
        isPaused = false
        isStopped = false
        skipRequested = false
        playNowRequested = false

        val initialNotification = buildNotification("Starting voice campaign", "Preparing contact queue...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        acquireWakeLock()
        campaignJob?.cancel()
        campaignJob = serviceScope.launch {
            runCallCampaign(
                campaignId = campaignId,
                groupId = groupId,
                clipPath = clipPath,
                answerWaitSec = answerWaitSec,
                ringTimeoutSec = ringTimeoutSec,
                gapSec = gapSec,
                volumePercent = volumePercent
            )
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
                    CampaignCommand.STOP -> requestStop()
                    CampaignCommand.SKIP_CURRENT -> skipRequested = true
                    CampaignCommand.PLAY_AUDIO_NOW -> playNowRequested = true
                }
            }
        }
    }

    private fun requestStop() {
        isStopped = true
        isPaused = false
        stopMediaPlayer()
        endActiveCallSafely()
        restoreAudioSettings()
    }

    @SuppressLint("MissingPermission")
    private suspend fun runCallCampaign(
        campaignId: Long,
        groupId: Long,
        clipPath: String,
        answerWaitSec: Int,
        ringTimeoutSec: Int,
        gapSec: Int,
        volumePercent: Int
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

        bus.update {
            ActiveCampaignSnapshot(
                isRunning = true,
                isPaused = false,
                campaignId = campaignId,
                channel = OutreachChannel.CALL,
                groupName = group?.group?.name.orEmpty(),
                currentIndex = 0,
                totalCount = contacts.size,
                phaseLabel = "Initialized",
                status = CampaignRunStatus.RUNNING
            )
        }

        for ((idx, contact) in contacts.withIndex()) {
            while (isPaused && !isStopped) {
                delay(250)
            }
            if (isStopped) break

            skipRequested = false
            playNowRequested = false

            if (!PermissionHelper.hasPermission(this, Manifest.permission.CALL_PHONE)) {
                repo.insertCampaignLog(
                    CampaignLogEntity(
                        campaignId = campaignId,
                        contactId = contact.id,
                        contactName = contact.name,
                        phoneNumber = contact.phoneNormalized,
                        channel = OutreachChannel.CALL,
                        status = LogStatus.FAILED,
                        notes = "CALL_PHONE permission missing"
                    )
                )
                break
            }

            bus.update {
                it.copy(
                    currentIndex = idx + 1,
                    currentContactName = contact.name,
                    currentContactPhone = contact.phoneNormalized,
                    phaseLabel = "Dialing (${idx + 1}/${contacts.size})",
                    lastEventMessage = "Placing call to ${contact.name}"
                )
            }
            updateNotification(
                "Calling ${contact.name} (${idx + 1}/${contacts.size})",
                contact.phoneNormalized
            )

            // Wait briefly if TelephonyManager hasn't returned to IDLE from previous call
            var idleWait = 0
            while (callStateFlow.value != TelephonyManager.CALL_STATE_IDLE && idleWait < 4000 && !isStopped) {
                delay(200)
                idleWait += 200
            }

            val callUri = Uri.fromParts("tel", contact.phoneNormalized, null)
            val dialStarted = runCatching {
                telecomManager.placeCall(callUri, Bundle())
                true
            }.getOrElse { err ->
                repo.insertCampaignLog(
                    CampaignLogEntity(
                        campaignId = campaignId,
                        contactId = contact.id,
                        contactName = contact.name,
                        phoneNumber = contact.phoneNormalized,
                        channel = OutreachChannel.CALL,
                        status = LogStatus.FAILED,
                        notes = "Dial error: ${err.message ?: "Unable to place call"}"
                    )
                )
                false
            }

            if (!dialStarted) continue

            // Wait for CALL_STATE_OFFHOOK (up to 12s)
            var offhookReached = false
            var waitElapsed = 0
            while (waitElapsed < 12_000 && !isStopped && !skipRequested) {
                val st = callStateFlow.value
                bus.update { it.copy(callStateLabel = callStateName(st)) }
                if (st == TelephonyManager.CALL_STATE_OFFHOOK) {
                    offhookReached = true
                    break
                }
                delay(200)
                waitElapsed += 200
            }

            if (!offhookReached || isStopped || skipRequested) {
                endActiveCallSafely()
                val status = if (skipRequested) LogStatus.SKIPPED else LogStatus.NO_ANSWER
                val note = if (skipRequested) "Skipped by operator" else "Did not enter OFFHOOK state"
                repo.insertCampaignLog(
                    CampaignLogEntity(
                        campaignId = campaignId,
                        contactId = contact.id,
                        contactName = contact.name,
                        phoneNumber = contact.phoneNormalized,
                        channel = OutreachChannel.CALL,
                        status = status,
                        notes = note
                    )
                )
                continue
            }

            // Answer wait delay (lets recipient pick up before speakerphone voice plays)
            var answerElapsedMs = 0
            val answerTargetMs = answerWaitSec * 1000
            var endedEarlyByRemote = false
            while (answerElapsedMs < answerTargetMs && !isStopped && !skipRequested && !playNowRequested) {
                if (callStateFlow.value == TelephonyManager.CALL_STATE_IDLE) {
                    endedEarlyByRemote = true
                    break
                }
                val remaining = ((answerTargetMs - answerElapsedMs) / 1000) + 1
                bus.update {
                    it.copy(
                        callStateLabel = callStateName(callStateFlow.value),
                        phaseLabel = "Waiting for pickup (${remaining}s) · Tap Play Now if answered"
                    )
                }
                delay(250)
                answerElapsedMs += 250
            }

            if (endedEarlyByRemote || isStopped || skipRequested) {
                endActiveCallSafely()
                val status = when {
                    skipRequested -> LogStatus.SKIPPED
                    isStopped -> LogStatus.INTERRUPTED
                    else -> LogStatus.NO_ANSWER
                }
                val note = when {
                    skipRequested -> "Skipped during ring wait"
                    isStopped -> "Campaign stopped"
                    else -> "Call ended before audio playback"
                }
                repo.insertCampaignLog(
                    CampaignLogEntity(
                        campaignId = campaignId,
                        contactId = contact.id,
                        contactName = contact.name,
                        phoneNumber = contact.phoneNormalized,
                        channel = OutreachChannel.CALL,
                        status = status,
                        notes = note
                    )
                )
                continue
            }

            // Configure speakerphone & volume, then play audio
            bus.update {
                it.copy(
                    phaseLabel = "Speakerphone ON · Playing voice clip",
                    lastEventMessage = "Playing message to ${contact.name}"
                )
            }
            updateNotification(
                "Playing Voice (${idx + 1}/${contacts.size})",
                "Speakerphone active for ${contact.name}"
            )

            configureSpeakerAndVolume(volumePercent)
            val playbackResult = playVoiceClipDuringCall(
                clipPath = clipPath,
                maxDurationMs = (ringTimeoutSec * 1000L).coerceAtLeast(10_000L)
            )
            restoreAudioSettings()
            endActiveCallSafely()

            repo.insertCampaignLog(
                CampaignLogEntity(
                    campaignId = campaignId,
                    contactId = contact.id,
                    contactName = contact.name,
                    phoneNumber = contact.phoneNormalized,
                    channel = OutreachChannel.CALL,
                    status = playbackResult.status,
                    durationSec = playbackResult.playedSec,
                    notes = playbackResult.notes
                )
            )

            bus.update {
                it.copy(
                    callStateLabel = callStateName(callStateFlow.value),
                    lastEventMessage = "${contact.name}: ${playbackResult.status} (${playbackResult.playedSec}s)"
                )
            }

            if (idx < contacts.lastIndex && !isStopped) {
                for (sec in gapSec downTo 1) {
                    if (isStopped || skipRequested) break
                    while (isPaused && !isStopped) delay(250)
                    bus.update { it.copy(phaseLabel = "Next call in ${sec}s") }
                    delay(1000)
                }
            }
        }

        val finalStatus = if (isStopped) CampaignRunStatus.STOPPED else CampaignRunStatus.COMPLETED
        repo.updateCampaignRunStatus(campaignId, finalStatus, System.currentTimeMillis())
        bus.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                status = finalStatus,
                phaseLabel = if (isStopped) "Stopped" else "Completed",
                lastEventMessage = if (isStopped) "Call campaign stopped" else "All contacts processed"
            )
        }
        stopSelfCleanly()
    }

    private data class PlaybackOutcome(
        val status: String,
        val playedSec: Int,
        val notes: String
    )

    private suspend fun playVoiceClipDuringCall(
        clipPath: String,
        maxDurationMs: Long
    ): PlaybackOutcome {
        var completedNaturally = false
        var playbackError: String? = null
        val startMs = System.currentTimeMillis()

        withContext(Dispatchers.Main) {
            try {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(clipPath)
                    setOnCompletionListener { completedNaturally = true }
                    setOnErrorListener { _, what, extra ->
                        playbackError = "MediaPlayer error ($what/$extra)"
                        true
                    }
                    prepare()
                    start()
                }
                activeMediaPlayer = mp
            } catch (e: Exception) {
                playbackError = e.message ?: "MediaPlayer failed"
            }
        }

        if (playbackError != null) {
            stopMediaPlayer()
            return PlaybackOutcome(LogStatus.FAILED, 0, playbackError.orEmpty())
        }

        while (!completedNaturally && playbackError == null && !isStopped && !skipRequested) {
            if (callStateFlow.value == TelephonyManager.CALL_STATE_IDLE) {
                break
            }
            if (System.currentTimeMillis() - startMs >= maxDurationMs) {
                stopMediaPlayer()
                val elapsed = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                return PlaybackOutcome(LogStatus.PLAYED, elapsed, "Ended at max call timeout")
            }
            delay(200)
        }

        stopMediaPlayer()
        val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt().coerceAtLeast(0)

        return when {
            skipRequested -> PlaybackOutcome(LogStatus.SKIPPED, elapsedSec, "Skipped during playback")
            isStopped -> PlaybackOutcome(LogStatus.INTERRUPTED, elapsedSec, "Stopped by operator")
            playbackError != null -> PlaybackOutcome(LogStatus.FAILED, elapsedSec, playbackError.orEmpty())
            completedNaturally -> PlaybackOutcome(LogStatus.PLAYED, elapsedSec, "Audio completed over speakerphone")
            else -> PlaybackOutcome(LogStatus.PLAYED, elapsedSec, "Remote party ended call after ${elapsedSec}s")
        }
    }

    private fun stopMediaPlayer() {
        runCatching { activeMediaPlayer?.stop() }
        runCatching { activeMediaPlayer?.release() }
        activeMediaPlayer = null
    }

    private fun configureSpeakerAndVolume(volumePercent: Int) {
        runCatching {
            savedMode = audioManager.mode
            @Suppress("DEPRECATION")
            savedSpeakerphone = audioManager.isSpeakerphoneOn
            savedMusicVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            savedVoiceVol = audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL)

            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = true

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val speaker = audioManager.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
                if (speaker != null) {
                    audioManager.setCommunicationDevice(speaker)
                }
            }

            val maxMusic = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val targetMusic = ((maxMusic * volumePercent) / 100f).roundToInt().coerceIn(1, maxMusic)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetMusic, 0)

            val maxVoice = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            val targetVoice = ((maxVoice * volumePercent) / 100f).roundToInt().coerceIn(1, maxVoice)
            audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, targetVoice, 0)
        }
    }

    private fun restoreAudioSettings() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = savedSpeakerphone
            audioManager.mode = savedMode
            if (savedMusicVol >= 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVol, 0)
                savedMusicVol = -1
            }
            if (savedVoiceVol >= 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, savedVoiceVol, 0)
                savedVoiceVol = -1
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun endActiveCallSafely() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            PermissionHelper.hasPermission(this, Manifest.permission.ANSWER_PHONE_CALLS)
        ) {
            runCatching {
                @Suppress("DEPRECATION")
                telecomManager.endCall()
            }
        }
    }

    private fun registerCallStateObserver() {
        if (!PermissionHelper.hasPermission(this, Manifest.permission.READ_PHONE_STATE)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    callStateFlow.value = state
                    appBus().update { it.copy(callStateLabel = callStateName(state)) }
                }
            }
            runCatching {
                telephonyManager.registerTelephonyCallback(mainExecutor, cb)
                telephonyCallback = cb
            }
        } else {
            @Suppress("DEPRECATION")
            val listener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    callStateFlow.value = state
                    appBus().update { it.copy(callStateLabel = callStateName(state)) }
                }
            }
            @Suppress("DEPRECATION")
            runCatching {
                telephonyManager.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyListener = listener
            }
        }
    }

    private fun unregisterCallStateObserver() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (telephonyCallback as? TelephonyCallback)?.let {
                runCatching { telephonyManager.unregisterTelephonyCallback(it) }
            }
        } else {
            @Suppress("DEPRECATION")
            legacyListener?.let {
                runCatching { telephonyManager.listen(it, PhoneStateListener.LISTEN_NONE) }
            }
        }
    }

    private fun callStateName(state: Int): String = when (state) {
        TelephonyManager.CALL_STATE_RINGING -> "RINGING"
        TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK"
        else -> "IDLE"
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Voice & SMS Campaigns",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows active sequential outreach progress and controls"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, body: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseOrResumeIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, CallCampaignService::class.java).apply {
                action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, CallCampaignService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, if (isPaused) "Resume" else "Pause", pauseOrResumeIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(title: String, body: String) {
        notificationManager.notify(NOTIFICATION_ID, buildNotification(title, body))
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AutoVoice::CallCampaignLock")
                .apply { acquire(30 * 60 * 1000L) }
        }
    }

    private fun stopSelfCleanly() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isStopped = true
        stopMediaPlayer()
        restoreAudioSettings()
        unregisterCallStateObserver()
        commandJob?.cancel()
        campaignJob?.cancel()
        serviceScope.cancel()
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        super.onDestroy()
    }

    private fun appRepo() = (application as AutoVoiceApplication).container.repository
    private fun appBus() = (application as AutoVoiceApplication).container.campaignStateBus

    companion object {
        private const val CHANNEL_ID = "autovoice_campaign_channel"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_PAUSE = "com.example.action.CALL_PAUSE"
        const val ACTION_RESUME = "com.example.action.CALL_RESUME"
        const val ACTION_STOP = "com.example.action.CALL_STOP"

        const val EXTRA_CAMPAIGN_ID = "extra_campaign_id"
        const val EXTRA_GROUP_ID = "extra_group_id"
        const val EXTRA_VOICE_PATH = "extra_voice_path"
        const val EXTRA_ANSWER_WAIT_SEC = "extra_answer_wait_sec"
        const val EXTRA_RING_TIMEOUT_SEC = "extra_ring_timeout_sec"
        const val EXTRA_GAP_SEC = "extra_gap_sec"
        const val EXTRA_VOLUME_PERCENT = "extra_volume_percent"

        fun start(
            context: Context,
            campaignId: Long,
            groupId: Long,
            voicePath: String,
            answerWaitSec: Int,
            ringTimeoutSec: Int,
            gapSec: Int,
            volumePercent: Int
        ) {
            val intent = Intent(context, CallCampaignService::class.java).apply {
                putExtra(EXTRA_CAMPAIGN_ID, campaignId)
                putExtra(EXTRA_GROUP_ID, groupId)
                putExtra(EXTRA_VOICE_PATH, voicePath)
                putExtra(EXTRA_ANSWER_WAIT_SEC, answerWaitSec)
                putExtra(EXTRA_RING_TIMEOUT_SEC, ringTimeoutSec)
                putExtra(EXTRA_GAP_SEC, gapSec)
                putExtra(EXTRA_VOLUME_PERCENT, volumePercent)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
