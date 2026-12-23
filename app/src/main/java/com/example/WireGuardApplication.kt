package com.example

import android.app.Application
import com.example.data.AppDatabase
import com.example.data.PreferencesRepository
import com.example.data.TunnelRepository
import com.example.gaming.GamingNotificationHelper
import com.example.network.NetworkTelemetryEngine
import com.example.security.ConfigCrypto
import com.example.wireguard.WireGuardManager

class WireGuardApplication : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var configCrypto: ConfigCrypto
        private set
    lateinit var tunnelRepository: TunnelRepository
        private set
    lateinit var preferencesRepository: PreferencesRepository
        private set
    lateinit var wireGuardManager: WireGuardManager
        private set
    lateinit var telemetryEngine: NetworkTelemetryEngine
        private set
    lateinit var gamingNotificationHelper: GamingNotificationHelper
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        configCrypto = ConfigCrypto()
        tunnelRepository = TunnelRepository(database.tunnelDao(), configCrypto)
        preferencesRepository = PreferencesRepository(this)
        wireGuardManager = WireGuardManager(
            context = this,
            tunnelRepository = tunnelRepository,
            preferencesRepository = preferencesRepository
        )
        telemetryEngine = NetworkTelemetryEngine(
            context = this,
            logger = wireGuardManager::addLog
        )
        gamingNotificationHelper = GamingNotificationHelper(this)
    }
}
