
package com.bizpay.manager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                BizPayLogin()
            }
        }
    }
}

@Composable
fun BizPayLogin() {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var role by remember { mutableStateOf("") }
    var loggedIn by remember { mutableStateOf(false) }

    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "BizPay Manager",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (!loggedIn) {
            Text("Please login to continue")

            Spacer(modifier = Modifier.height(24.dp))

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    loading = true
                    message = ""

                    auth.signInWithEmailAndPassword(
                        email.trim(),
                        password
                    ).addOnSuccessListener { result ->

                        val uid = result.user?.uid

                        if (uid == null) {
                            loading = false
                            message = "Login failed"
                        } else {
                            db.collection("users")
                                .document(uid)
                                .get()
                                .addOnSuccessListener { document ->

                                    loading = false

                                    if (
                                        document.exists() &&
                                        document.getBoolean("active") == true
                                    ) {
                                        role = document.getString("role") ?: ""

                                        if (role == "owner" || role == "staff") {
                                            loggedIn = true
                                        } else {
                                            message = "Invalid account role"
                                            auth.signOut()
                                        }
                                    } else {
                                        message = "Account inactive or not registered"
                                        auth.signOut()
                                    }
                                }
                                .addOnFailureListener { error ->
                                    loading = false
                                    message = error.message ?: "Database error"
                                    auth.signOut()
                                }
                        }
                    }.addOnFailureListener { error ->
                        loading = false
                        message = error.message ?: "Login failed"
                    }
                },
                enabled = !loading && email.isNotBlank() && password.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (loading) "Please wait..." else "LOGIN")
            }

            if (message.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(message, color = MaterialTheme.colorScheme.error)
            }
        } else {
            Text("Welcome to BizPay Manager")
            Spacer(modifier = Modifier.height(12.dp))
            Text("Account role: ${role.uppercase()}")
            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = {
                    auth.signOut()
                    loggedIn = false
                    password = ""
                    role = ""
                    message = ""
                }
            ) {
                Text("LOGOUT")
            }
        }
    }
}
