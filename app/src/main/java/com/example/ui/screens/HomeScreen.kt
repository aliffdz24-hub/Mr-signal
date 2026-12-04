package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.ScreenshotMonitor
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MrSignalRepository
import com.example.data.local.SignalRecordEntity
import com.example.data.local.TelegramSubscriberEntity
import com.example.data.settings.AppSettings
import com.example.domain.TradeDirection
import com.example.service.ServerRuntimeState
import com.example.ui.components.CandleFvgChart
import com.example.ui.theme.BearishContainer
import com.example.ui.theme.BearishCrimson
import com.example.ui.theme.BullishContainer
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.Gold24K
import com.example.ui.theme.GoldBright
import com.example.ui.theme.GoldDeepContainer
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeutralAmber
import com.example.ui.theme.NeutralContainer
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TelegramSky
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    settings: AppSettings,
    serverState: ServerRuntimeState,
    signals: List<SignalRecordEntity>,
    subscribers: List<TelegramSubscriberEntity>,
    totalStoredCandles: Int,
    hasOverlayPermission: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onToggleTelegramSync: (Boolean) -> Unit,
    onToggleFvgOverlay: (Boolean) -> Unit,
    onClearChartHud: () -> Unit,
    onScanNow: () -> Unit,
    onClearSignals: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Hero Server Console Card
            item {
                ServerHeroCard(
                    serverState = serverState,
                    totalStoredCandles = totalStoredCandles,
                    hasOverlayPermission = hasOverlayPermission,
                    onStartServer = onStartServer,
                    onStopServer = onStopServer,
                    onScanNow = onScanNow
                )
            }

            // 2. Permissions & Floating Gold Orb Control Card
            item {
                PermissionsAndOverlayCard(
                    hasOverlayPermission = hasOverlayPermission,
                    serverState = serverState,
                    fvgOverlayEnabled = settings.fvgOverlayEnabled,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onRequestMediaProjection = onRequestMediaProjection,
                    onToggleOverlay = onToggleOverlay,
                    onToggleFvgOverlay = onToggleFvgOverlay,
                    onClearChartHud = onClearChartHud
                )
            }

            // 3. Telegram 1-Second Sync & Subscribers Card
            item {
                TelegramSyncCard(
                    settings = settings,
                    serverState = serverState,
                    subscribers = subscribers,
                    onToggleSync = onToggleTelegramSync
                )
            }

            // 4. Signal Feed Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CandlestickChart,
                            contentDescription = null,
                            tint = Gold24K
                        )
                        Text(
                            text = "سجل الإشارات والتحليلات",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    if (signals.isNotEmpty()) {
                        IconButton(onClick = onClearSignals) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "مسح السجل",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 5. Empty State or Signal Cards
            if (signals.isEmpty()) {
                item {
                    EmptySignalsCard(
                        readyWithoutKey = settings.useLocalEnginePrimary || settings.apiKey.isNotBlank()
                    )
                }
            } else {
                items(signals, key = { it.id }) { signal ->
                    SignalCard(signal = signal)
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ServerHeroCard(
    serverState: ServerRuntimeState,
    totalStoredCandles: Int,
    hasOverlayPermission: Boolean,
    onStartServer: () -> Unit,
    onStopServer: () -> Unit,
    onScanNow: () -> Unit
) {
    val borderBrush = if (serverState.isServerRunning) {
        Brush.linearGradient(listOf(Gold24K, BullishEmerald))
    } else {
        Brush.linearGradient(listOf(ObsidianOutline, ObsidianOutline))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, borderBrush, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Gold24K.copy(alpha = if (serverState.isServerRunning) 0.12f else 0.04f),
                            Color.Transparent
                        )
                    )
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(GoldBright, Gold24K))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "MS",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color(0xFF1A1400)
                        )
                    }
                    Column {
                        Text(
                            text = "Mr signal",
                            style = MaterialTheme.typography.headlineMedium,
                            color = GoldBright
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (serverState.isServerRunning) BullishEmerald else NeutralAmber
                                    )
                            )
                            Text(
                                text = if (serverState.isServerRunning) {
                                    "الخادم يعمل في المقدمة"
                                } else {
                                    "الخادم متوقف"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianCardElevated
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "$totalStoredCandles",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily
                            ),
                            color = Gold24K
                        )
                        Text(
                            text = "شمعة مدمجة",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Live Scan Stage Status Bar
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianCardElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = serverState.lastError ?: serverState.scanStageText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (serverState.lastError != null) BearishCrimson else MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (serverState.isScanning) {
                            Spacer(Modifier.width(8.dp))
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Gold24K
                            )
                        }
                    }
                    if (serverState.isScanning) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = Gold24K
                        )
                    }
                }
            }

            // Server Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (serverState.isServerRunning) {
                    OutlinedButton(
                        onClick = onStopServer,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("stop_server_button"),
                        border = BorderStroke(1.dp, BearishCrimson),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BearishCrimson)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("إيقاف الخادم")
                    }
                } else {
                    Button(
                        onClick = onStartServer,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("start_server_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Gold24K,
                            contentColor = Color(0xFF1A1400)
                        )
                    ) {
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("تشغيل الخادم", fontWeight = FontWeight.Bold)
                    }
                }

                FilledTonalButton(
                    onClick = onScanNow,
                    enabled = serverState.isCaptureReady && !serverState.isScanning,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("scan_now_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (hasOverlayPermission && serverState.isCaptureReady) {
                            GoldDeepContainer
                        } else {
                            ObsidianCardElevated
                        },
                        contentColor = GoldBright
                    )
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("تحليل الآن")
                }
            }
        }
    }
}

