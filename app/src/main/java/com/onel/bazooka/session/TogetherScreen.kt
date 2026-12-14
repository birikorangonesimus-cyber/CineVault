package com.onel.bazooka.session

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.onel.bazooka.bazooka
import com.onel.bazooka.library.formatDuration
import com.onel.bazooka.settings.HapticEvent
import com.onel.bazooka.ui.Avatar
import com.onel.bazooka.ui.AvatarStack
import com.onel.bazooka.ui.RadarSweep
import com.onel.bazooka.ui.bounceClick
import com.onel.bazooka.ui.entrance

/**
 * [onPlayRoom] is called whenever the room starts a movie for this phone, either because
 * someone in the room picked one or because this phone did.
 */
@Composable
fun TogetherScreen(onPlayRoom: (Uri, String) -> Unit) {
    val context = LocalContext.current
    val app = context.bazooka
    val session = app.session
    val view = LocalView.current

    val role by session.role.collectAsState()
    val status by session.status.collectAsState()
    val participants by session.participants.collectAsState()
    val library by session.library.collectAsState()
    val nowPlaying by session.nowPlaying.collectAsState()
    val playTarget by session.playTarget.collectAsState()
    val sharing by session.sharing.collectAsState()
    val rooms by session.rooms.collectAsState()
    val joinInfo by session.joinInfo.collectAsState()
    val hostAddress by session.hostAddress.collectAsState()

    // Android 13+ asks before showing the "room is open" notification the background service needs
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Making or joining a direct link needs "nearby devices" (Android 13+) or location (older) before it will start
    var afterWifiPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val wifiPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        afterWifiPermission?.invoke()
        afterWifiPermission = null
    }
    fun withWifiPermission(action: () -> Unit) {
        val needed = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES
        else Manifest.permission.ACCESS_FINE_LOCATION
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(context, needed) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) action() else { afterWifiPermission = action; wifiPermission.launch(arrayOf(needed)) }
    }

    var manualOpen by remember { mutableStateOf(false) }
    var manualAddress by remember { mutableStateOf("") }

    // Look for rooms nearby while we're not in one
    DisposableEffect(role) {
        if (role == Role.NONE) session.startDiscovery()
        onDispose { session.stopDiscovery() }
    }

    // Whenever the room starts a movie for us (we picked it, or a friend did), open the player
    LaunchedEffect(Unit) {
        session.startEvents.collect { onPlayRoom(it.uri, it.title) }
    }

    // Inside a room, make sure our own movie list is shared
    LaunchedEffect(role) {
        if (role != Role.NONE) session.refreshCatalog()
    }

    fun joinFromQr(payload: String) {
        val uri = payload.toUri()
        val host = uri.getQueryParameter("h")
        if (uri.scheme == "bazooka" && host != null) {
            val port = uri.getQueryParameter("p")?.toIntOrNull() ?: SessionManager.PORT
            val ssid = uri.getQueryParameter("s")
            val pass = uri.getQueryParameter("w")
            // a code with a network name means the host made a direct link: join that first
            if (ssid != null && pass != null) withWifiPermission { session.joinDirect(ssid, pass, host, port) }
            else session.join(host, port)
        }
    }

    fun scanQr() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { it.rawValue?.let(::joinFromQr) }
            .addOnFailureListener { /* cancelled, or Google's scanner isn't available: manual join still works */ }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("Together", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp))
                Text(
                    "Watch the same movie in sync with friends nearby. Everyone's movies are in one list. No internet needed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when (role) {
            // =============== not in a room ===============
            Role.NONE -> {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Start a room", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Friends scan your code or pick your room from a list. Once inside, everyone can watch movies from anyone's phone.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(onClick = {
                                app.haptics.perform(view, HapticEvent.PARTY_JOIN)
                                if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                session.startRoom()
                            }) { Text("Start room") }
                            if (session.directSupported) {
                                OutlinedButton(onClick = {
                                    app.haptics.perform(view, HapticEvent.PARTY_JOIN)
                                    if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    withWifiPermission { session.startDirectRoom() }
                                }) { Text("Start without Wi-Fi (direct link)") }
                                Text(
                                    "Like Xender: no router or internet needed. Friends scan your code and connect straight to your phone.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Join a room", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = ::scanQr) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("  Scan code")
                        }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        RadarSweep(blips = rooms.size, size = 140.dp)
                        Text(
                            if (rooms.isEmpty()) "Looking for rooms on this Wi-Fi…" else "Tap a room to join",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                itemsIndexed(rooms, key = { _, r -> r.name }) { index, room ->
                    Row(
                        Modifier.fillMaxWidth()
                            .entrance(index)
                            .bounceClick {
                                app.haptics.perform(view, HapticEvent.TAP)
                                session.join(room.host, room.port)
                            }
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(room.name, style = MaterialTheme.typography.bodyLarge)
                            Text(room.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item {
                    Column {
                        TextButton(onClick = { manualOpen = !manualOpen }) {
                            Text(if (manualOpen) "Hide" else "Can't see the room? Type the host's address")
                        }
                        if (manualOpen) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    manualAddress, { manualAddress = it }, label = { Text("Host address") },
                                    supportingText = { Text("Shown on the host's screen, like 192.168.0.5") },
                                    singleLine = true, modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { session.join(manualAddress.trim()) },
                                    enabled = manualAddress.isNotBlank()
                                ) { Text("Join") }
                            }
                        }
                    }
                }
                if (status.isNotBlank()) item {
                    Text(status, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 16.dp))
                }
            }

            // =============== inside a room (host or guest) ===============
            else -> {
                if (role == Role.HOST) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Your room is open", style = MaterialTheme.typography.titleMedium)
                                joinInfo?.let { info ->
                                    Box(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(10.dp)) {
                                        Image(remember(info) { qrBitmap(info) }, contentDescription = "Join code", modifier = Modifier.size(200.dp))
                                    }
                                }
                                Text("Friends can scan this, or pick your room from the list.", style = MaterialTheme.typography.bodySmall)
                                hostAddress?.let {
                                    Text(
                                        "Backup address: $it", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (status.startsWith("Couldn't")) Text(status, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                } else {
                    item {
                        Text(
                            status.ifBlank { "Connecting…" },
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                item {
                    NowPlayingCard(nowPlaying) {
                        playTarget?.let { onPlayRoom(it.uri, it.title) }
                    }
                }

                item {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Share my movies with this room", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (sharing) "Friends can watch movies stored on this phone." else "Nobody can pick movies from this phone.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = sharing, onCheckedChange = { session.setSharing(it) })
                    }
                }

                item {
                    Text("Movies in this room", style = MaterialTheme.typography.titleMedium)
                }

                if (library.all { it.items.isEmpty() }) {
                    item {
                        Text(
                            "No shared movies yet. Phones that share their movies will show up here.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                library.filter { it.items.isNotEmpty() }.forEach { owner ->
                    item(key = "owner-${owner.ownerId}") {
                        Text(
                            if (owner.isMe) "On this phone" else "On ${owner.ownerName}'s phone",
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    itemsIndexed(owner.items, key = { _, m -> "${owner.ownerId}:${m.id}" }) { index, movie ->
                        Row(
                            Modifier.fillMaxWidth()
                                .entrance(index)
                                .bounceClick {
                                    app.haptics.perform(view, HapticEvent.TAP)
                                    session.playMovie(owner.ownerId, movie)
                                }
                                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(movie.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                                Text(
                                    formatDuration(movie.durationMs),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item { ParticipantsCard(participants) }
                item {
                    if (role == Role.HOST) {
                        Button(
                            onClick = { session.leave() },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                        ) { Text("End room") }
                    } else {
                        OutlinedButton(
                            onClick = { session.leave() },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                        ) { Text("Leave room") }
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingCard(nowPlaying: NowPlaying?, onJoin: () -> Unit) {
    val glow = androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), MaterialTheme.colorScheme.surface)
    )
    Card(colors = CardDefaults.cardColors(containerColor = Color.Transparent), modifier = Modifier.fillMaxWidth().background(glow, MaterialTheme.shapes.medium)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (nowPlaying != null) "NOW PLAYING" else "Now playing", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            if (nowPlaying != null) {
                Text(nowPlaying.title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "from ${nowPlaying.ownerName}'s phone · started by ${nowPlaying.presenterName}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onJoin, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Join the movie") }
            } else {
                Text(
                    "Nothing yet. Pick a movie below and everyone follows.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ParticipantsCard(participants: List<Participant>) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("In the room (${participants.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            AvatarStack(participants.map { it.name }, size = 44.dp)
            Spacer(Modifier.height(4.dp))
            participants.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Avatar(p.name, size = 32.dp)
                    Text(
                        p.name + (if (p.isMe) " (you)" else "") + (if (p.isHost) " · host" else ""),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}
