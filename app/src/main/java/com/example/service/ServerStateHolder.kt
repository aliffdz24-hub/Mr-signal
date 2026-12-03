package com.example.service

import com.example.domain.ChartOverlayPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ServerRuntimeState(
    val isServerRunning: Boolean = false,
    val isOverlayVisible: Boolean = false,
    val isCaptureReady: Boolean = false,
    val isScanning: Boolean = false,
    val scanStageText: String = "جاهز للمسح",
    val lastError: String? = null,
    val isTelegramSyncRunning: Boolean = false,
    val telegramLastSyncTime: Long? = null,
    val telegramLastSyncError: String? = null,
    val activeOverlayPayload: ChartOverlayPayload? = null,
    val serverStartedAt: Long? = null,
    val scansCompleted: Int = 0
)

object ServerStateHolder {
    private val _state = MutableStateFlow(ServerRuntimeState())
    val state: StateFlow<ServerRuntimeState> = _state.asStateFlow()

    fun update(transform: (ServerRuntimeState) -> ServerRuntimeState) {
        _state.update(transform)
    }

    fun clearError() {
        _state.update { it.copy(lastError = null) }
    }

    fun clearChartHud() {
        _state.update { it.copy(activeOverlayPayload = null) }
    }
}
