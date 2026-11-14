
package com.bizpay.manager

import android.os.Bundle
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class Transaction(
    val id: Long,
    val type: String,
    val channel: String,
    val amount: Double,
    val note: String,
    val date: String
)

private val channels = listOf(
    "TOUCH & GO",
    "BIGPAY",
    "MAYBANK",
    "TANTHAI",
    "TRIP"
)

private fun loadTransactions(context: Context): MutableList<Transaction> {
    val result = mutableListOf<Transaction>()
    try {
        val prefs = context.getSharedPreferences("bizpay", Context.MODE_PRIVATE)
        val array = JSONArray(prefs.getString("records", "[]"))
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            result.add(
                Transaction(
                    o.getLong("id"),
                    o.getString("type"),
                    o.getString("channel"),
                    o.getDouble("amount"),
                    o.optString("note", ""),
                    o.getString("date")
                )
            )
        }
    } catch (_: Exception) {
    }
    return result
}

private fun saveTransactions(
    context: Context,
    records: List<Transaction>
) {
    val array = JSONArray()
    records.forEach {
        array.put(
            JSONObject().apply {
                put("id", it.id)
                put("type", it.type)
                put("channel", it.channel)
                put("amount", it.amount)
                put("note", it.note)
                put("date", it.date)
            }
        )
    }
    context.getSharedPreferences("bizpay", Context.MODE_PRIVATE)
        .edit()
        .putString("records", array.toString())
        .apply()
}

