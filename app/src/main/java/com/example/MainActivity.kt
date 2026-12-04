package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.MainViewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.Gold24K
import com.example.ui.theme.GoldDeepContainer
import com.example.ui.theme.MrSignalTheme
import com.example.ui.theme.ObsidianSurface
import kotlinx.coroutines.launch

private const val ROUTE_HOME = "home"
private const val ROUTE_SETTINGS = "settings"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MrSignalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    MrSignalApp()
                }
            }
        }
    }
}

@Composable
fun MrSignalApp(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()

    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val signals by viewModel.signalsState.collectAsStateWithLifecycle()
    val subscribers by viewModel.subscribersState.collectAsStateWithLifecycle()
    val totalStoredCandles by viewModel.totalStoredCandles.collectAsStateWithLifecycle()

    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    // Refresh overlay permission whenever user returns from System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.startServerService()
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.attachMediaProjection(result.resultCode, result.data!!)
            scope.launch {
                snackbarHostState.showSnackbar("تم حفظ إذن التقاط الشاشة وتشغيل الخادم")
            }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("تم إلغاء إذن التقاط الشاشة")
            }
        }
    }

    fun requestMediaProjectionFlow() {
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    fun requestOverlayFlow() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
    }

    fun startServerWithNotificationCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startServerService()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_HOME

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = ObsidianSurface) {
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_HOME,
                            onClick = {
                                navController.navigate(ROUTE_HOME) {
                                    popUpTo(ROUTE_HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                    contentDescription = "الرئيسية"
                                )
                            },
                            label = { Text("الرئيسية") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Gold24K,
                                selectedTextColor = Gold24K,
                                indicatorColor = GoldDeepContainer
                            ),
                            modifier = Modifier.testTag("nav_home")
                        )
                        NavigationBarItem(
                            selected = currentRoute == ROUTE_SETTINGS,
                            onClick = {
                                navController.navigate(ROUTE_SETTINGS) {
                                    popUpTo(ROUTE_HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                    contentDescription = "الإعدادات"
                                )
                            },
                            label = { Text("الإعدادات") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Gold24K,
                                selectedTextColor = Gold24K,
                                indicatorColor = GoldDeepContainer
                            ),
                            modifier = Modifier.testTag("nav_settings")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(containerColor = ObsidianSurface) {
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_HOME,
                            onClick = {
                                navController.navigate(ROUTE_HOME) {
                                    popUpTo(ROUTE_HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                    contentDescription = "الرئيسية"
                                )
                            },
                            label = { Text("الرئيسية") },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = Gold24K,
                                selectedTextColor = Gold24K,
                                indicatorColor = GoldDeepContainer
                            ),
                            modifier = Modifier.testTag("nav_home")
                        )
                        NavigationRailItem(
                            selected = currentRoute == ROUTE_SETTINGS,
                            onClick = {
                                navController.navigate(ROUTE_SETTINGS) {
                                    popUpTo(ROUTE_HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (currentRoute == ROUTE_SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                    contentDescription = "الإعدادات"
                                )
                            },
                            label = { Text("الإعدادات") },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = Gold24K,
                                selectedTextColor = Gold24K,
                                indicatorColor = GoldDeepContainer
                            ),
                            modifier = Modifier.testTag("nav_settings")
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_HOME
                    ) {
                        composable(ROUTE_HOME) {
                            HomeScreen(
                                settings = settings,
                                serverState = serverState,
                                signals = signals,
                                subscribers = subscribers,
                                totalStoredCandles = totalStoredCandles,
                                hasOverlayPermission = hasOverlayPermission,
                                onRequestOverlayPermission = { requestOverlayFlow() },
                                onRequestMediaProjection = { requestMediaProjectionFlow() },
                                onStartServer = { startServerWithNotificationCheck() },
                                onStopServer = { viewModel.stopServerService() },
                                onToggleOverlay = { show -> viewModel.toggleOverlay(show) },
                                onToggleTelegramSync = { enable -> viewModel.toggleTelegramSync(enable) },
                                onToggleFvgOverlay = { enabled -> viewModel.setFvgOverlayEnabled(enabled) },
                                onClearChartHud = { viewModel.clearChartHud() },
                                onScanNow = { viewModel.triggerScanNow() },
                                onClearSignals = { viewModel.clearSignalHistory() }
                            )
                        }
                        composable(ROUTE_SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                serverState = serverState,
                                onSaveSettings = { key, url, mdl, tg ->
                                    viewModel.saveSettings(key, url, mdl, tg)
                                },
                                onResetDefaults = { viewModel.resetDefaults() },
                                onToggleTelegramSync = { enable -> viewModel.toggleTelegramSync(enable) },
                                onToggleFvgOverlay = { enabled -> viewModel.setFvgOverlayEnabled(enabled) },
                                onSetEnginePreferences = { localPrimary, aiConfirm ->
                                    viewModel.setEnginePreferences(localPrimary, aiConfirm)
                                },
                                onShowSavedMessage = { msg ->
                                    scope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
