
package com.bizpay.manager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Tx(
    val type: String,
    val channel: String,
    val amount: Double,
    val detail: String,
    val date: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                BizPayApp()
            }
        }
    }
}

@Composable
fun BizPayApp() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences("bizpay_data", 0)
    }

    val records = remember {
        mutableStateListOf<Tx>().apply {
            try {
                val arr = JSONArray(prefs.getString("records", "[]"))
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        Tx(
                            o.getString("type"),
                            o.getString("channel"),
                            o.getDouble("amount"),
                            o.getString("detail"),
                            o.getString("date")
                        )
                    )
                }
            } catch (_: Exception) {}
        }
    }

    val channels = listOf(
        "TOUCH & GO",
        "BIGPAY",
        "MAYBANK",
        "TANTHAI",
        "TRIP"
    )

    var type by remember { mutableStateOf("IN") }
    var channel by remember { mutableStateOf(channels[0]) }
    var amount by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val totalIn = records.filter { it.type == "IN" }.sumOf { it.amount }
    val totalOut = records.filter { it.type == "OUT" }.sumOf { it.amount }

    fun saveRecords() {
        val arr = JSONArray()
        records.forEach {
            arr.put(
                JSONObject().apply {
                    put("type", it.type)
                    put("channel", it.channel)
                    put("amount", it.amount)
                    put("detail", it.detail)
                    put("date", it.date)
                }
            )
        }
        prefs.edit().putString("records", arr.toString()).apply()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
                    w.write("Type,Channel,Amount,Description,Date\n")
                    records.forEach {
                        val safe = it.detail.replace("\"", "\"\"")
                        w.write("${it.type},${it.channel},${it.amount},\"$safe\",${it.date}\n")
                    }
                }
                message = "Export successful"
            } catch (e: Exception) {
                message = "Export failed: ${e.message}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            "BizPay Manager",
            style = MaterialTheme.typography.headlineMedium
        )

        Text("Payment Management")

        Spacer(Modifier.height(16.dp))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("TOTAL INCOME")
                Text(
                    "RM %.2f".format(totalIn),
                    style = MaterialTheme.typography.titleLarge
                )

                Spacer(Modifier.height(8.dp))

                Text("TOTAL OUTGOING")
                Text(
                    "RM %.2f".format(totalOut),
                    style = MaterialTheme.typography.titleLarge
                )

                Spacer(Modifier.height(8.dp))

                Text("NET INFLOW")
                Text(
                    "RM %.2f".format(totalIn - totalOut),
                    style = MaterialTheme.typography.headlineMedium
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Text("ADD TRANSACTION", style = MaterialTheme.typography.titleLarge)

        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    type = "IN"
                    detail = ""
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("IN")
            }

            Button(
                onClick = {
                    type = "OUT"
                    detail = ""
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("OUT")
            }
        }

        Box {
            OutlinedButton(
                onClick = { menuOpen = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Channel: $channel")
            }

            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false }
            ) {
                channels.forEach {
                    DropdownMenuItem(
                        text = { Text(it) },
                        onClick = {
                            channel = it
                            menuOpen = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it },
            label = { Text("Amount (RM)") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal
            ),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = detail,
            onValueChange = { detail = it },
            label = {
                Text(if (type == "IN") "Note (optional)" else "Purpose (required)")
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        Button(
            onClick = {
                val value = amount.toDoubleOrNull()

                if (value == null || value <= 0) {
                    message = "Please enter a valid amount"
                } else if (type == "OUT" && detail.isBlank()) {
                    message = "Please enter outgoing purpose"
                } else {
                    val date = SimpleDateFormat(
                        "yyyy-MM-dd HH:mm",
                        Locale.getDefault()
                    ).format(Date())

                    records.add(
                        0,
                        Tx(type, channel, value, detail.trim(), date)
                    )

                    saveRecords()
                    amount = ""
                    detail = ""
                    message = "Record saved"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("SAVE TRANSACTION")
        }

        Spacer(Modifier.height(8.dp))

        OutlinedButton(
            onClick = {
                exportLauncher.launch("BizPay_Transactions.csv")
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("EXPORT TO EXCEL (CSV)")
        }

        if (message.isNotBlank()) {
            Text(message, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(16.dp))

        Text("TRANSACTION HISTORY", style = MaterialTheme.typography.titleLarge)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(records) { index, record ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${record.type} - ${record.channel}")
                        Text("RM %.2f".format(record.amount))
                        if (record.detail.isNotBlank()) {
                            Text(record.detail)
                        }
                        Text(record.date)

                        if (record.type == "OUT") {
                            Text("Purpose: ${record.detail}")
                        }

                        TextButton(
                            onClick = {
                                records.removeAt(index)
                                saveRecords()
                            }
                        ) {
                            Text("DELETE")
                        }
                    }
                }
            }
        }
    }
}
