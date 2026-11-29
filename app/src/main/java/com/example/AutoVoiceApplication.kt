package com.example

import android.app.Application
import com.example.data.db.AppDatabase
import com.example.data.repository.OutreachRepository
import com.example.data.repository.SettingsPreferences
import com.example.engine.AudioStudioManager
import com.example.engine.CampaignStateBus

class AppContainer(application: Application) {
    val database: AppDatabase by lazy { AppDatabase.getInstance(application) }
    val repository: OutreachRepository by lazy { OutreachRepository(database) }
    val settingsPreferences: SettingsPreferences by lazy { SettingsPreferences(application) }
    val audioStudioManager: AudioStudioManager by lazy { AudioStudioManager(application) }
    val campaignStateBus: CampaignStateBus by lazy { CampaignStateBus() }
}

class AutoVoiceApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
