package com.sahid.pilldispenser.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sahid.pilldispenser.data.LinkState
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun TodayScreen(
    viewModel: DispenserViewModel,
    onConnectClick: () -> Unit,
    onManageSchedules: () -> Unit,
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = LocalDateTime.now()
        }
    }

    val connected = viewModel.linkState is LinkState.Connected
    val status = viewModel.status
    val next = viewModel.nextDose(now)
    val reminderName = status?.reminderName?.takeIf { it.isNotBlank() }
        ?: viewModel.scheduleName(status?.reminderId ?: 0)
    var showDispenseDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = todayLabel(now.toLocalDate()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Your dispenser at a glance",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }

        if (status?.reminderActive == true) {
            item {
                ReminderCard(
                    name = reminderName,
                    busy = viewModel.busy,
                    onAcknowledge = viewModel::acknowledgeReminder,
                )
            }
        }

        if (!connected) {
            item {
                ConnectCard(
                    failedMessage = (viewModel.linkState as? LinkState.Failed)?.message,
                    onConnectClick = onConnectClick,
                )
            }
        }

        if (connected && viewModel.schedules.isNotEmpty()) {
            item {
                NextDoseCard(
                    next = next,
                    now = now,
                )
            }
        }

        if (connected && status != null && viewModel.schedules.isEmpty()) {
            item {
                NoSchedulesCard(onManageSchedules)
            }
        }

        item {
            TimeCard(
                status = status,
                connected = connected,
                busy = viewModel.busy,
                lastSynced = viewModel.lastSynced,
                onSync = viewModel::syncTime,
            )
        }

        item {
            ManualDispenseCard(
                enabled = connected && !viewModel.busy,
                onClick = { showDispenseDialog = true },
            )
        }

        if (status != null) {
            item { DeviceCard(status = status) }
        }

        item { SafetyNote() }
    }

    if (showDispenseDialog) {
        AlertDialog(
            onDismissRequest = { showDispenseDialog = false },
            icon = { Icon(Icons.Outlined.Warning, contentDescription = null) },
            title = { Text("Dispense one dose?") },
            text = {
                Text(
                    "This moves the servo and releases one item from the dispenser. " +
                        "Make sure the device is loaded and in place before continuing.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDispenseDialog = false
                        viewModel.dispenseNow()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Dispense")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDispenseDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ReminderCard(name: String, busy: Boolean, onAcknowledge: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    SectionLabel("Reminder active")
                    Text(
                        text = name.ifBlank { "Scheduled dose" },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "The buzzer is running. Acknowledge to stop it. This does not " +
                    "confirm that the medicine was taken.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onAcknowledge,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                ),
            ) {
                Text("Acknowledge")
            }
        }
    }
}

@Composable
private fun ConnectCard(failedMessage: String?, onConnectClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Bluetooth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text("Not connected", style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (failedMessage != null) {
                    failedMessage
                } else {
                    "Schedules and reminders keep running on the dispenser. " +
                        "Connect over Bluetooth to manage them from this phone."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (failedMessage != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onConnectClick) { Text("Connect device") }
        }
    }
}

@Composable
private fun NextDoseCard(next: com.sahid.pilldispenser.data.NextDose?, now: LocalDateTime) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                SectionLabel("Next dose")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = next?.schedule?.name ?: "No upcoming doses",
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (next != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = nextDoseLabel(next, now),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Text(
                        text = relativeDoseLabel(next, now),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        text = "All scheduled doses have passed for today.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Icon(
                Icons.Outlined.Medication,
                contentDescription = null,
                modifier = Modifier.size(42.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun NoSchedulesCard(onManageSchedules: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("No doses scheduled", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Add a medicine and a time, and the dispenser will remind you " +
                    "even when this phone is away.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onManageSchedules) { Text("Add a schedule") }
        }
    }
}

@Composable
private fun TimeCard(
    status: com.sahid.pilldispenser.data.DeviceStatus?,
    connected: Boolean,
    busy: Boolean,
    lastSynced: LocalDateTime?,
    onSync: () -> Unit,
) {
    val rtcValid = status?.rtcValid == true
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Dispenser time")
                Spacer(Modifier.weight(1f))
                if (status != null) {
                    StatusPill(
                        text = if (rtcValid) "RTC OK" else "RTC not set",
                        color = if (rtcValid) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = status?.let { clockLabel(it.time) } ?: "--:--",
                style = MaterialTheme.typography.displaySmall,
            )
            Text(
                text = dateLabel(status?.time),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (connected && !rtcValid) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "The clock is not set. Schedules will not run until " +
                            "the dispenser time is synced.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onSync, enabled = connected && !busy) {
                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sync phone time")
                }
                Spacer(Modifier.weight(1f))
                if (lastSynced != null) {
                    Text(
                        text = "Synced " + lastSynced.format(
                            DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ManualDispenseCard(enabled: Boolean, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Manual dispense", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Releases one item from the shared bin. Asks for confirmation first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onClick,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Text("Dispense")
            }
        }
    }
}

@Composable
private fun DeviceCard(status: com.sahid.pilldispenser.data.DeviceStatus) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Device")
                Spacer(Modifier.weight(1f))
                StatusPill(
                    text = status.link.replaceFirstChar { it.uppercase() },
                    color = if (status.link == "active") {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell(
                    label = "Schedules",
                    value = "${status.scheduleCount} of 10",
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = "Servo",
                    value = status.servo.replaceFirstChar { it.uppercase() },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCell(
                    label = "Storage",
                    value = when {
                        !status.storageOk -> "Check"
                        status.storageRecovered -> "Recovered"
                        else -> "OK"
                    },
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    label = "Firmware",
                    value = status.firmware,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