@Composable
private fun PermissionsAndOverlayCard(
    hasOverlayPermission: Boolean,
    serverState: ServerRuntimeState,
    fvgOverlayEnabled: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onToggleOverlay: (Boolean) -> Unit,
    onToggleFvgOverlay: (Boolean) -> Unit,
    onClearChartHud: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianOutline)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Layers,
                    contentDescription = null,
                    tint = Gold24K
                )
                Text(
                    text = "الزر الذهبي العائم و التقاط MT5",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            // Permission Rows
            PermissionActionRow(
                title = if (hasOverlayPermission) "إذن الظهور فوق التطبيقات مفعّل" else "منح إذن الظهور فوق MetaTrader 5",
                granted = hasOverlayPermission,
                icon = Icons.Default.Layers,
                buttonLabel = "تفعيل الإذن",
                testTag = "grant_overlay_button",
                onClick = onRequestOverlayPermission
            )

            PermissionActionRow(
                title = if (serverState.isCaptureReady) "التقاط الشاشة (MediaProjection) متصل وجاهز" else "منح إذن التقاط الشاشة (مرة واحدة)",
                granted = serverState.isCaptureReady,
                icon = Icons.Default.ScreenshotMonitor,
                buttonLabel = "منح الآن",
                testTag = "grant_capture_button",
                onClick = onRequestMediaProjection
            )

            HorizontalDivider(color = ObsidianOutline)

            // Floating Gold Button Visibility Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "إظهار الزر الذهبي العائم",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "يظهر فوق MT5 لالتقاط الشارت بنقرة واحدة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = serverState.isOverlayVisible,
                    enabled = hasOverlayPermission,
                    onCheckedChange = onToggleOverlay,
                    modifier = Modifier.testTag("overlay_visibility_switch")
                )
            }

            // FVG + BUY/SELL HUD Overlay Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "رسم مناطق FVG والإشارات فوق الشارت",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = "عرض FVG وخطوط الدخول والهدف فوق MT5 مباشرة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = fvgOverlayEnabled,
                    onCheckedChange = onToggleFvgOverlay,
                    modifier = Modifier.testTag("fvg_hud_switch")
                )
            }

            if (serverState.activeOverlayPayload != null) {
                OutlinedButton(
                    onClick = onClearChartHud,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Text("مسح الرسوم الحالية من فوق الشارت")
                }
            }
        }
    }
}

