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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.sahid.pilldispenser.data.HistoryEvent
import com.sahid.pilldispenser.data.LinkState
import com.sahid.pilldispenser.data.ProtocolCodec

@Composable
fun HistoryScreen(viewModel: DispenserViewModel, onConnectClick: () -> Unit) {
    val connected = viewModel.linkState is LinkState.Connected

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Recent activity",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Newest first. Stored on the dispenser, so the list survives " +
                        "a phone restart.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (viewModel.history.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.History,
                    title = if (connected) "No activity yet" else "Connect to load history",
                    body = if (connected) {
                        "Reminders, dispenses, acknowledgements, and schedule edits " +
                            "will appear here."
                    } else {
                        "Activity is kept on the Arduino. Connect over Bluetooth to " +
                            "read the last 32 events."
                    },
                    action = {
                        Button(
                            onClick = {
                                if (connected) viewModel.refresh() else onConnectClick()
                            },
                        ) {
                            Icon(
                                Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (connected) "Refresh" else "Connect device")
                        }
                    },
                )
            }
        } else {
            items(viewModel.history, key = { it.sequence }) { event ->
                HistoryRow(
                    event = event,
                    scheduleName = viewModel.scheduleName(event.scheduleId),
                )
            }
            item {
                SafetyNote(
                    text = "“Dispensed” means the servo cycle ran. It does not prove " +
                        "the medicine was taken.",
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(event: HistoryEvent, scheduleName: String) {
    val style = eventStyle(event.type)
    val name = when {
        scheduleName.isNotBlank() -> scheduleName
        event.scheduleId > 0 -> "Schedule #${event.scheduleId}"
        else -> ""
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(style.container, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = null,
                    tint = style.content,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = ProtocolCodec.eventLabel(event.type),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (name.isNotBlank()) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = eventTimeLabel(event.time),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class EventStyle(
    val icon: ImageVector,
    val container: Color,
    val content: Color,
)

@Composable
private fun eventStyle(type: String): EventStyle = when (type) {
    "REMINDER" -> EventStyle(
        Icons.Outlined.NotificationsActive,
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer,
    )
    "DISPENSED", "MANUAL_DISPENSE" -> EventStyle(
        Icons.Outlined.Medication,
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer,
    )
    "ACKNOWLEDGED" -> EventStyle(
        Icons.Outlined.TaskAlt,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
    )
    "MISSED" -> EventStyle(
        Icons.Outlined.ErrorOutline,
        MaterialTheme.colorScheme.errorContainer,
        MaterialTheme.colorScheme.onErrorContainer,
    )
    "TIME_SET" -> EventStyle(
        Icons.Outlined.AccessTime,
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.onSurfaceVariant,
    )
    "SCHEDULE_CHANGED" -> EventStyle(
        Icons.Outlined.EditCalendar,
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer,
    )
    "BOOT" -> EventStyle(
        Icons.Outlined.PowerSettingsNew,
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.onSurfaceVariant,
    )
    else -> EventStyle(
        Icons.Outlined.CheckCircle,
        MaterialTheme.colorScheme.surfaceContainerHigh,
        MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
