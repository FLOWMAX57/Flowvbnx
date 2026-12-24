package com.example

import android.app.Application
import com.example.data.local.FlowDatabase
import com.example.data.preferences.SettingsDataStore
import com.example.data.repository.FlowRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Application) {
    val database: FlowDatabase = FlowDatabase.getInstance(context)
    val repository: FlowRepository = FlowRepository(
        profileDao = database.vpnProfileDao(),
        logDao = database.connectionLogDao(),
        cveDao = database.cveDao()
    )
    val settingsStore: SettingsDataStore = SettingsDataStore(context)
}

class FlowVpnApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureSeeded()
        }
    }
}
