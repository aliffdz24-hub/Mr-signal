package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.data.MrSignalRepository
import com.example.data.local.MrSignalDatabase
import com.example.data.network.TelegramBotClient
import com.example.data.settings.SettingsRepository
import com.example.domain.SignalPipelineRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

class MrSignalServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var repository: MrSignalRepository
    private lateinit var pipelineRunner: SignalPipelineRunner
    private val telegramBotClient = TelegramBotClient()
    private lateinit var overlayManager: FloatingOverlayManager

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val latestFrameRef = AtomicReference<Bitmap?>(null)
    private val bgHandler = Handler(Looper.getMainLooper())

    private var telegramPollJob: Job? = null
    private var stateObserverJob: Job? = null
    private var captureWidth = 720
    private var captureHeight = 1280
    private var captureDpi = 320

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseMediaProjectionOnly()
            ServerStateHolder.update {
                it.copy(
                    isCaptureReady = false,
                    scanStageText = "توقف التقاط الشاشة من النظام"
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(applicationContext)
        val dao = MrSignalDatabase.getInstance(applicationContext).mrSignalDao()
        repository = MrSignalRepository(dao)
        pipelineRunner = SignalPipelineRunner(settingsRepository, repository)
        overlayManager = FloatingOverlayManager(
            context = this,
            onScanClicked = { triggerScan() },
            onClearHudClicked = { ServerStateHolder.clearChartHud() }
        )

        createNotificationChannel()
        computeCaptureMetrics()

        stateObserverJob = serviceScope.launch {
            ServerStateHolder.state.collect { state ->
                overlayManager.updateRuntimeState(state)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVER -> {
                stopServerGracefully()
                return START_NOT_STICKY
            }

            ACTION_ATTACH_MEDIA_PROJECTION -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                startForegroundCompat(withMediaProjection = true)
                if (resultCode == Activity.RESULT_OK && dataIntent != null) {
                    attachMediaProjection(resultCode, dataIntent)
                }
                ensureServerActive()
            }

            ACTION_SHOW_OVERLAY -> {
                startForegroundCompat(withMediaProjection = mediaProjection != null)
                ensureServerActive()
                overlayManager.showButtonOverlay()
            }

            ACTION_HIDE_OVERLAY -> {
                overlayManager.hideButtonOverlay()
            }

            ACTION_SCAN_NOW -> {
                triggerScan()
            }

            ACTION_START_TELEGRAM_SYNC -> {
                startForegroundCompat(withMediaProjection = mediaProjection != null)
                ensureServerActive()
                serviceScope.launch {
                    settingsRepository.setTelegramSyncEnabled(true)
                    startTelegramPollingLoop()
                }
            }

            ACTION_STOP_TELEGRAM_SYNC -> {
                serviceScope.launch {
                    settingsRepository.setTelegramSyncEnabled(false)
                    stopTelegramPollingLoop()
                }
            }

            ACTION_START_SERVER, null -> {
                startForegroundCompat(withMediaProjection = mediaProjection != null)
                ensureServerActive()
            }
        }
        return START_STICKY
    }

    private fun ensureServerActive() {
        ServerStateHolder.update {
            it.copy(
                isServerRunning = true,
                serverStartedAt = it.serverStartedAt ?: System.currentTimeMillis()
            )
        }
        if (overlayManager.canDrawOverlay()) {
            overlayManager.showButtonOverlay()
        }
        serviceScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            if (settings.telegramSyncEnabled && telegramPollJob == null) {
                startTelegramPollingLoop()
            }
        }
    }

    private fun startForegroundCompat(withMediaProjection: Boolean) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (withMediaProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fgsType)
    }

    private fun attachMediaProjection(resultCode: Int, data: Intent) {
        releaseMediaProjectionOnly()
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = mgr.getMediaProjection(resultCode, data) ?: return

        // Android 14+ requires registering callback BEFORE createVirtualDisplay
        projection.registerCallback(projectionCallback, bgHandler)
        mediaProjection = projection

        val reader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            2
        )
        reader.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val plane = img.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * captureWidth
                val rawBmp = Bitmap.createBitmap(
                    captureWidth + rowPadding / pixelStride,
                    captureHeight,
                    Bitmap.Config.ARGB_8888
                )
                rawBmp.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(rawBmp, 0, 0, captureWidth, captureHeight)
                if (cropped !== rawBmp) rawBmp.recycle()
                val old = latestFrameRef.getAndSet(cropped)
                if (old != null && old !== cropped && !old.isRecycled) {
                    old.recycle()
                }
            } catch (_: Throwable) {
            } finally {
                img.close()
            }
        }, bgHandler)
        imageReader = reader

        virtualDisplay = projection.createVirtualDisplay(
            "MrSignalCapture",
            captureWidth,
            captureHeight,
            captureDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            bgHandler
        )

        serviceScope.launch {
            settingsRepository.setMediaProjectionGrantedOnce(true)
        }
        ServerStateHolder.update {
            it.copy(
                isCaptureReady = true,
                lastError = null,
                scanStageText = "جاهز لالتقاط MT5"
            )
        }
    }

    private fun triggerScan() {
        if (ServerStateHolder.state.value.isScanning) return

        if (mediaProjection == null || !ServerStateHolder.state.value.isCaptureReady) {
            ServerStateHolder.update {
                it.copy(
                    lastError = "يرجى منح إذن التقاط الشاشة من التطبيق أولاً"
                )
            }
            return
        }

        serviceScope.launch {
            // Briefly hide overlay so the floating gold orb and HUD don't obscure candles
            overlayManager.setTemporarilyHiddenForCapture(true)
            delay(220)
            val snapshot = withContext(Dispatchers.Default) {
                latestFrameRef.get()?.let { bmp ->
                    if (!bmp.isRecycled) bmp.copy(Bitmap.Config.ARGB_8888, false) else null
                }
            }
            overlayManager.setTemporarilyHiddenForCapture(false)

            if (snapshot == null) {
                ServerStateHolder.update {
                    it.copy(lastError = "لم يتم استلام إطار شاشة بعد، حرّك الشاشة قليلاً وأعد المحاولة")
                }
                return@launch
            }

            try {
                pipelineRunner.runAnalysisFromBitmap(snapshot)
            } finally {
                if (!snapshot.isRecycled) snapshot.recycle()
            }
        }
    }

    private fun startTelegramPollingLoop() {
        if (telegramPollJob?.isActive == true) return
        ServerStateHolder.update {
            it.copy(isTelegramSyncRunning = true, telegramLastSyncError = null)
        }
        telegramPollJob = serviceScope.launch {
            while (isActive) {
                val settings = settingsRepository.getCurrentSettings()
                if (!settings.telegramSyncEnabled) break

                if (settings.telegramBotToken.isBlank()) {
                    ServerStateHolder.update {
                        it.copy(
                            telegramLastSyncError = "يرجى إدخال توكن بوت تلغرام في الإعدادات"
                        )
                    }
                } else {
                    val nextOffset = settings.telegramLastUpdateId + 1L
                    val result = telegramBotClient.pollUpdates(settings.telegramBotToken, nextOffset)
                    result.onSuccess { updates ->
                        var maxId = settings.telegramLastUpdateId
                        for (u in updates) {
                            if (u.updateId > maxId) maxId = u.updateId
                            if (u.text.startsWith("/start", ignoreCase = true)) {
                                repository.upsertTelegramSubscriber(
                                    chatId = u.chatId,
                                    username = u.username,
                                    firstName = u.firstName
                                )
                                telegramBotClient.sendMessage(
                                    token = settings.telegramBotToken,
                                    chatId = u.chatId,
                                    text = "✅ <b>تم تفعيل اشتراكك في Mr Signal</b>\nستصلك إشارات التداول فور تحليلها مباشرة."
                                )
                            } else if (u.text.startsWith("/stop", ignoreCase = true)) {
                                repository.unsubscribeTelegramUser(u.chatId)
                                telegramBotClient.sendMessage(
                                    token = settings.telegramBotToken,
                                    chatId = u.chatId,
                                    text = "⏸ تم إيقاف إشعارات Mr Signal مؤقتاً. أرسل /start لإعادة التفعيل."
                                )
                            }
                        }
                        if (maxId > settings.telegramLastUpdateId) {
                            settingsRepository.updateTelegramLastUpdateId(maxId)
                        }
                        ServerStateHolder.update {
                            it.copy(
                                telegramLastSyncTime = System.currentTimeMillis(),
                                telegramLastSyncError = null
                            )
                        }
                    }.onFailure { err ->
                        ServerStateHolder.update {
                            it.copy(telegramLastSyncError = err.message ?: "خطأ اتصال تلغرام")
                        }
                    }
                }
                delay(1000L)
            }
            ServerStateHolder.update { it.copy(isTelegramSyncRunning = false) }
        }
    }

    private fun stopTelegramPollingLoop() {
        telegramPollJob?.cancel()
        telegramPollJob = null
        ServerStateHolder.update { it.copy(isTelegramSyncRunning = false) }
    }

    private fun stopServerGracefully() {
        stopTelegramPollingLoop()
        overlayManager.hideButtonOverlay()
        releaseMediaProjectionOnly()
        ServerStateHolder.update {
            ServerRuntimeState(isServerRunning = false)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseMediaProjectionOnly() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
        latestFrameRef.getAndSet(null)?.let {
            if (!it.isRecycled) it.recycle()
        }
    }

    private fun computeCaptureMetrics() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val rawW: Int
        val rawH: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            rawW = bounds.width()
            rawH = bounds.height()
        } else {
            val dm = resources.displayMetrics
            rawW = dm.widthPixels
            rawH = dm.heightPixels
        }
        val scale = if (rawW > 900) 0.65f else 1.0f
        captureWidth = (rawW * scale).toInt().coerceAtLeast(360)
        captureHeight = (rawH * scale).toInt().coerceAtLeast(640)
        captureDpi = resources.displayMetrics.densityDpi
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MrSignalServerService::class.java).apply { action = ACTION_STOP_SERVER },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Mr signal — خادم التداول نشط")
            .setContentText("الزر الذهبي ومزامنة التلغرام جاهزان في الخلفية")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notification_action_stop), stopIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopTelegramPollingLoop()
        overlayManager.hideButtonOverlay()
        releaseMediaProjectionOnly()
        stateObserverJob?.cancel()
        serviceScope.cancel()
        ServerStateHolder.update {
            it.copy(isServerRunning = false, isCaptureReady = false, isOverlayVisible = false)
        }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "mr_signal_server_channel"
        const val NOTIFICATION_ID = 7071

        const val ACTION_START_SERVER = "com.example.action.START_SERVER"
        const val ACTION_STOP_SERVER = "com.example.action.STOP_SERVER"
        const val ACTION_ATTACH_MEDIA_PROJECTION = "com.example.action.ATTACH_MEDIA_PROJECTION"
        const val ACTION_SHOW_OVERLAY = "com.example.action.SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.example.action.HIDE_OVERLAY"
        const val ACTION_SCAN_NOW = "com.example.action.SCAN_NOW"
        const val ACTION_START_TELEGRAM_SYNC = "com.example.action.START_TELEGRAM_SYNC"
        const val ACTION_STOP_TELEGRAM_SYNC = "com.example.action.STOP_TELEGRAM_SYNC"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
    }
}
