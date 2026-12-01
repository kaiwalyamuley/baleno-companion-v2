package com.baleno.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Call
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.DueInfo
import com.baleno.companion.data.DueLevel
import com.baleno.companion.data.MaintenanceItem
import com.baleno.companion.data.Repository
import com.baleno.companion.data.due
import com.baleno.companion.data.intervalText
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.Fmt

@Composable
fun MaintenanceScreen() {
    val repo = BalenoApp.repo
    val items by repo.maintenance.collectAsState(initial = emptyList())
    val settings by repo.settings.collectAsState()
    val odo = Repository.odometerKm(settings)
    val now by rememberNow(60_000)
    var showAdd by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<MaintenanceItem?>(null) }
    val sorted = items.map { it to it.due(odo, now) }.sortedBy { it.second.level.rank }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Service & reminders", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Odometer ${Fmt.kmValue(odo)}. Correct it in Settings, or log a fuel fill.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BigButton("Add", Icons.Filled.Add) { showAdd = true }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 300.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1.7f),
            ) {
                items(sorted, key = { it.first.id }) { (item, due) ->
                    MaintenanceCard(item, due, onDone = { repo.markDone(item) }, onDelete = { confirmDelete = item })
                }
            }
            ServicePlanner(sorted, settings, Modifier.weight(1f))
        }
    }

    if (showAdd) {
        AddMaintenanceDialog(
            onDismiss = { showAdd = false },
            onAdd = { name, km, days ->
                repo.addMaintenance(name, km, days)
                showAdd = false
            },
        )
    }
    confirmDelete?.let { item ->
        ConfirmDialog(
            title = "Delete \"${item.name}\"?",
            onConfirm = { repo.deleteMaintenance(item); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
}

/** Skoda Connect-style planner: countdown to the next job, call the service centre, history. */
@Composable
private fun ServicePlanner(sorted: List<Pair<MaintenanceItem, DueInfo>>, settings: com.baleno.companion.data.Settings, modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = BalenoApp.repo
    val history by repo.serviceLog.collectAsState(initial = emptyList())
    var phone by remember { mutableStateOf(settings.serviceCentrePhone) }
    val next = sorted.filter { it.second.level != DueLevel.UNKNOWN }
        .minByOrNull { (_, d) -> minOf(d.daysLeft?.toDouble() ?: 1e9, (d.kmLeft ?: 1e9) / 40.0) }
    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
            BoardLabel("NEXT SERVICE")
            if (next == null) {
                Text("Tap \"Mark done\" after a service to start the countdown.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val (item, due) = next
                Text(item.name, style = MaterialTheme.typography.titleMedium)
                val big = due.daysLeft?.let { if (it < 0) "${-it} days late" else "$it days" }
                    ?: due.kmLeft?.let { if (it < 0) "${Fmt.kmValue(-it)} late" else Fmt.kmValue(it) } ?: "—"
                Text(
                    big, fontFamily = com.baleno.companion.ui.theme.Orbitron, fontSize = 30.sp,
                    color = when (due.level) { DueLevel.OVERDUE -> Bad; DueLevel.SOON -> Warn; else -> Good },
                )
                Text(due.text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Panel(Modifier.fillMaxWidth(), padding = 14.dp, spacing = 8.dp) {
            BoardLabel("SERVICE CENTRE")
            OutlinedTextField(
                phone, { phone = it.filter { c -> c.isDigit() || c == '+' || c == ' ' } },
                label = { Text("Phone number") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
            )
            BigButton("Call service centre", Icons.Filled.Call, Modifier.fillMaxWidth()) {
                val number = phone.trim()
                if (number.isEmpty()) {
                    android.widget.Toast.makeText(context, "Enter the service centre's number first", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    if (number != settings.serviceCentrePhone) repo.prefs.update { it.copy(serviceCentrePhone = number) }
                    // Opens the dialer (or the head unit's Bluetooth phone app) with the number filled in.
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + number.replace(" ", "")))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }.onFailure {
                        android.widget.Toast.makeText(context, "No phone app on this head unit", android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        Panel(Modifier.fillMaxWidth(), padding = 14.dp, spacing = 6.dp) {
            BoardLabel("SERVICE HISTORY")
            if (history.isEmpty()) {
                Text("Every \"Mark done\" is recorded here with the date and odometer.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            history.take(30).forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.itemName, fontWeight = FontWeight.SemiBold)
                        Text("${Fmt.dateOnly(r.time)} · ${Fmt.kmValue(r.odometerKm)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { repo.deleteServiceRecord(r) }) { Icon(Icons.Filled.Delete, contentDescription = "Remove entry") }
                }
            }
        }
    }
}

@Composable
private fun MaintenanceCard(item: MaintenanceItem, due: DueInfo, onDone: () -> Unit, onDelete: () -> Unit) {
    val color = when (due.level) {
        DueLevel.OVERDUE -> Bad
        DueLevel.SOON -> Warn
        DueLevel.OK -> Good
        DueLevel.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
        }
        Text(item.intervalText(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(due.text, color = color)
        val last = listOfNotNull(
            item.lastDoneDate?.let { Fmt.dateOnly(it) },
            item.lastDoneKm?.let { Fmt.kmValue(it) },
        )
        if (last.isNotEmpty()) {
            Text("Last done: " + last.joinToString(" at "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onDone) { Text("Mark done today") }
    }
}

@Composable
private fun AddMaintenanceDialog(onDismiss: () -> Unit, onAdd: (String, Int?, Int?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("") }
    val kmValue = km.toIntOrNull()?.takeIf { it > 0 }
    val daysValue = days.toIntOrNull()?.takeIf { it > 0 }
    val valid = name.isNotBlank() && (kmValue != null || daysValue != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name, e.g. Wiper blades") }, singleLine = true)
                NumberField(km, { km = it }, "Every … km (optional)")
                NumberField(days, { days = it }, "Every … days (optional)")
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(name.trim(), kmValue, daysValue) }, enabled = valid) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