@Composable
private fun PermissionActionRow(
    title: String,
    granted: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (granted) BullishContainer.copy(alpha = 0.45f) else NeutralContainer.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else icon,
                contentDescription = null,
                tint = if (granted) BullishEmerald else NeutralAmber,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (!granted) {
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick,
                modifier = Modifier.testTag(testTag),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Gold24K,
                    contentColor = Color(0xFF1A1400)
                )
            ) {
                Text(buttonLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun TelegramSyncCard(
    settings: AppSettings,
    serverState: ServerRuntimeState,
    subscribers: List<TelegramSubscriberEntity>,
    onToggleSync: (Boolean) -> Unit
) {
    val isSyncing = serverState.isTelegramSyncRunning || settings.telegramSyncEnabled

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(
            1.dp,
            if (isSyncing) TelegramSky.copy(alpha = 0.65f) else ObsidianOutline
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        tint = TelegramSky
                    )
                    Column {
                        Text(
                            text = "بوت تلغرام — مزامنة كل 1 ثانية",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "يستقبل /start تلقائياً ويرسل الإشارات لكل مشترك",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TelegramSky.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${subscribers.size} مشترك",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = TelegramSky
                    )
                }
            }

            if (serverState.telegramLastSyncError != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = NeutralAmber,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = serverState.telegramLastSyncError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NeutralAmber
                    )
                }
            } else if (serverState.telegramLastSyncTime != null && isSyncing) {
                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                Text(
                    text = "آخر فحص /start: ${fmt.format(Date(serverState.telegramLastSyncTime))}",
                    style = MaterialTheme.typography.labelMedium,
                    color = BullishEmerald
                )
            }

            Button(
                onClick = { onToggleSync(!isSyncing) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("telegram_sync_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSyncing) BearishContainer else TelegramSky,
                    contentColor = if (isSyncing) BearishCrimson else Color(0xFF001F2E)
                )
            ) {
                Icon(
                    imageVector = if (isSyncing) Icons.Default.Stop else Icons.Default.Sync,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isSyncing) "إيقاف المزامنة التلقائية (1ث)" else "تفعيل المزامنة كل 1 ثانية",
                    fontWeight = FontWeight.Bold
                )
            }

            if (subscribers.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(subscribers, key = { it.chatId }) { sub ->
                        val label = sub.username?.let { "@$it" }
                            ?: sub.firstName
                            ?: sub.chatId.toString()
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = ObsidianCardElevated,
                            border = BorderStroke(1.dp, ObsidianOutline)
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignalCard(signal: SignalRecordEntity) {
    val direction = remember(signal.direction) { MrSignalRepository.parseDirection(signal.direction) }
    val rules = remember(signal.rulesJson) { MrSignalRepository.parseRules(signal.rulesJson) }
    val fvgZones = remember(signal.fvgJson) { MrSignalRepository.parseFvgZones(signal.fvgJson) }
    val candles = remember(signal.candlesJson) { MrSignalRepository.parseCandles(signal.candlesJson) }
    var expanded by remember { mutableStateOf(candles.isNotEmpty()) }

    val (badgeBg, badgeFg, dirIcon) = when (direction) {
        TradeDirection.BUY -> Triple(BullishContainer, BullishEmerald, Icons.AutoMirrored.Filled.TrendingUp)
        TradeDirection.SELL -> Triple(BearishContainer, BearishCrimson, Icons.AutoMirrored.Filled.TrendingDown)
        TradeDirection.NONE -> Triple(NeutralContainer, NeutralAmber, Icons.Default.AutoAwesome)
    }

    val timeStr = remember(signal.createdAt) {
        SimpleDateFormat("HH:mm • dd/MM", Locale.US).format(Date(signal.createdAt))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = badgeBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = dirIcon,
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = direction.arabicLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = badgeFg
                            )
                        }
                    }
                    Text(
                        text = "${signal.symbol} • ${signal.timeframe}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    )
                }
                Text(
                    text = timeStr,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (direction != TradeDirection.NONE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PriceMetricPill("الدخول", signal.entry, Gold24K, Modifier.weight(1f))
                    PriceMetricPill("SL", signal.stopLoss, BearishCrimson, Modifier.weight(1f))
                    PriceMetricPill("TP1", signal.tp1, BullishEmerald, Modifier.weight(1f))
                    PriceMetricPill("TP2", signal.tp2, Color(0xFF34D399), Modifier.weight(1f))
                }
            }

            // Source & Confidence Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = signal.source,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (signal.phase == 2) NeutralAmber else GoldBright,
                    modifier = Modifier.weight(1f)
                )
                if (signal.telegramSentCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = TelegramSky.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "أُرسلت لـ ${signal.telegramSentCount}",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = TelegramSky
                        )
                    }
                }
            }

            if (signal.summary.isNotBlank()) {
                Text(
                    text = signal.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (rules.isNotEmpty()) {
                        rules.forEach { rule ->
                            Text(
                                text = "• $rule",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (candles.isNotEmpty()) {
                        CandleFvgChart(
                            candles = candles,
                            fvgZones = fvgZones,
                            direction = direction,
                            entry = signal.entry,
                            stopLoss = signal.stopLoss,
                            tp1 = signal.tp1,
                            tp2 = signal.tp2
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceMetricPill(
    label: String,
    value: Double?,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianCardElevated
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value?.let { String.format(Locale.US, "%.2f", it) } ?: "--",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EmptySignalsCard(readyWithoutKey: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianOutline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CandlestickChart,
                contentDescription = null,
                tint = Gold24K,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = "لا توجد إشارات محللة بعد",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = if (readyWithoutKey) {
                    "المحرك المحلي الفوري جاهز! شغّل الخادم وامنح الإذنين، ثم افتح MetaTrader 5 واضغط الزر الذهبي العائم للتحليل ورسم الفجوات."
                } else {
                    "انتقل إلى الإعدادات لإدخال مفتاح API أو تفعيل المحرك المحلي، ثم ابدأ المسح فوق MT5."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
