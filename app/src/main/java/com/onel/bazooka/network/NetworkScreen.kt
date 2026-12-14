package com.onel.bazooka.network

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.onel.bazooka.bazooka
import com.onel.bazooka.settings.HapticEvent
import com.onel.bazooka.ui.SlashLoader
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(onPlay: (Uri, String) -> Unit) {
    val context = LocalContext.current
    val app = context.bazooka
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val prefs = remember { app.getSharedPreferences("bazooka_network", 0) }

    val devices = remember { mutableStateListOf<String>() }
    var scanning by remember { mutableStateOf(false) }

    var stack by remember { mutableStateOf<List<String>>(emptyList()) }   // folders opened, last = current
    var entries by remember { mutableStateOf<List<NetEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    var loginFor by remember { mutableStateOf<String?>(null) }            // device that asked for a login
    var user by remember { mutableStateOf(prefs.getString("user", "") ?: "") }
    var password by remember { mutableStateOf("") }

    var showManual by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf(prefs.getString("address", "") ?: "") }

    fun scan() {
        scope.launch {
            devices.clear(); scanning = true
            scanForShares(context).collect { if (it !in devices) devices.add(it) }
            scanning = false
        }
    }
    LaunchedEffect(Unit) { scan() }

    /** Try the device as a guest first; only ask for a login when it refuses. */
    fun connect(url: String, withLogin: Boolean) {
        scope.launch {
            loading = true; message = null
            if (withLogin) {
                SmbAuth.user = user.trim(); SmbAuth.password = password
                prefs.edit().putString("user", user.trim()).apply()
            } else {
                SmbAuth.user = ""; SmbAuth.password = ""
            }
            val list = listFolder(app.libVLC, url).getOrNull()
            if (!list.isNullOrEmpty()) {
                entries = list; stack = listOf(url); loginFor = null
                if (url.startsWith("smb://") && url.count { it == '/' } > 3) prefs.edit().putString("address", url).apply()
            } else {
                loginFor = url
                if (withLogin) message = "That didn't work. Check the username and password, and that file sharing is on for that computer."
            }
            loading = false
        }
    }

    fun openFolder(url: String) {
        scope.launch {
            loading = true
            listFolder(app.libVLC, url)
                .onSuccess { entries = it; stack = stack + url }
                .onFailure { message = "Couldn't open that folder." }
            loading = false
        }
    }

    fun goBack() {
        if (stack.size > 1) {
            val parent = stack[stack.size - 2]
            scope.launch {
                loading = true
                listFolder(app.libVLC, parent).onSuccess { entries = it; stack = stack.dropLast(1) }
                loading = false
            }
        } else {
            stack = emptyList(); entries = emptyList()
        }
    }

    // pull down: look for computers again, or reload the folder you're in
    PullToRefreshBox(
        isRefreshing = scanning || loading,
        onRefresh = {
            if (stack.isEmpty()) { if (!scanning) scan() }
            else scope.launch {
                loading = true
                listFolder(app.libVLC, stack.last()).onSuccess { entries = it }
                loading = false
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (stack.isNotEmpty()) {
            // ---------- browsing a share ----------
            item {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = ::goBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(
                        Uri.decode(stack.last().trimEnd('/').substringAfterLast('/')).ifBlank { "Computer" },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            if (entries.isEmpty() && !loading) item { Text("No folders or videos here.", Modifier.padding(16.dp)) }
            items(entries, key = { it.url }) { entry ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        app.haptics.perform(view, HapticEvent.TAP)
                        if (entry.isFolder) openFolder(entry.url)
                        else onPlay(SmbAuth.authed(entry.url).toUri(), entry.name.substringBeforeLast('.'))
                    }.padding(vertical = 14.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        if (entry.isFolder) Icons.Filled.Folder else Icons.Filled.PlayCircle,
                        contentDescription = null, tint = MaterialTheme.colorScheme.primary
                    )
                    Text(entry.name, style = MaterialTheme.typography.bodyLarge)
                }
            }
        } else {
            // ---------- finding computers ----------
            item {
                Column {
                    Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Network", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { if (!scanning) scan() }) { Icon(Icons.Filled.Refresh, "Scan again") }
                    }
                    Text(
                        "CineVault looks for computers and drives sharing files on your Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                if (scanning || loading) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                        SlashLoader(fontSize = 22.sp)
                    }
                }
            }

            if (loginFor != null) {
                item {
                    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Login needed", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "Enter the username and password you use to sign in to ${SmbAuth.stripped(loginFor!!).removePrefix("smb://").trimEnd('/')}.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            password, { password = it }, label = { Text("Password") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = { connect(loginFor!!, withLogin = true) }, enabled = !loading) { Text("Sign in") }
                    }
                }
            }

            message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) } }

            if (devices.isNotEmpty()) {
                item { Text("Found on your Wi-Fi", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp)) }
            }
            items(devices, key = { it }) { ip ->
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !loading) {
                        app.haptics.perform(view, HapticEvent.TAP)
                        connect("smb://$ip/", withLogin = false)
                    }.padding(vertical = 14.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.Filled.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Computer or drive", style = MaterialTheme.typography.bodyLarge)
                        Text(ip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (!scanning && devices.isEmpty()) {
                item {
                    Text(
                        "Nothing found yet. Make sure your phone and the computer are on the same Wi-Fi and that file sharing is turned on, then tap refresh.",
                        modifier = Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            item {
                TextButton(onClick = { showManual = !showManual }) {
                    Text(if (showManual) "Hide manual setup" else "Can't see it? Enter the address yourself")
                }
            }
            if (showManual) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 24.dp)) {
                        OutlinedTextField(
                            address, { address = it }, label = { Text("Address") },
                            supportingText = { Text("Example: smb://192.168.0.10/movies") },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        Button(onClick = { connect(address.trim(), withLogin = false) }, enabled = !loading && address.isNotBlank()) {
                            Text("Connect")
                        }
                    }
                }
            }
        }
    }
    }
}
