package com.bugsee.kmp.sample.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.bugsee.kmp.Bugsee
import com.bugsee.kmp.compose.bugseeTag
import com.bugsee.kmp.protect.BugseeProtect

/**
 * The usual controls for the view hierarchy capture, named with [bugseeTag]. Capture it with the
 * button below or with a report, and open the report's view tree: the tags name their nodes, and
 * the subtrees of the password field, the card number (in BugseeProtect) and the CVC (sensitive
 * autofill content type) are `secure`, without their tags. On iOS the screen is in the hierarchy because App
 * tags its root; the dialog is a composition of its own and has a tag of its own.
 */
@Composable
fun ViewHierarchyScreen(onBackClick: () -> Unit) {
    var showDialog by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("user@example.com") }
    var password by remember { mutableStateOf("secret") }
    var card by remember { mutableStateOf("4111 1111 1111 1111") }
    var cvc by remember { mutableStateOf("123") }
    var checked by remember { mutableStateOf(true) }
    var switched by remember { mutableStateOf(false) }
    var slider by remember { mutableStateOf(0.4f) }

    TestScreenScaffold(title = "View Hierarchy", onBackClick = onBackClick) {
        Button(onClick = { Bugsee.captureViewHierarchy() }) {
            Text("Capture view hierarchy")
        }
        Column(Modifier.bugseeTag("LoginForm"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email") },
                modifier = Modifier.fillMaxWidth().testTag("email")
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("password")
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked, onCheckedChange = { checked = it })
                Text("Remember me")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = switched, onCheckedChange = { switched = it })
                Text("Notifications")
            }
            // Secure in the view hierarchy, as the password field: inside BugseeProtect, and with a
            // sensitive autofill content type. Their tags and test tags are not sent.
            BugseeProtect {
                OutlinedTextField(
                    value = card,
                    onValueChange = { card = it },
                    label = { Text("Card number") },
                    modifier = Modifier.fillMaxWidth().testTag("card").bugseeTag("CardNumber")
                )
            }
            OutlinedTextField(
                value = cvc,
                onValueChange = { cvc = it },
                label = { Text("CVC") },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentType = ContentType.CreditCardSecurityCode }
                    .testTag("cvc")
            )
            Slider(value = slider, onValueChange = { slider = it })
            Button(onClick = { showDialog = true }, modifier = Modifier.bugseeTag("OpenDialogButton")) {
                Text("Open dialog")
            }
        }
        // No semantics, no tag: only its measure policy can name it.
        Box(Modifier.size(120.dp, 32.dp).background(Color(0xFF3366CC)))
        LazyRow(Modifier.height(56.dp).bugseeTag("Chips"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(10) { i -> AssistChip(onClick = {}, label = { Text("Chip $i") }) }
        }
        LazyColumn(Modifier.fillMaxWidth().height(120.dp)) {
            items(20) { i -> Text("Row $i", modifier = Modifier.height(24.dp)) }
        }
        CircularProgressIndicator()
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = { TextButton(onClick = { showDialog = false }) { Text("OK") } },
            title = { Text("Dialog") },
            text = { Text("Dialog body") },
            modifier = Modifier.bugseeTag("SpikeDialog")
        )
    }
}
