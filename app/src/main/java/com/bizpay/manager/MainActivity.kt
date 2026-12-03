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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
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
    "TOUCH & GO", "BIGPAY", "MAYBANK", "TANTHAI",
    "TRIP", "RHB", "OTHERS"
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
        setContent { BizPayApp(this, BuildConfig.IS_VIEWER) }
    }
}

private fun money(value: Double): String =
    "RM " + String.format(Locale.US, "%,.2f", value)

private fun today(): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

private fun loadData(context: Context): List<Tx> = try {
    val raw = context.getSharedPreferences("bizpay", Context.MODE_PRIVATE)
        .getString("records", "[]") ?: "[]"
    val array = JSONArray(raw)
    (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        Tx(
            item.getLong("id"),
            item.getString("type"),
            item.getString("channel"),
            item.getString("date"),
            item.getDouble("amount"),
            item.optString("note", "")
        )
    }.sortedByDescending { it.date }
} catch (_: Exception) {
    emptyList()
}

private fun saveData(context: Context, records: List<Tx>) {
    val array = JSONArray()
    records.forEach { tx ->
        array.put(JSONObject().apply {
            put("id", tx.id)
            put("type", tx.type)
            put("channel", tx.channel)
            put("date", tx.date)
            put("amount", tx.amount)
            put("note", tx.note)
        })
    }
    context.getSharedPreferences("bizpay", Context.MODE_PRIVATE)
        .edit().putString("records", array.toString()).apply()
}

private fun txFromDocument(
    id: String,
    data: Map<String, Any>
): Tx? {
    val txId = (data["id"] as? Number)?.toLong() ?: id.toLongOrNull() ?: return null
    val amount = (data["amount"] as? Number)?.toDouble() ?: return null
    return Tx(
        txId,
        data["type"] as? String ?: "IN",
        data["channel"] as? String ?: "OTHERS",
        data["date"] as? String ?: "",
        amount,
        data["note"] as? String ?: ""
    )
}

private fun txToMap(tx: Tx): Map<String, Any> = mapOf(
    "id" to tx.id,
    "type" to tx.type,
    "channel" to tx.channel,
    "date" to tx.date,
    "amount" to tx.amount,
    "note" to tx.note
)

