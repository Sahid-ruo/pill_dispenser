package com.sahid.pilldispenser.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sahid.pilldispenser.bluetoothPermission
import com.sahid.pilldispenser.data.LinkState
import com.sahid.pilldispenser.hasBluetoothPermission
import kotlinx.coroutines.launch

private data class TabItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val tabs = listOf(
    TabItem("Today", Icons.Outlined.Home, Icons.Filled.Home),
    TabItem("Schedules", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    TabItem("History", Icons.Outlined.History, Icons.Filled.History),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DispenserApp(viewModel: DispenserViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showDeviceSheet by rememberSaveable { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(hasBluetoothPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionGranted = granted
        if (granted) {
            showDeviceSheet = true
        } else {
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = "Bluetooth permission is needed to connect",
                    actionLabel = "Settings",
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = hasBluetoothPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    val requestConnection = {
        if (hasBluetoothPermission(context)) {
            permissionGranted = true
            showDeviceSheet = true
        } else {
            permissionLauncher.launch(bluetoothPermission())
        }
    }

    val linked = viewModel.linkState is LinkState.Connected
    val statusColor: Color = when (viewModel.linkState) {
        is LinkState.Connected -> MaterialTheme.colorScheme.primary
        LinkState.Connecting -> MaterialTheme.colorScheme.tertiary
        is LinkState.Failed -> MaterialTheme.colorScheme.error
        LinkState.Disconnected -> MaterialTheme.colorScheme.outline
    }
    val statusText: String = when (val link = viewModel.linkState) {
        is LinkState.Connected -> "Connected · ${link.name}"
        LinkState.Connecting -> "Connecting…"
        is LinkState.Failed -> "Connection failed"
        LinkState.Disconnected -> "Not connected · runs standalone"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(tabs[tab].label, style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ConnectionDot(statusColor)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.refresh() },
                        enabled = linked && !viewModel.busy,
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = requestConnection) {
                        Icon(Icons.Outlined.Bluetooth, contentDescription = "Connect device")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                tabs.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (index == 0 && viewModel.status?.reminderActive == true) {
                                        Badge(containerColor = MaterialTheme.colorScheme.tertiary) {
                                            Icon(
                                                Icons.Filled.NotificationsActive,
                                                contentDescription = null,
                                                modifier = Modifier.padding(2.dp),
                                            )
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (tab == index) item.selectedIcon else item.icon,
                                    contentDescription = null,
                                )
                            }
                        },
                        label = { Text(item.label) },
                    )
                }
            }
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(16.dp),
            )
        },
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            when (tab) {
                0 -> TodayScreen(
                    viewModel = viewModel,
                    onConnectClick = requestConnection,
                    onManageSchedules = { tab = 1 },
                )
                1 -> SchedulesScreen(
                    viewModel = viewModel,
                    onConnectClick = requestConnection,
                )
                else -> HistoryScreen(
                    viewModel = viewModel,
                    onConnectClick = requestConnection,
                )
            }
        }
    }

    if (showDeviceSheet) {
        DeviceSheet(
            viewModel = viewModel,
            permissionGranted = permissionGranted,
            onRequestPermission = { permissionLauncher.launch(bluetoothPermission()) },
            onDismiss = { showDeviceSheet = false },
        )
    }
}
