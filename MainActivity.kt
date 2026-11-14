package com.bizpay.manager

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val channels = listOf("TOUCH & GO", "BIGPAY", "MAYBANK", "TANTHAI", "TRIP")

data class MoneyRecord(
    val id: String = "",
    val type: String = "IN",
    val channel: String = "TOUCH & GO",
    val amountCents: Long = 0,
    val date: String = "",
    val purpose: String = "",
    val createdBy: String = "",
    val createdAt: Long = 0
) {
    val amountText: String get() = "RM %.2f".format(Locale.US, amountCents / 100.0)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BizPayApp() }
    }
}

@Composable
fun BizPayApp() {
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var records by remember { mutableStateOf(emptyList<MoneyRecord>()) }
    var kind by remember { mutableStateOf("IN") }
    var channel by remember { mutableStateOf(channels.first()) }
    var amount by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())) }
    var purpose by remember { mutableStateOf("") }
    var channelMenu by remember { mutableStateOf(false) }
    var kindMenu by remember { mutableStateOf(false) }

    DisposableEffect(user?.uid) {
        var registration: ListenerRegistration? = null
        if (user != null) {
            registration = db.collection("transactions")
                .whereEqualTo("deleted", false)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        message = "同步失败：${error.localizedMessage}"
                    } else {
                        records = snapshot?.documents?.mapNotNull { doc ->
                            val cents = doc.getLong("amountCents") ?: return@mapNotNull null
                            MoneyRecord(
                                id = doc.id,
                                type = doc.getString("type") ?: "IN",
                                channel = doc.getString("channel") ?: "",
                                amountCents = cents,
                                date = doc.getString("date") ?: "",
                                purpose = doc.getString("purpose") ?: "",
                                createdBy = doc.getString("createdBy") ?: "",
                                createdAt = doc.getLong("createdAt") ?: 0L
                            )
                        }?.sortedByDescending { it.createdAt } ?: emptyList()
                    }
                }
        }
        onDispose { registration?.remove() }
    }

    val incoming = records.filter { it.type == "IN" }.sumOf { it.amountCents }
    val outgoing = records.filter { it.type == "OUT" }.sumOf { it.amountCents }
    val net = incoming - outgoing
    val context = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val csv = buildString {
                    appendLine("Date,Type,Channel,Amount_RM,Purpose,CreatedBy")
                    records.forEach { r ->
                        val safePurpose = r.purpose.replace("\"", "\"\"")
                        appendLine("${r.date},${r.type},${r.channel},${"%.2f".format(Locale.US, r.amountCents / 100.0)},\"$safePurpose\",${r.createdBy}")
                    }
                }
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv) }
                message = "报表已导出。可使用 Excel 打开 CSV 文件。"
            } catch (e: Exception) {
                message = "导出失败：${e.localizedMessage}"
            }
        }
    }

    MaterialTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (user == null) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("BizPay Manager", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("生意收款与出款管理", color = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.height(24.dp))
                    OutlinedTextField(email, { email = it }, label = { Text("账号 Email") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(password, { password = it }, label = { Text("密码") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            auth.signInWithEmailAndPassword(email.trim(), password)
                                .addOnSuccessListener { user = auth.currentUser; message = "" }
                                .addOnFailureListener { message = "登录失败：${it.localizedMessage}" }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("登录") }
                    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    Text("账号由老板/系统管理员预先建立；此版本不开放自行注册。", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Text("BizPay Manager", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(user?.email ?: "", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { auth.signOut(); user = null; records = emptyList() }) { Text("登出") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("净资金流入", style = MaterialTheme.typography.titleMedium)
                            Text("RM %.2f".format(Locale.US, net / 100.0), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("收款  RM %.2f".format(Locale.US, incoming / 100.0), color = MaterialTheme.colorScheme.primary)
                                Text("出款  RM %.2f".format(Locale.US, outgoing / 100.0), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("新增记录", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(expanded = kindMenu, onExpandedChange = { kindMenu = !kindMenu }) {
                        OutlinedTextField(kind, {}, readOnly = true, label = { Text("类型") }, modifier = Modifier.menuAnchor().fillMaxWidth())
                        ExposedDropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
                            listOf("IN", "OUT").forEach { option ->
                                DropdownMenuItem(text = { Text(if (option == "IN") "收款 IN" else "出款 OUT") }, onClick = { kind = option; kindMenu = false })
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ExposedDropdownMenuBox(expanded = channelMenu, onExpandedChange = { channelMenu = !channelMenu }) {
                        OutlinedTextField(channel, {}, readOnly = true, label = { Text("收款渠道 / 出款渠道") }, modifier = Modifier.menuAnchor().fillMaxWidth())
                        ExposedDropdownMenu(expanded = channelMenu, onDismissRequest = { channelMenu = false }) {
                            channels.forEach { option ->
                                DropdownMenuItem(text = { Text(option) }, onClick = { channel = option; channelMenu = false })
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(amount, { amount = it }, label = { Text("金额（RM）") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(date, { date = it }, label = { Text("日期（YYYY-MM-DD）") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        purpose, { purpose = it },
                        label = { Text(if (kind == "OUT") "出款用途（必填）" else "备注（可选）") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val parsed = amount.trim().toBigDecimalOrNull()
                            if (parsed == null || parsed <= java.math.BigDecimal.ZERO) {
                                message = "请输入正确的正数金额。"
                            } else if (!date.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) {
                                message = "日期格式请使用 YYYY-MM-DD。"
                            } else if (kind == "OUT" && purpose.isBlank()) {
                                message = "出款用途必须填写。"
                            } else {
                                val cents = try { parsed.movePointRight(2).longValueExact() } catch (_: Exception) { -1L }
                                if (cents <= 0) {
                                    message = "金额最多保留两位小数。"
                                } else {
                                    val data = hashMapOf(
                                        "type" to kind,
                                        "channel" to channel,
                                        "amountCents" to cents,
                                        "date" to date,
                                        "purpose" to purpose.trim(),
                                        "createdBy" to (user?.uid ?: ""),
                                        "createdAt" to System.currentTimeMillis(),
                                        "deleted" to false
                                    )
                                    db.collection("transactions").add(data)
                                        .addOnSuccessListener {
                                            amount = ""; purpose = ""; message = "记录已新增并同步。"
                                        }
                                        .addOnFailureListener { message = "保存失败：${it.localizedMessage}" }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (kind == "IN") "保存收款" else "保存出款") }

                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { exportLauncher.launch("BizPay_Report.csv") }, modifier = Modifier.fillMaxWidth()) {
                        Text("导出 Excel 兼容报表（CSV）")
                    }
                    if (message.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(message, color = MaterialTheme.colorScheme.secondary)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("最近记录", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    records.take(100).forEach { record ->
                        ListItem(
                            headlineContent = { Text("${record.channel} · ${if (record.type == "IN") "收款" else "出款"}") },
                            supportingContent = { Text("${record.date}  ${record.purpose}") },
                            trailingContent = {
                                Text(
                                    "${if (record.type == "IN") "+" else "−"}${record.amountText}",
                                    color = if (record.type == "IN") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
