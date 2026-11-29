package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "autovoice_prefs")

data class OutreachSettings(
    val defaultPlus91: Boolean = true,
    val selectedVoiceClipId: Long = -1L,
    val callAnswerWaitSec: Int = 8,
    val callRingTimeoutSec: Int = 35,
    val callGapSec: Int = 4,
    val callVolumePercent: Int = 95,
    val smsDelaySec: Int = 4
)

class SettingsPreferences(private val context: Context) {

    private object Keys {
        val DEFAULT_PLUS_91 = booleanPreferencesKey("default_plus_91")
        val SELECTED_VOICE_CLIP_ID = longPreferencesKey("selected_voice_clip_id")
        val CALL_ANSWER_WAIT_SEC = intPreferencesKey("call_answer_wait_sec")
        val CALL_RING_TIMEOUT_SEC = intPreferencesKey("call_ring_timeout_sec")
        val CALL_GAP_SEC = intPreferencesKey("call_gap_sec")
        val CALL_VOLUME_PERCENT = intPreferencesKey("call_volume_percent")
        val SMS_DELAY_SEC = intPreferencesKey("sms_delay_sec")
    }

    val settingsFlow: Flow<OutreachSettings> = context.dataStore.data.map { prefs ->
        OutreachSettings(
            defaultPlus91 = prefs[Keys.DEFAULT_PLUS_91] ?: true,
            selectedVoiceClipId = prefs[Keys.SELECTED_VOICE_CLIP_ID] ?: -1L,
            callAnswerWaitSec = prefs[Keys.CALL_ANSWER_WAIT_SEC] ?: 8,
            callRingTimeoutSec = prefs[Keys.CALL_RING_TIMEOUT_SEC] ?: 35,
            callGapSec = prefs[Keys.CALL_GAP_SEC] ?: 4,
            callVolumePercent = prefs[Keys.CALL_VOLUME_PERCENT] ?: 95,
            smsDelaySec = prefs[Keys.SMS_DELAY_SEC] ?: 4
        )
    }

    suspend fun setDefaultPlus91(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DEFAULT_PLUS_91] = enabled }
    }

    suspend fun setSelectedVoiceClipId(clipId: Long) {
        context.dataStore.edit { it[Keys.SELECTED_VOICE_CLIP_ID] = clipId }
    }

    suspend fun updateCallSettings(
        answerWaitSec: Int,
        ringTimeoutSec: Int,
        gapSec: Int,
        volumePercent: Int
    ) {
        context.dataStore.edit {
            it[Keys.CALL_ANSWER_WAIT_SEC] = answerWaitSec.coerceIn(2, 30)
            it[Keys.CALL_RING_TIMEOUT_SEC] = ringTimeoutSec.coerceIn(15, 90)
            it[Keys.CALL_GAP_SEC] = gapSec.coerceIn(1, 30)
            it[Keys.CALL_VOLUME_PERCENT] = volumePercent.coerceIn(30, 100)
        }
    }

    suspend fun setSmsDelaySec(delaySec: Int) {
        context.dataStore.edit { it[Keys.SMS_DELAY_SEC] = delaySec.coerceIn(1, 60) }
    }
}