private fun xmlEscape(value: String): String {
    return value.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

private fun createExcel(
    uri: Uri,
    context: Context,
    records: List<Transaction>
) {
    val headers = listOf("Type", "Channel", "Amount", "Description", "Date")
    val rows = mutableListOf<List<String>>()
    rows.add(headers)
    records.forEach {
        rows.add(
            listOf(
                it.type,
                it.channel,
                it.amount.toString(),
                it.note,
                it.date
            )
        )
    }

    fun columnName(number: Int): String {
        var n = number
        var result = ""
        while (n > 0) {
            val r = (n - 1) % 26
            result = ('A' + r) + result
            n = (n - 1) / 26
        }
        return result
    }

    val sheet = StringBuilder()
    sheet.append(
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
    )
    sheet.append(
        """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>"""
    )

    rows.forEachIndexed { rowIndex, row ->
        val rowNumber = rowIndex + 1
        sheet.append("""<row r="$rowNumber">""")
        row.forEachIndexed { colIndex, value ->
            val cell = "${columnName(colIndex + 1)}$rowNumber"
            if (rowIndex > 0 && colIndex == 2) {
                val number = value.toDoubleOrNull() ?: 0.0
                sheet.append(
                    """<c r="$cell"><v>$number</v></c>"""
                )
            } else {
                sheet.append(
                    """<c r="$cell" t="inlineStr"><is><t>${xmlEscape(value)}</t></is></c>"""
                )
            }
        }
        sheet.append("</row>")
    }

    sheet.append("</sheetData></worksheet>")

    context.contentResolver.openOutputStream(uri)?.use { output ->
        ZipOutputStream(output).use { zip ->

            fun addFile(name: String, content: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            addFile(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                </Types>"""
            )

            addFile(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>"""
            )

            addFile(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                <sheets><sheet name="Transactions" sheetId="1" r:id="rId1"/></sheets>
                </workbook>"""
            )

            addFile(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                </Relationships>"""
            )

            addFile("xl/worksheets/sheet1.xml", sheet.toString())
        }
    }
}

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

    val records = remember {
        mutableStateListOf<Transaction>().apply {
            addAll(loadTransactions(context))
        }
    }

    var type by remember { mutableStateOf("IN") }
    var channel by remember { mutableStateOf(channels[0]) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var showChannelMenu by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    var reportPeriod by remember { mutableStateOf("Monthly") }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }
    var filterChannel by remember { mutableStateOf("ALL") }

    var editing by remember { mutableStateOf<Transaction?>(null) }
    var deleting by remember { mutableStateOf<Transaction?>(null) }

    val excelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            try {
                createExcel(uri, context, records.toList())
                message = "Excel exported successfully"
            } catch (e: Exception) {
                message = "Excel export failed: ${e.message}"
            }
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val array = JSONArray()
                records.forEach {
                    array.put(
                        JSONObject().apply {
                            put("id", it.id)
                            put("type", it.type)
                            put("channel", it.channel)
                            put("amount", it.amount)
                            put("note", it.note)
                            put("date", it.date)
                        }
                    )
                }
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(array.toString(2).toByteArray(Charsets.UTF_8))
                }
                message = "Backup completed"
            } catch (e: Exception) {
                message = "Backup failed: ${e.message}"
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val text = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() } ?: "[]"
                val array = JSONArray(text)
                val restored = mutableListOf<Transaction>()

                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    restored.add(
                        Transaction(
                            o.getLong("id"),
                            o.getString("type"),
                            o.getString("channel"),
                            o.getDouble("amount"),
                            o.optString("note", ""),
                            o.getString("date")
                        )
                    )
                }

                records.clear()
                records.addAll(restored)
                saveTransactions(context, records)
                message = "Backup restored"
            } catch (e: Exception) {
                message = "Restore failed: ${e.message}"
            }
        }
    }

    val totalIn = records.filter { it.type == "IN" }.sumOf { it.amount }
    val totalOut = records.filter { it.type == "OUT" }.sumOf { it.amount }

    val filteredRecords = records.filter { record ->
        val dateOnly = record.date.take(10)
        val dateMatches =
            (startDate.isBlank() || dateOnly >= startDate) &&
            (endDate.isBlank() || dateOnly <= endDate)
        val channelMatches =
            filterChannel == "ALL" || record.channel == filterChannel
        dateMatches && channelMatches
    }

    fun reportMatches(record: Transaction): Boolean {
        return try {
            val parser = SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss",
                Locale.getDefault()
            )
            val date = parser.parse(record.date) ?: return false
            val now = Calendar.getInstance()
            val item = Calendar.getInstance().apply { time = date }

            when (reportPeriod) {
                "Daily" ->
                    item.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                    item.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)

                "Weekly" ->
                    item.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                    item.get(Calendar.WEEK_OF_YEAR) == now.get(Calendar.WEEK_OF_YEAR)

                "Monthly" ->
                    item.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                    item.get(Calendar.MONTH) == now.get(Calendar.MONTH)

                else ->
                    item.get(Calendar.YEAR) == now.get(Calendar.YEAR)
            }
        } catch (_: Exception) {
            false
        }
    }

    val reportRecords = records.filter { reportMatches(it) }
    val reportIn = reportRecords.filter { it.type == "IN" }.sumOf { it.amount }
    val reportOut = reportRecords.filter { it.type == "OUT" }.sumOf { it.amount }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            "BizPay Manager",
            style = MaterialTheme.typography.headlineMedium
        )
        Text("Offline Payment Management")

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

        Spacer(Modifier.height(20.dp))
        Text("ADD TRANSACTION", style = MaterialTheme.typography.titleLarge)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { type = "IN"; note = "" },
                modifier = Modifier.weight(1f)
            ) { Text("IN") }

            Button(
                onClick = { type = "OUT"; note = "" },
                modifier = Modifier.weight(1f)
            ) { Text("OUT") }
        }

        Box {
            OutlinedButton(
                onClick = { showChannelMenu = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Channel: $channel")
            }

            DropdownMenu(
                expanded = showChannelMenu,
                onDismissRequest = { showChannelMenu = false }
            ) {
                channels.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item) },
                        onClick = {
                            channel = item
                            showChannelMenu = false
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
            value = note,
            onValueChange = { note = it },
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
                    message = "Enter a valid amount"
                } else if (type == "OUT" && note.isBlank()) {
                    message = "Please enter outgoing purpose"
                } else {
                    val date = SimpleDateFormat(
                        "yyyy-MM-dd HH:mm:ss",
                        Locale.getDefault()
                    ).format(Date())

                    records.add(
                        0,
                        Transaction(
                            System.currentTimeMillis(),
                            type,
                            channel,
                            value,
                            note.trim(),
                            date
                        )
                    )
                    saveTransactions(context, records)
                    amount = ""
                    note = ""
                    message = "Transaction saved"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("SAVE TRANSACTION")
        }

        Spacer(Modifier.height(20.dp))
        Text("FINANCIAL REPORT", style = MaterialTheme.typography.titleLarge)

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Daily", "Weekly", "Monthly", "Yearly").forEach { period ->
                OutlinedButton(
                    onClick = { reportPeriod = period },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(2.dp)
                ) {
                    Text(period, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("$reportPeriod Report")
                Text("Income: RM %.2f".format(reportIn))
                Text("Outgoing: RM %.2f".format(reportOut))
                Text("Net Inflow: RM %.2f".format(reportIn - reportOut))
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("DATE AND CHANNEL FILTER", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = startDate,
            onValueChange = { startDate = it },
            label = { Text("Start date (YYYY-MM-DD)") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = endDate,
            onValueChange = { endDate = it },
            label = { Text("End date (YYYY-MM-DD)") },
            modifier = Modifier.fillMaxWidth()
        )

        var showFilterMenu by remember { mutableStateOf(false) }

        Box {
            OutlinedButton(
                onClick = { showFilterMenu = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Filter channel: $filterChannel")
            }

            DropdownMenu(
                expanded = showFilterMenu,
                onDismissRequest = { showFilterMenu = false }
            ) {
                (listOf("ALL") + channels).forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item) },
                        onClick = {
                            filterChannel = item
                            showFilterMenu = false
                        }
                    )
                }
            }
        }

        OutlinedButton(
            onClick = {
                startDate = ""
                endDate = ""
                filterChannel = "ALL"
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("CLEAR FILTER")
        }

        Spacer(Modifier.height(16.dp))
        Text("TRANSACTION HISTORY", style = MaterialTheme.typography.titleLarge)
        Text("Showing ${filteredRecords.size} records")

        filteredRecords.forEach { record ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "${record.type} - ${record.channel}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text("RM %.2f".format(record.amount))
                    Text(record.date)
                    if (record.note.isNotBlank()) {
                        Text("Note / Purpose: ${record.note}")
                    }

                    Row {
                        TextButton(onClick = { editing = record }) {
                            Text("EDIT")
                        }
                        TextButton(onClick = { deleting = record }) {
                            Text("DELETE")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("DATA MANAGEMENT", style = MaterialTheme.typography.titleLarge)

        Button(
            onClick = { excelLauncher.launch("BizPay_Transactions.xlsx") },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("EXPORT EXCEL (.XLSX)")
        }

        OutlinedButton(
            onClick = { backupLauncher.launch("BizPay_Backup.json") },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("BACKUP DATA")
        }

        OutlinedButton(
            onClick = {
                restoreLauncher.launch(arrayOf("application/json", "text/*"))
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("RESTORE BACKUP")
        }

        if (message.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(message, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(30.dp))
    }

    editing?.let { old ->
        var editType by remember(old.id) { mutableStateOf(old.type) }
        var editChannel by remember(old.id) { mutableStateOf(old.channel) }
        var editAmount by remember(old.id) { mutableStateOf(old.amount.toString()) }
        var editNote by remember(old.id) { mutableStateOf(old.note) }
        var editDate by remember(old.id) { mutableStateOf(old.date) }
        var editMenu by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit Transaction") },
            text = {
                Column {
                    Row {
                        TextButton(onClick = { editType = "IN" }) {
                            Text("IN")
                        }
                        TextButton(onClick = { editType = "OUT" }) {
                            Text("OUT")
                        }
                    }

                    Box {
                        OutlinedButton(
                            onClick = { editMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(editChannel)
                        }
                        DropdownMenu(
                            expanded = editMenu,
                            onDismissRequest = { editMenu = false }
                        ) {
                            channels.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text(item) },
                                    onClick = {
                                        editChannel = item
                                        editMenu = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = editAmount,
                        onValueChange = { editAmount = it },
                        label = { Text("Amount") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal
                        )
                    )

                    OutlinedTextField(
                        value = editNote,
                        onValueChange = { editNote = it },
                        label = { Text("Note / Purpose") }
                    )

                    OutlinedTextField(
                        value = editDate,
                        onValueChange = { editDate = it },
                        label = { Text("Date (YYYY-MM-DD HH:mm:ss)") }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val value = editAmount.toDoubleOrNull()
                        if (value == null || value <= 0) {
                            message = "Invalid amount"
                        } else if (editType == "OUT" && editNote.isBlank()) {
                            message = "Outgoing purpose is required"
                        } else {
                            val index = records.indexOfFirst { it.id == old.id }
                            if (index >= 0) {
                                records[index] = old.copy(
                                    type = editType,
                                    channel = editChannel,
                                    amount = value,
                                    note = editNote.trim(),
                                    date = editDate.trim()
                                )
                                saveTransactions(context, records)
                                message = "Transaction updated"
                            }
                            editing = null
                        }
                    }
                ) {
                    Text("SAVE")
                }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) {
                    Text("CANCEL")
                }
            }
        )
    }

    deleting?.let { record ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Confirm deletion") },
            text = {
                Text("Delete this ${record.type} record of RM %.2f?".format(record.amount))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        records.removeAll { it.id == record.id }
                        saveTransactions(context, records)
                        deleting = null
                        message = "Record deleted"
                    }
                ) {
                    Text("DELETE")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text("CANCEL")
                }
            }
        )
    }
}
