package com.sahid.pilldispenser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sahid.pilldispenser.data.LinkState
import com.sahid.pilldispenser.data.ProtocolCodec
import com.sahid.pilldispenser.data.Schedule
import android.app.TimePickerDialog

@Composable
fun SchedulesScreen(
    viewModel: DispenserViewModel,
    onConnectClick: () -> Unit,
) {
    val connected = viewModel.linkState is LinkState.Connected
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Schedule?>(null) }
    var deleteTarget by remember { mutableStateOf<Schedule?>(null) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text(
                        text = when {
                            !connected -> "Connect to manage doses"
                            viewModel.schedules.isEmpty() -> "No doses scheduled"
                            else -> "${viewModel.schedules.size} scheduled dose" +
                                if (viewModel.schedules.size == 1) "" else "s"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Times use the dispenser's local clock. Each schedule " +
                            "releases one item from the shared bin at reminder time.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!connected) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.CalendarMonth,
                        title = "Dispenser not connected",
                        body = "Schedules live on the Arduino. Connect over Bluetooth " +
                            "to add, edit, or pause them.",
                        action = {
                            androidx.compose.material3.Button(onClick = onConnectClick) {
                                Text("Connect device")
                            }
                        },
                    )
                }
            } else if (viewModel.schedules.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Outlined.CalendarMonth,
                        title = "No schedules yet",
                        body = "Add the first dose time. The dispenser will remind you " +
                            "even when this phone is not nearby.",
                        action = {
                            androidx.compose.material3.Button(
                                onClick = {
                                    editing = null
                                    editorOpen = true
                                },
                            ) { Text("Add schedule") }
                        },
                    )
                }
            } else {
                items(viewModel.schedules, key = { it.id }) { schedule ->
                    ScheduleCard(
                        schedule = schedule,
                        busy = viewModel.busy,
                        onEdit = {
                            editing = schedule
                            editorOpen = true
                        },
                        onToggle = { enabled -> viewModel.setScheduleEnabled(schedule, enabled) },
                        onDelete = { deleteTarget = schedule },
                    )
                }
                item {
                    SafetyNote(
                        text = "Up to 10 schedules are stored on the dispenser. " +
                            "Deleting a schedule also cancels its active reminder.",
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                if (connected) {
                    editing = null
                    editorOpen = true
                } else {
                    onConnectClick()
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text("Add") },
        )
    }

    if (editorOpen) {
        ScheduleDialog(
            existing = editing,
            onDismiss = { editorOpen = false },
            onSave = { name, hour, minute, daysMask, enabled ->
                viewModel.saveSchedule(editing, name, hour, minute, daysMask, enabled)
                editorOpen = false
            },
        )
    }

    deleteTarget?.let { schedule ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
            title = { Text("Delete schedule?") },
            text = {
                Text(
                    "“${schedule.name}” at ${schedule.timeLabel} will be removed from " +
                        "the dispenser. This cannot be undone.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSchedule(schedule)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ScheduleCard(
    schedule: Schedule,
    busy: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        onClick = onEdit,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, top = 16.dp, end = 8.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = schedule.timeLabel,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!schedule.enabled) {
                        Spacer(Modifier.width(10.dp))
                        StatusPill(
                            text = "Paused",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = schedule.name,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = schedule.daySummary(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Switch(
                checked = schedule.enabled,
                onCheckedChange = onToggle,
                enabled = !busy,
            )

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Schedule options")
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ScheduleDialog(
    existing: Schedule?,
    onDismiss: () -> Unit,
    onSave: (String, Int, Int, Int, Boolean) -> Unit,
) {
    val context = LocalContext.current
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var hour by remember(existing?.id) { mutableIntStateOf(existing?.hour ?: 8) }
    var minute by remember(existing?.id) { mutableIntStateOf(existing?.minute ?: 0) }
    var daysMask by remember(existing?.id) {
        mutableIntStateOf(existing?.daysMask ?: 0x7F)
    }
    var enabled by remember(existing?.id) { mutableStateOf(existing?.enabled ?: true) }

    val trimmed = name.trim()
    val nameValid = trimmed.length in 1..ProtocolCodec.MAX_NAME_LENGTH
    val daysValid = daysMask and 0x7F != 0
    val valid = nameValid && daysValid

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add schedule" else "Edit schedule") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(ProtocolCodec.MAX_NAME_LENGTH) },
                    label = { Text("Medicine name") },
                    placeholder = { Text("Metformin") },
                    singleLine = true,
                    isError = !nameValid && name.isNotEmpty(),
                    supportingText = {
                        Text(
                            if (!nameValid && name.isNotEmpty()) {
                                "Use 1–16 characters"
                            } else {
                                "${trimmed.length}/16"
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Column {
                    Text(
                        text = "Reminder time",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, pickedHour, pickedMinute ->
                                    hour = pickedHour
                                    minute = pickedMinute
                                },
                                hour,
                                minute,
                                true,
                            ).show()
                        },
                    ) {
                        Icon(
                            Icons.Outlined.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("%02d:%02d".format(hour, minute))
                    }
                }

                Column {
                    Text(text = "Repeat", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
                            .forEachIndexed { day, label ->
                                val selected = daysMask and (1 shl day) != 0
                                FilterChip(
                                    selected = selected,
                                    onClick = { daysMask = daysMask xor (1 shl day) },
                                    label = { Text(label) },
                                    leadingIcon = if (selected) {
                                        {
                                            Icon(
                                                Icons.Outlined.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                    }
                    if (!daysValid) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Choose at least one day",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enabled", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Paused schedules stay stored but do not run.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (valid) onSave(trimmed, hour, minute, daysMask and 0x7F, enabled)
                },
                enabled = valid,
            ) {
                Text(if (existing == null) "Add" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
