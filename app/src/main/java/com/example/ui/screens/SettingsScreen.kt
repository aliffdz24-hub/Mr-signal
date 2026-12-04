package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.settings.AppSettings
import com.example.service.ServerRuntimeState
import com.example.ui.theme.Gold24K
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TelegramSky

@Composable
fun SettingsScreen(
    settings: AppSettings,
    serverState: ServerRuntimeState,
    onSaveSettings: (apiKey: String, baseUrl: String, model: String, telegramToken: String) -> Unit,
    onResetDefaults: () -> Unit,
    onToggleTelegramSync: (Boolean) -> Unit,
    onToggleFvgOverlay: (Boolean) -> Unit,
    onSetEnginePreferences: (useLocalPrimary: Boolean, useAiConfirmation: Boolean) -> Unit,
    onShowSavedMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKey by remember { mutableStateOf(settings.apiKey) }
    var baseUrl by remember { mutableStateOf(settings.baseUrl) }
    var model by remember { mutableStateOf(settings.model) }
    var telegramToken by remember { mutableStateOf(settings.telegramBotToken) }
    var showApiKey by remember { mutableStateOf(false) }
    var showBotToken by remember { mutableStateOf(false) }

    LaunchedEffect(settings.apiKey, settings.baseUrl, settings.model, settings.telegramBotToken) {
        apiKey = settings.apiKey
        baseUrl = settings.baseUrl
        model = settings.model
        telegramToken = settings.telegramBotToken
    }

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
            item {
                Text(
                    text = "إعدادات Mr signal",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Gold24K
                )
            }

            // AI Vision Endpoint Settings Card
            item {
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
                            Icon(Icons.Default.Psychology, contentDescription = null, tint = Gold24K)
                            Text(
                                text = "نقطة نهاية الذكاء الاصطناعي (OpenAI)",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("مفتاح API") },
                            placeholder = { Text("sk-...") },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showApiKey) "إخفاء المفتاح" else "إظهار المفتاح"
                                    )
                                }
                            },
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("api_key_input")
                        )

                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("عنوان URL الأساسي") },
                            placeholder = { Text(AppSettings.DEFAULT_BASE_URL) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("base_url_input")
                        )

                        OutlinedTextField(
                            value = model,
                            onValueChange = { model = it },
                            label = { Text("النموذج") },
                            placeholder = { Text(AppSettings.DEFAULT_MODEL) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Psychology, contentDescription = null) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("model_input")
                        )

                        OutlinedButton(
                            onClick = {
                                baseUrl = AppSettings.DEFAULT_BASE_URL
                                model = AppSettings.DEFAULT_MODEL
                                onResetDefaults()
                                onShowSavedMessage("تمت استعادة الرابط والنموذج الافتراضي")
                            },
                            border = BorderStroke(1.dp, ObsidianOutline)
                        ) {
                            Icon(Icons.Default.RestartAlt, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("استعادة الافتراضي (Fortytwo / DeepSeek)")
                        }
                    }
                }
            }

            // Telegram Bot Token + 1s Sync Card
            item {
                val isSyncing = serverState.isTelegramSyncRunning || settings.telegramSyncEnabled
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
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                tint = TelegramSky
                            )
                            Text(
                                text = "إعدادات بوت تلغرام",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        OutlinedTextField(
                            value = telegramToken,
                            onValueChange = { telegramToken = it },
                            label = { Text("توكن بوت تلغرام") },
                            placeholder = { Text("123456789:AAF...") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = { showBotToken = !showBotToken }) {
                                    Icon(
                                        imageVector = if (showBotToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showBotToken) "إخفاء التوكن" else "إظهار التوكن"
                                    )
                                }
                            },
                            visualTransformation = if (showBotToken) VisualTransformation.None else PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("telegram_token_input")
                        )

                        Button(
                            onClick = {
                                onSaveSettings(apiKey, baseUrl, model, telegramToken)
                                onToggleTelegramSync(!isSyncing)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_telegram_sync_button"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TelegramSky,
                                contentColor = Color(0xFF001F2E)
                            )
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isSyncing) "مزامنة كل 1ث نشطة — اضغط للإيقاف" else "حفظ وبدء المزامنة كل 1 ثانية",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Analysis Engine Mode Card
            item {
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
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "التحليل المحلي الفوري (بدون API)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "قراءة محور السعر والشموع واستراتيجيات السكالبينج محلياً بأقل من ثانية",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.useLocalEnginePrimary,
                                onCheckedChange = { enabled ->
                                    onSetEnginePreferences(enabled, settings.useAiConfirmation)
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "تأكيد الذكاء الاصطناعي (اختياري)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "استشارة نموذج API عند ظهور إشارة دون تعطيل المسح المحلي",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.useAiConfirmation,
                                onCheckedChange = { enabled ->
                                    onSetEnginePreferences(settings.useLocalEnginePrimary, enabled)
                                }
                            )
                        }
                    }
                }
            }

            // Chart Overlay Preferences
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "رسم FVG وإشارات BUY/SELL فوق الشارت",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "إظهار طبقة شفافة فوق MetaTrader 5 بعد كل فحص",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.fvgOverlayEnabled,
                            onCheckedChange = onToggleFvgOverlay
                        )
                    }
                }
            }

            // Save Button
            item {
                Button(
                    onClick = {
                        onSaveSettings(apiKey, baseUrl, model, telegramToken)
                        onShowSavedMessage("تم حفظ الإعدادات بنجاح")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("save_settings_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Gold24K,
                        contentColor = Color(0xFF1A1400)
                    )
                ) {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("حفظ الإعدادات", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