@Composable
fun BizPayApp(context: Context, isViewer: Boolean) {
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }

    var records by remember { mutableStateOf(loadData(context)) }
    var uid by remember { mutableStateOf(auth.currentUser?.uid.orEmpty()) }
    var familyCode by remember {
        mutableStateOf(
            context.getSharedPreferences("bizpay", Context.MODE_PRIVATE)
                .getString("familyCode", "") ?: ""
        )
    }
    var syncStatus by remember { mutableStateOf("Connecting to Firebase…") }
    var tab by remember { mutableIntStateOf(0) }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Tx?>(null) }
    var deleting by remember { mutableStateOf<Tx?>(null) }

    var period by remember { mutableStateOf("Monthly") }
    var channel by remember { mutableStateOf("ALL") }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val current = auth.currentUser
        if (current != null) {
            uid = current.uid
            syncStatus = "Signed in"
        } else {
            auth.signInAnonymously()
                .addOnSuccessListener {
                    uid = it.user?.uid.orEmpty()
                    syncStatus = "Connected"
                }
                .addOnFailureListener {
                    syncStatus = "Login failed: ${it.localizedMessage ?: "Please check internet"}"
                }
        }
    }

    DisposableEffect(uid, familyCode) {
        var registration: ListenerRegistration? = null
        if (uid.isNotBlank() && familyCode.isNotBlank()) {
            registration = db.collection("families")
                .document(familyCode)
                .collection("transactions")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        syncStatus = "Sync error: ${error.localizedMessage ?: "Permission denied"}"
                    } else if (snapshot != null) {
                        val cloudRecords = snapshot.documents.mapNotNull {
                            txFromDocument(it.id, it.data ?: emptyMap())
                        }.sortedByDescending { it.date }
                        records = cloudRecords
                        saveData(context, cloudRecords)
                        syncStatus = if (snapshot.metadata.isFromCache) {
                            "Offline · showing saved data"
                        } else {
                            "Synced"
                        }
                    }
                }
        }
        onDispose { registration?.remove() }
    }

    fun persistPairing(code: String) {
        context.getSharedPreferences("bizpay", Context.MODE_PRIVATE)
            .edit().putString("familyCode", code).apply()
        familyCode = code
    }

    // Manager：建立新配对码
    fun createFamily() {
        if (isViewer) return
        if (uid.isBlank()) {
            syncStatus = "Please wait for Firebase login"
            return
        }

        syncStatus = "Creating pairing code…"

        fun attempt(number: Int) {
            val code = (100000 + SecureRandom().nextInt(900000)).toString()
            val ref = db.collection("families").document(code)

            ref.set(
                mapOf(
                    "ownerUid" to uid,
                    "viewerUid" to null,
                    "active" to true
                )
            ).addOnSuccessListener {
                val batch = db.batch()
                records.forEach { tx ->
                    batch.set(
                        ref.collection("transactions").document(tx.id.toString()),
                        txToMap(tx)
                    )
                }

                batch.commit()
                    .addOnSuccessListener {
                        persistPairing(code)
                        syncStatus = "Pairing code created"
                    }
                    .addOnFailureListener {
                        syncStatus = "Upload failed: ${it.localizedMessage}"
                    }
            }.addOnFailureListener { error ->
                if (number < 5) {
                    attempt(number + 1)
                } else {
                    syncStatus = "Create failed: ${error.localizedMessage}"
                }
            }
        }

        attempt(1)
    }

    // Viewer：连接 Manager
    fun joinFamily(codeInput: String) {
        if (!isViewer) return

        val code = codeInput.trim()
        if (uid.isBlank()) {
            syncStatus = "Please wait for Firebase login"
            return
        }
        if (!code.matches(Regex("\\d{6}"))) {
            syncStatus = "Please enter the 6-digit code"
            return
        }
        if (code == familyCode) {
            syncStatus = "Already connected to this Manager"
            return
        }

        syncStatus = "Connecting…"

        db.collection("families").document(code)
            .update("viewerUid", uid)
            .addOnSuccessListener {
                persistPairing(code)
                syncStatus = "Connected to Manager"
            }
            .addOnFailureListener {
                syncStatus = "Connection failed. Check the code or whether another Viewer is paired."
            }
    }

    // Viewer：断开当前 Manager
    fun disconnectViewer() {
        if (!isViewer || familyCode.isBlank()) return

        val oldCode = familyCode
        syncStatus = "Disconnecting…"

        db.collection("families").document(oldCode)
            .update("viewerUid", null)
            .addOnSuccessListener {
                persistPairing("")
                syncStatus = "Disconnected. Your saved records remain on this phone."
            }
            .addOnFailureListener {
                syncStatus = "Disconnect failed: ${it.localizedMessage}"
            }
    }

    // Manager：释放 Viewer
    fun releaseViewer() {
        if (isViewer || familyCode.isBlank()) return

        syncStatus = "Releasing Viewer…"

        db.collection("families").document(familyCode)
            .update("viewerUid", null)
            .addOnSuccessListener {
                syncStatus = "Viewer released"
            }
            .addOnFailureListener {
                syncStatus = "Release failed: ${it.localizedMessage}"
            }
    }

    // Manager：更换配对码，复制交易记录后停用旧码
    fun resetPairingCode() {
        if (isViewer) return

        if (familyCode.isBlank()) {
            createFamily()
            return
        }

        if (uid.isBlank()) {
            syncStatus = "Please wait for Firebase login"
            return
        }

        val oldCode = familyCode
        val oldRef = db.collection("families").document(oldCode)

        syncStatus = "Creating a new pairing code…"

        fun attempt(number: Int) {
            val newCode =
                (100000 + SecureRandom().nextInt(900000)).toString()
            val newRef = db.collection("families").document(newCode)

            newRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "viewerUid" to null,
                    "active" to true
                )
            ).addOnSuccessListener {
                val batch = db.batch()

                records.forEach { tx ->
                    batch.set(
                        newRef.collection("transactions")
                            .document(tx.id.toString()),
                        txToMap(tx)
                    )
                }

                batch.commit()
                    .addOnSuccessListener {
                        oldRef.update(
                            mapOf(
                                "viewerUid" to null,
                                "active" to false
                            )
                        ).addOnSuccessListener {
                            persistPairing(newCode)
                            syncStatus = "Pairing code reset. All records were preserved."
                        }.addOnFailureListener {
                            // 新码已建立且记录已复制，仍切换到新码
                            persistPairing(newCode)
                            syncStatus = "New code created, but old code could not be disabled. Please check Rules."
                        }
                    }
                    .addOnFailureListener {
                        syncStatus = "Copy failed. Old pairing code remains unchanged."
                    }
            }.addOnFailureListener { error ->
                if (number < 5) {
                    attempt(number + 1)
                } else {
                    syncStatus = "Reset failed: ${error.localizedMessage}"
                }
            }
        }

        attempt(1)
    }

    fun update(list: List<Tx>) {
        if (isViewer) return
        val oldRecords = records
        val newRecords = list.sortedByDescending { it.date }
        records = newRecords
        saveData(context, newRecords)

        if (familyCode.isNotBlank() && uid.isNotBlank()) {
            val collection = db.collection("families").document(familyCode)
                .collection("transactions")
            val batch = db.batch()
            val newIds = newRecords.map { it.id }.toSet()
            oldRecords.filter { it.id !in newIds }.forEach {
                batch.delete(collection.document(it.id.toString()))
            }
            newRecords.forEach {
                batch.set(collection.document(it.id.toString()), txToMap(it))
            }
            batch.commit()
                .addOnSuccessListener { syncStatus = "Synced" }
                .addOnFailureListener {
                    syncStatus = "Saved on this phone; cloud sync will retry when online"
                }
        } else {
            syncStatus = "Saved on this phone · create a pairing code to sync"
        }
    }

    val income = records.filter { it.type == "IN" }.sumOf { it.amount }
    val outgoing = records.filter { it.type == "OUT" }.sumOf { it.amount }
    val net = income - outgoing

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Navy, secondary = Blue, background = Bg, surface = Color.White
        )
    ) {
        Scaffold(
            containerColor = Bg,
            floatingActionButton = {
                if (!isViewer && (tab == 0 || tab == 1)) {
                    FloatingActionButton(
                        onClick = { editing = null; showForm = true },
                        containerColor = Blue,
                        contentColor = Color.White
                    ) { Icon(Icons.Default.Add, contentDescription = "Add") }
                }
            },
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    val names = listOf("Home", "Transactions", "Reports", "Settings")
                    val icons = listOf(
                        Icons.Default.Home, Icons.Default.ReceiptLong,
                        Icons.Default.BarChart, Icons.Default.Settings
                    )
                    names.forEachIndexed { index, name ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index },
                            icon = { Icon(icons[index], contentDescription = name) },
                            label = { Text(name, fontSize = 10.sp) }
                        )
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Header(isViewer, syncStatus)
                when (tab) {
                    0 -> HomeScreen(records, income, outgoing, net) { tab = 1 }
                    1 -> TransactionsScreen(
                        records, channel, startDate, endDate, isViewer,
                        { channel = it }, { startDate = it }, { endDate = it },
                        { if (!isViewer) { editing = it; showForm = true } },
                        { if (!isViewer) deleting = it }
                    )
                    2 -> ReportsScreen(records, period) { period = it }
                                        3 -> SettingsScreen(
                        isViewer = isViewer,
                        familyCode = familyCode,
                        syncStatus = syncStatus,
                        onCreateCode = { createFamily() },
                        onJoin = { joinFamily(it) },
                        onDisconnect = { disconnectViewer() },
                        onReleaseViewer = { releaseViewer() },
                        onResetCode = { resetPairingCode() }
                    )
                    
                }
            }
        }

        if (showForm && !isViewer) {
            TransactionDialog(
                initial = editing,
                onDismiss = { showForm = false },
                onSave = { tx ->
                    val list = if (editing == null) records + tx
                    else records.map { if (it.id == tx.id) tx else it }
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
                    text = { Text("Are you sure you want to delete this record?") },
                    confirmButton = {
                        TextButton(onClick = {
                            update(records.filterNot { it.id == tx.id })
                            deleting = null
                        }) { Text("Delete", color = Red) }
                    },
                    dismissButton = {
                        TextButton(onClick = { deleting = null }) { Text("Cancel") }
                    }
                )
            }
        }
    }
}

