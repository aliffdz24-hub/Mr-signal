package com.example.ui

import android.app.Application
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MrSignalRepository
import com.example.data.local.MrSignalDatabase
import com.example.data.local.SignalRecordEntity
import com.example.data.local.TelegramSubscriberEntity
import com.example.data.settings.AppSettings
import com.example.data.settings.SettingsRepository
import com.example.service.MrSignalServerService
import com.example.service.ServerRuntimeState
import com.example.service.ServerStateHolder
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val settingsRepository = SettingsRepository(context)
    private val dao = MrSignalDatabase.getInstance(context).mrSignalDao()
    private val repository = MrSignalRepository(dao)

    val settingsState: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val serverState: StateFlow<ServerRuntimeState> = ServerStateHolder.state

    val signalsState: StateFlow<List<SignalRecordEntity>> = repository.signalsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subscribersState: StateFlow<List<TelegramSubscriberEntity>> = repository.subscribersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalStoredCandles: StateFlow<Int> = repository.totalStoredCandlesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(context)

    fun startServerService() {
        val intent = Intent(context, MrSignalServerService::class.java).apply {
            action = MrSignalServerService.ACTION_START_SERVER
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopServerService() {
        val intent = Intent(context, MrSignalServerService::class.java).apply {
            action = MrSignalServerService.ACTION_STOP_SERVER
        }
        context.startService(intent)
    }

    fun attachMediaProjection(resultCode: Int, data: Intent) {
        val intent = Intent(context, MrSignalServerService::class.java).apply {
            action = MrSignalServerService.ACTION_ATTACH_MEDIA_PROJECTION
            putExtra(MrSignalServerService.EXTRA_RESULT_CODE, resultCode)
            putExtra(MrSignalServerService.EXTRA_RESULT_DATA, data)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun toggleOverlay(show: Boolean) {
        val intent = Intent(context, MrSignalServerService::class.java).apply {
            action = if (show) {
                MrSignalServerService.ACTION_SHOW_OVERLAY
            } else {
                MrSignalServerService.ACTION_HIDE_OVERLAY
            }
        }
        if (show) {
            ContextCompat.startForegroundService(context, intent)
        } else if (serverState.value.isServerRunning) {
            context.startService(intent)
        }
    }

    fun triggerScanNow() {
        if (!serverState.value.isServerRunning) {
            startServerService()
        }
        val intent = Intent(context, MrSignalServerService::class.java).apply {
            action = MrSignalServerService.ACTION_SCAN_NOW
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun toggleTelegramSync(enable: Boolean) {
        viewModelScope.launch {
            settingsRepository.setTelegramSyncEnabled(enable)
            val intent = Intent(context, MrSignalServerService::class.java).apply {
                action = if (enable) {
                    MrSignalServerService.ACTION_START_TELEGRAM_SYNC
                } else {
                    MrSignalServerService.ACTION_STOP_TELEGRAM_SYNC
                }
            }
            if (enable) {
                ContextCompat.startForegroundService(context, intent)
            } else if (serverState.value.isServerRunning) {
                context.startService(intent)
            }
        }
    }

    fun setFvgOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setFvgOverlayEnabled(enabled)
            if (!enabled) {
                ServerStateHolder.clearChartHud()
            }
        }
    }

    fun setEnginePreferences(useLocalPrimary: Boolean, useAiConfirmation: Boolean) {
        viewModelScope.launch {
            settingsRepository.setEnginePreferences(useLocalPrimary, useAiConfirmation)
        }
    }

    fun clearChartHud() {
        ServerStateHolder.clearChartHud()
    }

    fun saveSettings(
        apiKey: String,
        baseUrl: String,
        model: String,
        telegramToken: String
    ) {
        viewModelScope.launch {
            settingsRepository.saveConfig(
                apiKey = apiKey,
                baseUrl = baseUrl,
                model = model,
                telegramBotToken = telegramToken
            )
        }
    }

    fun resetDefaults() {
        viewModelScope.launch {
            settingsRepository.resetModelDefaults()
        }
    }

    fun clearSignalHistory() {
        viewModelScope.launch {
            repository.clearSignalHistory()
        }
    }

    fun requiresNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }
}
