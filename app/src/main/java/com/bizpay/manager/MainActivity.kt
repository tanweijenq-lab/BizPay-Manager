
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.bizpay.manager

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Navy = Color(0xFF142D4E)
private val Blue = Color(0xFF2463C7)
private val Green = Color(0xFF079669)
private val Red = Color(0xFFE5484D)
private val Bg = Color(0xFFF4F7FC)

private val channels = listOf(
    "TOUCH & GO",
    "BIGPAY",
    "MAYBANK",
    "TANTHAI",
    "TRIP",
    "RHB",
    "OTHERS"
)

data class Tx(
    val id: Long,
    val type: String,
    val channel: String,
    val date: String,
    val amount: Double,
    val note: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BizPayApp(this, BuildConfig.IS_VIEWER)
        }
    }
}

private fun money(value: Double): String =
    "RM " + String.format(Locale.US, "%,.2f", value)

private fun today(): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

private fun loadData(context: Context): List<Tx> {
    return try {
        val raw = context.getSharedPreferences(
            "bizpay", Context.MODE_PRIVATE
        ).getString("records", "[]") ?: "[]"

        val array = JSONArray(raw)

        (0 until array.length()).map {
            val item = array.getJSONObject(it)
            Tx(
                item.getLong("id"),
                item.getString("type"),
                item.getString("channel"),
                item.getString("date"),
                item.getDouble("amount"),
                item.optString("note", "")
            )
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveData(context: Context, records: List<Tx>) {
    val array = JSONArray()

    records.forEach {
        array.put(JSONObject().apply {
            put("id", it.id)
            put("type", it.type)
            put("channel", it.channel)
            put("date", it.date)
            put("amount", it.amount)
            put("note", it.note)
        })
    }

    context.getSharedPreferences(
        "bizpay", Context.MODE_PRIVATE
    ).edit().putString("records", array.toString()).apply()
}

@Composable
fun BizPayApp(context: Context, isViewer: Boolean) {
    var records by remember {
        mutableStateOf(loadData(context))
    }

    var tab by remember { mutableIntStateOf(0) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Tx?>(null) }
    var deleting by remember { mutableStateOf<Tx?>(null) }

    var period by remember { mutableStateOf("Monthly") }
    var channel by remember { mutableStateOf("ALL") }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }

    fun update(list: List<Tx>) {
        if (isViewer) return
        records = list.sortedByDescending { it.date }
        saveData(context, records)
    }

    val income = records.filter {
        it.type == "IN"
    }.sumOf { it.amount }

    val outgoing = records.filter {
        it.type == "OUT"
    }.sumOf { it.amount }

    val net = income - outgoing

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Navy,
            secondary = Blue,
            background = Bg,
            surface = Color.White
        )
    ) {
        Scaffold(
            containerColor = Bg,

            floatingActionButton = {
                if (!isViewer && (tab == 0 || tab == 1)) {
                    FloatingActionButton(
                        onClick = {
                            editing = null
                            showForm = true
                        },
                        containerColor = Blue,
                        contentColor = Color.White
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add")
                    }
                }
            },

            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    val names = listOf(
                        "Home", "Transactions", "Reports", "Settings"
                    )

                    val icons = listOf(
                        Icons.Default.Home,
                        Icons.Default.ReceiptLong,
                        Icons.Default.BarChart,
                        Icons.Default.Settings
                    )

                    names.forEachIndexed { index, name ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = {
                                Icon(icons[index], contentDescription = name)
                            },
                            label = {
                                Text(name, fontSize = 10.sp)
                            }
                        )
                    }
                }
            }
        ) { padding ->

            Column(
                Modifier.fillMaxSize().padding(padding)
            ) {
                Header(isViewer)

                when (tab) {
                    0 -> HomeScreen(
                        records,
                        income,
                        outgoing,
                        net
                    ) {
                        tab = 1
                    }

                    1 -> TransactionsScreen(
                        records = records,
                        channel = channel,
                        start = startDate,
                        end = endDate,
                        isViewer = isViewer,
                        onChannel = { channel = it },
                        onStart = { startDate = it },
                        onEnd = { endDate = it },
                        onEdit = {
                            if (!isViewer) {
                                editing = it
                                showForm = true
                            }
                        },
                        onDelete = {
                            if (!isViewer) deleting = it
                        }
                    )

                    2 -> ReportsScreen(
                        records,
                        period
                    ) {
                        period = it
                    }

                    3 -> SettingsScreen(isViewer)
                }
            }
        }

        if (showForm && !isViewer) {
            TransactionDialog(
                initial = editing,
                onDismiss = { showForm = false },
                onSave = { tx ->
                    val list = if (editing == null) {
                        records + tx
                    } else {
                        records.map {
                            if (it.id == tx.id) tx else it
                        }
                    }

                    update(list)
                    showForm = false
                }
            )
        }

        deleting?.let { tx ->
            if (!isViewer) {
                AlertDialog(
                    onDismissRequest = { deleting = null },
                    title = { Text("Delete transaction?") },
                    text = {
                        Text("Are you sure you want to delete this record?")
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                update(records.filterNot {
                                    it.id == tx.id
                                })
                                deleting = null
                            }
                        ) {
                            Text("Delete", color = Red)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            deleting = null
                        }) {
                            Text("Cancel")
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun Header(isViewer: Boolean) {
    Row(
        Modifier.fillMaxWidth()
            .background(Navy)
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.AccountBalanceWallet,
            null,
            tint = Color.White,
            modifier = Modifier.size(38.dp)
        )

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                if (isViewer) "BizPay Viewer" else "BizPay Manager",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )

            Text(
                if (isViewer) "View Only Mode"
                else "Payment Management",
                color = Color(0xFFD5E2F4),
                fontSize = 12.sp
            )
        }

        Icon(
            if (isViewer) Icons.Default.Visibility
            else Icons.Default.Shield,
            null,
            tint = Color.White
        )
    }
}