@Composable
private fun Header(isViewer: Boolean, status: String) {
    Row(
        Modifier.fillMaxWidth().background(Navy)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.AccountBalanceWallet, null, tint = Color.White, modifier = Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (isViewer) "BizPay Viewer" else "BizPay Manager",
                color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(if (isViewer) "View Only Mode" else "Payment Management",
                color = Color(0xFFD5E2F4), fontSize = 12.sp)
            Text(status, color = Color(0xFFB9D8FF), fontSize = 10.sp, maxLines = 1)
        }
        Icon(if (isViewer) Icons.Default.Visibility else Icons.Default.Shield,
            null, tint = Color.White)
    }
}

@Composable
private fun HomeScreen(
    records: List<Tx>, income: Double, outgoing: Double, net: Double, viewAll: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryCard("Total Income", income, Green, Modifier.weight(1f))
                SummaryCard("Total Outgoing", outgoing, Red, Modifier.weight(1f))
            }
        }
        item { SummaryCard("Net Inflow", net, Blue, Modifier.fillMaxWidth()) }
        item { ChartCard(records, "Monthly Overview") }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent Transactions", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    color = Navy, modifier = Modifier.weight(1f))
                TextButton(onClick = viewAll) { Text("View All") }
            }
        }
        if (records.isEmpty()) item { EmptyState("No transactions available") }
        else items(records.take(6), key = { it.id }) { TransactionRow(it, {}, {}, true) }
    }
}

