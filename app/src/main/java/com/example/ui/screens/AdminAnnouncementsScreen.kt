package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.announcement.AnnouncementManager
import com.example.data.notification.FcmPushGateway
import com.example.data.announcement.AnnouncementType
import com.example.data.announcement.AppAnnouncement
import com.example.ui.viewmodel.MuslimUiState
import kotlinx.coroutines.launch

@Composable
fun AdminAnnouncementsScreen(
    uiState: MuslimUiState,
    modifier: Modifier = Modifier
) {
    val announcements by AnnouncementManager.allAnnouncements.collectAsState()
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var publishNow by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var relayUrl by remember { mutableStateOf("") }
    var relaySaving by remember { mutableStateOf(false) }
    var relayStatus by remember { mutableStateOf<String?>(null) }
    val adminEmail = uiState.currentUser?.email.orEmpty()

    androidx.compose.runtime.LaunchedEffect(uiState.isAdmin) {
        if (uiState.isAdmin) {
            FcmPushGateway.loadRelayUrl().onSuccess { relayUrl = it.orEmpty() }
        }
    }

    if (!uiState.isAdmin || adminEmail.isBlank()) {
        Column(modifier = modifier.fillMaxSize().padding(24.dp)) {
            Text("Admin access required", style = MaterialTheme.typography.titleLarge)
            Text("Sign in with the authorized administrator account to publish announcements.")
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("App Announcements", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Publish a message that appears inside Muslim Ummah when users open the app.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Push notification setup", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Paste the deployed free Google Apps Script Web App URL. Leave blank to keep in-app announcements only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = relayUrl,
                        onValueChange = { relayUrl = it },
                        label = { Text("Apps Script Web App URL") },
                        placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            if (relaySaving) return@Button
                            relaySaving = true
                            relayStatus = null
                            scope.launch {
                                val result = FcmPushGateway.saveRelayUrl(relayUrl)
                                relaySaving = false
                                relayStatus = if (result.isSuccess) {
                                    if (relayUrl.isBlank()) "Push relay disabled." else "Push relay URL saved."
                                } else {
                                    "Could not save relay URL: ${result.exceptionOrNull()?.localizedMessage ?: "unknown error"}"
                                }
                            }
                        },
                        enabled = !relaySaving,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (relaySaving) CircularProgressIndicator()
                        else Text("Save push configuration")
                    }
                    relayStatus?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Announcement title") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Message for users") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Publish immediately", style = MaterialTheme.typography.titleSmall)
                            Text("Turn off to save the announcement as inactive.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = publishNow, onCheckedChange = { publishNow = it })
                    }
                    Button(
                        onClick = {
                            if (title.isBlank() || message.isBlank() || busy) return@Button
                            busy = true
                            status = null
                            scope.launch {
                                val announcement = AppAnnouncement(
                                    id = "announcement_${System.currentTimeMillis()}",
                                    title = title.trim(),
                                    message = message.trim(),
                                    type = AnnouncementType.GENERAL,
                                    isActive = publishNow,
                                    createdAtMillis = System.currentTimeMillis()
                                )
                                val result = AnnouncementManager.saveOrPublishAnnouncement(announcement, adminEmail)
                                if (result.isSuccess) {
                                    title = ""
                                    message = ""
                                    status = if (publishNow) {
                                        val pushResult = FcmPushGateway.sendAnnouncement(
                                            announcement.title,
                                            announcement.message,
                                            announcement.id
                                        )
                                        pushResult.fold(
                                            onSuccess = { sent -> "Announcement published in-app; FCM accepted the push for $sent registered device(s)." },
                                            onFailure = { error -> "Announcement published in-app; push not sent: ${error.localizedMessage ?: "relay not configured"}" }
                                        )
                                    } else {
                                        "Announcement saved as inactive."
                                    }
                                } else {
                                    status = "Could not publish: ${result.exceptionOrNull()?.localizedMessage ?: "permission or network error"}"
                                }
                                busy = false
                            }
                        },
                        enabled = !busy && title.isNotBlank() && message.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busy) CircularProgressIndicator()
                        else {
                            Icon(Icons.Default.Campaign, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Publish announcement")
                        }
                    }
                    status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    Text(
                        "When the free push relay is configured, publishing an active announcement also sends a push notification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Text("Published / saved messages", style = MaterialTheme.typography.titleLarge)
        }
        if (announcements.isEmpty()) {
            item { Text("No announcements found.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(announcements, key = { it.id }) { announcement ->
                Card {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(announcement.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(announcement.message, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (announcement.isActive) "Published" else "Inactive",
                                color = if (announcement.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val result = AnnouncementManager.deleteAnnouncement(announcement.id)
                                    status = if (result.isSuccess) "Announcement deleted." else "Delete failed."
                                }
                            }
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete announcement")
                        }
                    }
                }
            }
        }
    }
}