@Composable
private fun HomeScreen(
    records: List<Tx>,
    income: Double,
    outgoing: Double,
    net: Double,
    viewAll: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryCard(
                    "Total Income",
                    income,
                    Green,
                    Modifier.weight(1f)
                )

                SummaryCard(
                    "Total Outgoing",
                    outgoing,
                    Red,
                    Modifier.weight(1f)
                )
            }
        }

        item {
            SummaryCard(
                "Net Inflow",
                net,
                Blue,
                Modifier.fillMaxWidth()
            )
        }

        item {
            ChartCard(records, "Monthly Overview")
        }

        item {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Recent Transactions",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Navy,
                    modifier = Modifier.weight(1f)
                )

                TextButton(onClick = viewAll) {
                    Text("View All")
                }
            }
        }

        if (records.isEmpty()) {
            item {
                EmptyState("No transactions available")
            }
        } else {
            items(records.take(6), key = { it.id }) {
                TransactionRow(it, {}, {}, true)
            }
        }
    }
}

@Composable
private fun SummaryCard(
    title: String,
    amount: Double,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(15.dp)) {
            Text(
                title,
                color = Color.DarkGray,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(8.dp))

            Text(
                money(amount),
                color = color,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ChartCard(
    records: List<Tx>,
    title: String
) {
    val month = SimpleDateFormat(
        "yyyy-MM", Locale.US
    ).format(Date())

    val selected = records.filter {
        it.date.startsWith(month)
    }

    val ins = selected.filter {
        it.type == "IN"
    }.sumOf { it.amount }

    val outs = selected.filter {
        it.type == "OUT"
    }.sumOf { it.amount }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                title,
                fontSize = 18.sp,
                color = Navy,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(Blue, "Income")
                Spacer(Modifier.width(18.dp))
                LegendDot(Red, "Outgoing")
            }

            Spacer(Modifier.height(12.dp))

            Canvas(
                Modifier.fillMaxWidth().height(130.dp)
            ) {
                val max = maxOf(ins, outs, 1.0).toFloat()
                val base = size.height - 8.dp.toPx()
                val barWidth = size.width / 5f

                val incomeHeight =
                    (ins.toFloat() / max) *
                        (size.height - 20.dp.toPx())

                val outHeight =
                    (outs.toFloat() / max) *
                        (size.height - 20.dp.toPx())

                drawRect(
                    Blue,
                    androidx.compose.ui.geometry.Offset(
                        barWidth, base - incomeHeight
                    ),
                    androidx.compose.ui.geometry.Size(
                        barWidth, incomeHeight
                    )
                )

                drawRect(
                    Red,
                    androidx.compose.ui.geometry.Offset(
                        barWidth * 2.2f, base - outHeight
                    ),
                    androidx.compose.ui.geometry.Size(
                        barWidth, outHeight
                    )
                )
            }

            Text(
                "Income: ${money(ins)}     Outgoing: ${money(outs)}",
                color = Color.Gray,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(9.dp)
                .background(color, RoundedCornerShape(50))
        )

        Spacer(Modifier.width(5.dp))

        Text(
            text,
            fontSize = 12.sp,
            color = Color.DarkGray
        )
    }
}