@Composable
private fun SummaryCard(title: String, amount: Double, color: Color, modifier: Modifier = Modifier) {
    Card(modifier = modifier, shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp)) {
        Column(Modifier.padding(15.dp)) {
            Text(title, color = Color.DarkGray, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text(money(amount), color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ChartCard(records: List<Tx>, title: String) {
    val month = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
    val selected = records.filter { it.date.startsWith(month) }
    val ins = selected.filter { it.type == "IN" }.sumOf { it.amount }
    val outs = selected.filter { it.type == "OUT" }.sumOf { it.amount }
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontSize = 18.sp, color = Navy, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(Blue, "Income")
                Spacer(Modifier.width(18.dp))
                LegendDot(Red, "Outgoing")
            }
            Spacer(Modifier.height(12.dp))
            Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                val max = maxOf(ins, outs, 1.0).toFloat()
                val base = size.height - 8.dp.toPx()
                val barWidth = size.width / 5f
                val maxHeight = size.height - 20.dp.toPx()
                val h1 = (ins.toFloat() / max) * maxHeight
                val h2 = (outs.toFloat() / max) * maxHeight
                drawRect(Blue, androidx.compose.ui.geometry.Offset(barWidth, base - h1),
                    androidx.compose.ui.geometry.Size(barWidth, h1))
                drawRect(Red, androidx.compose.ui.geometry.Offset(barWidth * 2.2f, base - h2),
                    androidx.compose.ui.geometry.Size(barWidth, h2))
            }
            Text("Income: ${money(ins)}     Outgoing: ${money(outs)}", color = Color.Gray, fontSize = 12.sp)
        }
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).background(color, RoundedCornerShape(50)))
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 12.sp, color = Color.DarkGray)
    }
}

