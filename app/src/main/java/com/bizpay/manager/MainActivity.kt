package com.bizpay.manager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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
    var totalIn by remember { mutableStateOf(0.0) }
    var totalOut by remember { mutableStateOf(0.0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "BizPay Manager",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text("Total Income: RM %.2f".format(totalIn))
        Text("Total Outgoing: RM %.2f".format(totalOut))

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            "Net Inflow: RM %.2f".format(totalIn - totalOut),
            style = MaterialTheme.typography.titleLarge
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(onClick = { totalIn += 100.0 }) {
            Text("Test Income +RM100")
        }

        Button(onClick = { totalOut += 50.0 }) {
            Text("Test Outgoing -RM50")
        }
    }
}