@Composable
private fun TransactionsScreen(
    records: List<Tx>,
    channel: String,
    start: String,
    end: String,
    isViewer: Boolean,
    onChannel: (String) -> Unit,
    onStart: (String) -> Unit,
    onEnd: (String) -> Unit,
    onEdit: (Tx) -> Unit,
    onDelete: (Tx) -> Unit
) {
    val filtered = records.filter {
        (channel == "ALL" || it.channel == channel) &&
            (start.isBlank() || it.date.take(10) >= start) &&
            (end.isBlank() || it.date.take(10) <= end)
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "Transactions",
                color = Navy,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            OutlinedTextField(
                value = start,
                onValueChange = onStart,
                label = { Text("Start date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        item {
            OutlinedTextField(
                value = end,
                onValueChange = onEnd,
                label = { Text("End date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        item {
            var expanded by remember {
                mutableStateOf(false)
            }

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                OutlinedTextField(
                    value = channel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Payment channel") },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded)
                    },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )

                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = {
                        expanded = false
                    }
                ) {
                    (listOf("ALL") + channels).forEach {
                        DropdownMenuItem(
                            text = { Text(it) },
                            onClick = {
                                onChannel(it)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }

        item {
            Text(
                "${filtered.size} transactions",
                color = Color.Gray,
                fontSize = 13.sp
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyState("No matching transactions")
            }
        } else {
            items(filtered, key = { it.id }) {
                TransactionRow(
                    it,
                    { onEdit(it) },
                    { onDelete(it) },
                    isViewer
                )
            }
        }
    }
}

@Composable
private fun TransactionRow(
    tx: Tx,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    readOnly: Boolean
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (tx.type == "IN") Icons.Default.ArrowDownward
                else Icons.Default.ArrowUpward,
                null,
                tint = if (tx.type == "IN") Green else Red,
                modifier = Modifier.size(28.dp)
            )

            Spacer(Modifier.width(10.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    tx.channel,
                    color = Navy,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    tx.note.ifBlank { tx.type },
                    color = Color.Gray,
                    fontSize = 12.sp
                )

                Text(
                    tx.date,
                    color = Color.Gray,
                    fontSize = 11.sp
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    (if (tx.type == "IN") "+ " else "- ") +
                        money(tx.amount),
                    color = if (tx.type == "IN") Green else Red,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )

                if (!readOnly) {
                    Row {
                        IconButton(onClick = onEdit) {
                            Icon(
                                Icons.Default.Edit,
                                "Edit",
                                tint = Blue
                            )
                        }

                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Default.Delete,
                                "Delete",
                                tint = Red
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransactionDialog(
    initial: Tx?,
    onDismiss: () -> Unit,
    onSave: (Tx) -> Unit
) {
    var type by remember(initial?.id) {
        mutableStateOf(initial?.type ?: "IN")
    }

    var channel by remember(initial?.id) {
        mutableStateOf(initial?.channel ?: channels.first())
    }

    var date by remember(initial?.id) {
        mutableStateOf(initial?.date ?: today())
    }

    var amount by remember(initial?.id) {
        mutableStateOf(initial?.amount?.toString() ?: "")
    }

    var note by remember(initial?.id) {
        mutableStateOf(initial?.note ?: "")
    }

    var error by remember {
        mutableStateOf("")
    }

    AlertDialog(
        onDismissRequest = onDismiss,

        title = {
            Text(
                if (initial == null) "New Transaction"
                else "Edit Transaction"
            )
        },

        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = type == "IN",
                        onClick = { type = "IN" },
                        label = { Text("IN") }
                    )

                    FilterChip(
                        selected = type == "OUT",
                        onClick = { type = "OUT" },
                        label = { Text("OUT") }
                    )
                }

                var expanded by remember {
                    mutableStateOf(false)
                }

                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = it }
                ) {
                    OutlinedTextField(
                        value = channel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Channel") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded)
                        },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )

                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = {
                            expanded = false
                        }
                    ) {
                        channels.forEach {
                            DropdownMenuItem(
                                text = { Text(it) },
                                onClick = {
                                    channel = it
                                    expanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Date (YYYY-MM-DD HH:mm)") },
                    modifier = Modifier.fillMaxWidth()
                )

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
                        Text(
                            if (type == "IN") "Note (optional)"
                            else "Purpose (required)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (error.isNotBlank()) {
                    Text(
                        error,
                        color = Red,
                        fontSize = 12.sp
                    )
                }
            }
        },

        confirmButton = {
            TextButton(
                onClick = {
                    val value = amount.toDoubleOrNull()

                    when {
                        value == null || value <= 0 ->
                            error = "Enter a valid amount"

                        date.length < 10 ->
                            error = "Enter a valid date"

                        type == "OUT" && note.isBlank() ->
                            error = "Purpose is required"

                        else -> onSave(
                            Tx(
                                initial?.id ?: System.currentTimeMillis(),
                                type,
                                channel,
                                date,
                                value,
                                note.trim()
                            )
                        )
                    }
                }
            ) {
                Text("Save")
            }
        },

        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ReportsScreen(
    records: List<Tx>,
    period: String,
    onPeriod: (String) -> Unit
) {
    val now = Calendar.getInstance()

    val year = now.get(Calendar.YEAR)
    val month = now.get(Calendar.MONTH)
    val day = now.get(Calendar.DAY_OF_MONTH)

    val selected = records.filter { tx ->
        try {
            val date = SimpleDateFormat(
                "yyyy-MM-dd HH:mm",
                Locale.US
            ).parse(tx.date) ?: return@filter false

            val item = Calendar.getInstance().apply {
                time = date
            }

            when (period) {
                "Daily" ->
                    item.get(Calendar.YEAR) == year &&
                        item.get(Calendar.DAY_OF_YEAR) ==
                        now.get(Calendar.DAY_OF_YEAR)

                "Weekly" -> {
                    val start = now.clone() as Calendar
                    start.set(Calendar.DAY_OF_WEEK, start.firstDayOfWeek)
                    start.set(Calendar.HOUR_OF_DAY, 0)
                    start.set(Calendar.MINUTE, 0)
                    start.set(Calendar.SECOND, 0)
                    start.set(Calendar.MILLISECOND, 0)

                    val end = start.clone() as Calendar
                    end.add(Calendar.DAY_OF_YEAR, 7)

                    date >= start.time && date < end.time
                }

                "Yearly" ->
                    item.get(Calendar.YEAR) == year

                else ->
                    item.get(Calendar.YEAR) == year &&
                        item.get(Calendar.MONTH) == month
            }
        } catch (_: Exception) {
            false
        }
    }

    val ins = selected.filter {
        it.type == "IN"
    }.sumOf { it.amount }

    val outs = selected.filter {
        it.type == "OUT"
    }.sumOf { it.amount }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                "Reports",
                color = Navy,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    "Daily", "Weekly", "Monthly", "Yearly"
                ).forEach {
                    FilterChip(
                        selected = period == it,
                        onClick = { onPeriod(it) },
                        label = { Text(it, fontSize = 11.sp) }
                    )
                }
            }
        }

        item {
            SummaryCard(
                "Total Income",
                ins,
                Green,
                Modifier.fillMaxWidth()
            )
        }

        item {
            SummaryCard(
                "Total Outgoing",
                outs,
                Red,
                Modifier.fillMaxWidth()
            )
        }

        item {
            SummaryCard(
                "Net Inflow",
                ins - outs,
                Blue,
                Modifier.fillMaxWidth()
            )
        }

        item {
            ChartCard(selected, "$period Overview")
        }

        item {
            Text(
                "Transactions: ${selected.size}",
                color = Navy,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SettingsScreen(isViewer: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Settings",
            color = Navy,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color.White
            )
        ) {
            Column(Modifier.padding(18.dp)) {
                Text(
                    if (isViewer) "BizPay Viewer"
                    else "BizPay Manager",
                    color = Navy,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    if (isViewer) "View-only edition"
                    else "Main management edition",
                    color = Color.Gray
                )
            }
        }

        if (isViewer) {
            Text(
                "Viewer mode: editing and deleting are disabled.",
                color = Blue
            )

            Text(
                "Account pairing and cloud sync will be added in the next stage.",
                color = Color.Gray
            )
        } else {
            Text(
                "You can add, edit and delete transactions.",
                color = Color.Gray
            )

            Text(
                "Cloud connection will be configured in the next stage.",
                color = Color.Gray
            )
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(
        Modifier.fillMaxWidth().padding(30.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.Gray)
    }
}