@Composable
private fun TransactionsScreen(
    records: List<Tx>, channel: String, start: String, end: String, isViewer: Boolean,
    onChannel: (String) -> Unit, onStart: (String) -> Unit, onEnd: (String) -> Unit,
    onEdit: (Tx) -> Unit, onDelete: (Tx) -> Unit
) {
    val filtered = records.filter {
        (channel == "ALL" || it.channel == channel) &&
            (start.isBlank() || it.date.take(10) >= start) &&
            (end.isBlank() || it.date.take(10) <= end)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Transactions", color = Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        item {
            OutlinedTextField(start, onStart, label = { Text("Start date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        item {
            OutlinedTextField(end, onEnd, label = { Text("End date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true)
        }
        item {
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded, { expanded = it }) {
                OutlinedTextField(channel, {}, readOnly = true, label = { Text("Payment channel") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth())
                ExposedDropdownMenu(expanded, { expanded = false }) {
                    (listOf("ALL") + channels).forEach {
                        DropdownMenuItem(text = { Text(it) }, onClick = { onChannel(it); expanded = false })
                    }
                }
            }
        }
        item { Text("${filtered.size} transactions", color = Color.Gray, fontSize = 13.sp) }
        if (filtered.isEmpty()) item { EmptyState("No matching transactions") }
        else items(filtered, key = { it.id }) {
            TransactionRow(it, { onEdit(it) }, { onDelete(it) }, isViewer)
        }
    }
}

@Composable
private fun TransactionRow(tx: Tx, onEdit: () -> Unit, onDelete: () -> Unit, readOnly: Boolean) {
    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (tx.type == "IN") Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                null, tint = if (tx.type == "IN") Green else Red, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(tx.channel, color = Navy, fontWeight = FontWeight.Bold)
                Text(tx.note.ifBlank { tx.type }, color = Color.Gray, fontSize = 12.sp)
                Text(tx.date, color = Color.Gray, fontSize = 11.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text((if (tx.type == "IN") "+ " else "- ") + money(tx.amount),
                    color = if (tx.type == "IN") Green else Red, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                if (!readOnly) Row {
                    IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "Edit", tint = Blue) }
                    IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Delete", tint = Red) }
                }
            }
        }
    }
}

@Composable
private fun TransactionDialog(initial: Tx?, onDismiss: () -> Unit, onSave: (Tx) -> Unit) {
    var type by remember(initial?.id) { mutableStateOf(initial?.type ?: "IN") }
    var channel by remember(initial?.id) { mutableStateOf(initial?.channel ?: channels.first()) }
    var date by remember(initial?.id) { mutableStateOf(initial?.date ?: today()) }
    var amount by remember(initial?.id) { mutableStateOf(initial?.amount?.toString() ?: "") }
    var note by remember(initial?.id) { mutableStateOf(initial?.note ?: "") }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Transaction" else "Edit Transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(type == "IN", { type = "IN" }, label = { Text("IN") })
                    FilterChip(type == "OUT", { type = "OUT" }, label = { Text("OUT") })
                }
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded, { expanded = it }) {
                    OutlinedTextField(channel, {}, readOnly = true, label = { Text("Channel") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded, { expanded = false }) {
                        channels.forEach { DropdownMenuItem(text = { Text(it) },
                            onClick = { channel = it; expanded = false }) }
                    }
                }
                OutlinedTextField(date, { date = it }, label = { Text("Date (YYYY-MM-DD HH:mm)") },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount (RM)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it },
                    label = { Text(if (type == "IN") "Note (optional)" else "Purpose (required)") },
                    modifier = Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = Red, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val value = amount.toDoubleOrNull()
                when {
                    value == null || value <= 0 -> error = "Enter a valid amount"
                    date.length < 10 -> error = "Enter a valid date"
                    type == "OUT" && note.isBlank() -> error = "Purpose is required"
                    else -> onSave(Tx(initial?.id ?: System.currentTimeMillis(),
                        type, channel, date, value, note.trim()))
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ReportsScreen(records: List<Tx>, period: String, onPeriod: (String) -> Unit) {
    val now = Calendar.getInstance()
    val year = now.get(Calendar.YEAR)
    val month = now.get(Calendar.MONTH)
    val selected = records.filter { tx ->
        try {
            val parsed = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(tx.date)
                ?: return@filter false
            val item = Calendar.getInstance().apply { time = parsed }
            when (period) {
                "Daily" -> item.get(Calendar.YEAR) == year &&
                    item.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
                "Weekly" -> {
                    val start = (now.clone() as Calendar).apply {
                        set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
                        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                    }
                    val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 7) }
                    parsed >= start.time && parsed < end.time
                }
                "Yearly" -> item.get(Calendar.YEAR) == year
                else -> item.get(Calendar.YEAR) == year && item.get(Calendar.MONTH) == month
            }
        } catch (_: Exception) { false }
    }
    val ins = selected.filter { it.type == "IN" }.sumOf { it.amount }
    val outs = selected.filter { it.type == "OUT" }.sumOf { it.amount }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Reports", color = Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Daily", "Weekly", "Monthly", "Yearly").forEach {
                    FilterChip(period == it, { onPeriod(it) }, label = { Text(it, fontSize = 11.sp) })
                }
            }
        }
        item { SummaryCard("Total Income", ins, Green, Modifier.fillMaxWidth()) }
        item { SummaryCard("Total Outgoing", outs, Red, Modifier.fillMaxWidth()) }
        item { SummaryCard("Net Inflow", ins - outs, Blue, Modifier.fillMaxWidth()) }
        item { ChartCard(selected, "$period Overview") }
        item { Text("Transactions: ${selected.size}", color = Navy, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun SettingsScreen(
    isViewer: Boolean,
    familyCode: String,
    syncStatus: String,
    onCreateCode: () -> Unit,
    onJoin: (String) -> Unit,
    onDisconnect: () -> Unit,
    onReleaseViewer: () -> Unit,
    onResetCode: () -> Unit
) {
    var inputCode by remember { mutableStateOf("") }
    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var showReleaseConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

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
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (isViewer) "BizPay Viewer" else "BizPay Manager",
                    color = Navy,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    if (isViewer) "View-only edition"
                    else "Main management edition",
                    color = Color.Gray
                )
                Text(
                    "Sync status: $syncStatus",
                    color = Blue,
                    fontSize = 12.sp
                )
            }
        }

        if (isViewer) {
            Text(
                "Connect to your Manager",
                color = Navy,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = inputCode,
                onValueChange = {
                    inputCode = it.filter(Char::isDigit).take(6)
                },
                label = { Text("Enter 6-digit pairing code") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onJoin(inputCode) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Connect")
            }

            if (familyCode.isNotBlank()) {
                Text(
                    "Connected code: $familyCode",
                    color = Green,
                    fontWeight = FontWeight.Bold
                )

                OutlinedButton(
                    onClick = { showDisconnectConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Disconnect Manager", color = Red)
                }
            } else {
                Text(
                    "Not connected to any Manager",
                    color = Color.Gray
                )
            }

            Text(
                "Viewer can view records only. Editing and deleting are disabled.",
                color = Color.Gray,
                fontSize = 13.sp
            )
        } else {
            Text(
                "Connect your Viewer phone",
                color = Navy,
                fontWeight = FontWeight.Bold
            )

            if (familyCode.isBlank()) {
                Button(
                    onClick = onCreateCode,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create 6-digit Pairing Code")
                }
            } else {
                Text("Your pairing code", color = Color.Gray)

                Text(
                    familyCode,
                    color = Blue,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "Enter this code in BizPay Viewer on the other phone.",
                    color = Color.Gray,
                    fontSize = 13.sp
                )

                OutlinedButton(
                    onClick = { showReleaseConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Release Viewer")
                }

                Button(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reset Pairing Code")
                }
            }

            Text(
                "Manager can add, edit and delete transactions.",
                color = Color.Gray,
                fontSize = 13.sp
            )
        }
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text("Disconnect Manager?") },
            text = {
                Text("This Viewer will disconnect from the current Manager. Saved records on this phone will remain.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showDisconnectConfirm = false
                    onDisconnect()
                }) {
                    Text("Disconnect", color = Red)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDisconnectConfirm = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showReleaseConfirm) {
        AlertDialog(
            onDismissRequest = { showReleaseConfirm = false },
            title = { Text("Release Viewer?") },
            text = {
                Text("The current Viewer will be disconnected. The pairing code stays the same and can be used again.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showReleaseConfirm = false
                    onReleaseViewer()
                }) {
                    Text("Release", color = Red)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showReleaseConfirm = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Pairing Code?") },
            text = {
                Text("A new code will be created. Transactions will be copied to the new code, and the old code will be disabled.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    onResetCode()
                }) {
                    Text("Reset", color = Red)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                }) {
                    Text("Cancel")
                }
            }
        )
    }
}
@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color.Gray)
    }
}
