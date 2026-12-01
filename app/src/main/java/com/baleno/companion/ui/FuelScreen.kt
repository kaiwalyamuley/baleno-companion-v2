package com.baleno.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.baleno.companion.data.FuelEntry
import com.baleno.companion.data.Repository
import com.baleno.companion.data.fuelStats
import com.baleno.companion.util.Fmt

@Composable
fun FuelScreen() {
    val repo = BalenoApp.repo
    val entries by repo.fuel.collectAsState(initial = emptyList())
    val settings by repo.settings.collectAsState()
    val stats = remember(entries) { fuelStats(entries) }
    var showAdd by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<FuelEntry?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Panel(Modifier.weight(1f)) {
                Stat("Average mileage", stats.avgKmpl?.let { "${Fmt.num(it)} km/l" } ?: "Needs 2 full tanks")
            }
            Panel(Modifier.weight(1f)) { Stat("Total spent", Fmt.money(stats.totalSpend)) }
            Panel(Modifier.weight(1f)) { Stat("Fuel bought", "${Fmt.num(stats.totalLitres)} L") }
            BigButton("Log fill", Icons.Filled.Add) { showAdd = true }
        }
        Spacer(Modifier.height(12.dp))
        if (entries.isEmpty()) {
            Text(
                "Log every fill. Fill the tank to full when you can: mileage is worked out between two full-tank fills.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(entries, key = { it.id }) { e ->
                Panel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${Fmt.dateTime(e.time)} · ${Fmt.money(e.total)}",
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "${Fmt.num(e.litres, 2)} L at ₹${Fmt.num(e.pricePerLitre, 2)}/L · odometer ${Fmt.kmValue(e.odometerKm)}" +
                                    if (e.fullTank) " · full tank" else "",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { confirmDelete = e }) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddFuelDialog(
            defaultOdo = Repository.odometerKm(settings),
            defaultPrice = settings.fuelPricePerL,
            onDismiss = { showAdd = false },
            onSave = { repo.addFuel(it); showAdd = false },
        )
    }
    confirmDelete?.let { e ->
        ConfirmDialog(
            title = "Delete the fill from ${Fmt.dateTime(e.time)}?",
            onConfirm = { repo.deleteFuel(e); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
private fun AddFuelDialog(defaultOdo: Double, defaultPrice: Double, onDismiss: () -> Unit, onSave: (FuelEntry) -> Unit) {
    var odo by remember { mutableStateOf(Fmt.num(defaultOdo, 0)) }
    var amount by remember { mutableStateOf("") }
    var price by remember { mutableStateOf(Fmt.num(defaultPrice, 2)) }
    var full by remember { mutableStateOf(true) }
    val odoV = odo.toDoubleOrNull()
    val amountV = amount.toDoubleOrNull()?.takeIf { it > 0 }
    val priceV = price.toDoubleOrNull()?.takeIf { it > 0 }
    // Litres = amount paid ÷ price per litre (what the pump receipt shows).
    val litresV = if (amountV != null && priceV != null) amountV / priceV else null
    val valid = odoV != null && litresV != null && priceV != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log fuel fill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(odo, { odo = it }, "Odometer reading (km)")
                NumberField(price, { price = it }, "Price per litre (₹)")
                NumberField(amount, { amount = it }, "Amount paid (₹)")
                Text(
                    if (litresV != null) "= ${Fmt.num(litresV, 2)} litres" else "Litres are worked out from the amount and price",
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = full, onCheckedChange = { full = it })
                    Text("Filled to full tank")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    if (odoV != null && litresV != null && priceV != null) {
                        onSave(FuelEntry(time = System.currentTimeMillis(), odometerKm = odoV, litres = Math.round(litresV * 100) / 100.0, pricePerLitre = priceV, fullTank = full))
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
