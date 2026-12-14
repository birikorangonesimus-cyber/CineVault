package com.onel.bazooka.session

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.provider.MediaStore
import androidx.core.net.toUri
import com.onel.bazooka.library.loadLocalVideos
import com.onel.bazooka.settings.ProfileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.java_websocket.WebSocket
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.handshake.ServerHandshake
import org.java_websocket.server.WebSocketServer
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class Role { NONE, HOST, GUEST }

data class Room(val name: String, val host: String, val port: Int)

data class Participant(val id: String, val name: String, val isHost: Boolean, val isMe: Boolean)

/** One movie a phone is willing to share. [id] is its MediaStore id on that phone. */
data class CatalogItem(val id: Long, val title: String, val durationMs: Long)

/** Everything one phone shares with the room. */
data class OwnerLibrary(val ownerId: String, val ownerName: String, val isMe: Boolean, val items: List<CatalogItem>)

data class NowPlaying(val title: String, val lengthMs: Long, val ownerName: String, val presenterName: String)

/** What this phone should open to join the movie: its own file, or a stream from the owner's phone. */
data class PlayTarget(val uri: Uri, val title: String)

sealed interface SyncEvent {
    /** For viewers: where the presenter is right now (already corrected for network delay). */
    data class Apply(val posMs: Long, val playing: Boolean) : SyncEvent

    /** For the presenter's player: a viewer asked for this. */
    data class Command(val action: String, val posMs: Long) : SyncEvent
}

/**
 * Watch Together, both ways.
 *
 * Everybody in a room shares a list of the movies on their phone. Anyone can pick any movie
 * from the room's combined list:
 *   - the phone that OWNS the movie serves it over HTTP (see [StreamServer]) to everyone else,
 *   - the phone that PICKED it is the PRESENTER: its player is the room's clock,
 *   - everyone else VIEWS: they stream from the owner and follow the presenter.
 *
 * The room's host is just the hub that everyone's WebSocket connects to (it relays the
 * library, the presenter's clock and viewers' play/pause/seek requests). The host can be a
 * viewer, a presenter or an owner like anyone else.
 *
 * Messages are small JSON objects with a "t" type field. No internet is involved.
 */
class SessionManager(private val context: Context, private val profile: ProfileStore) {

    private val direct = DirectLink(context)
    private var keepDirect = false
    /** True if this phone can make a direct link (Android 10+). */
    val directSupported: Boolean get() = direct.supported

    companion object {
        const val PORT = 48765          // room control (WebSocket)
        const val STREAM_PORT = 48766   // movie bytes (HTTP, key required)
        const val SERVICE_TYPE = "_bazooka._tcp."
        private const val HOST_ID = "host"
        private const val MAX_CATALOG = 600
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The anonymous nickname from Settings, e.g. "Guest-4821". */
    private val deviceName: String get() = profile.nickname.value.ifBlank { "Guest" }

    // ---------------- what the UI watches ----------------
    private val _role = MutableStateFlow(Role.NONE)
    val role: StateFlow<Role> = _role.asStateFlow()

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _participants = MutableStateFlow<List<Participant>>(emptyList())
    val participants: StateFlow<List<Participant>> = _participants.asStateFlow()

    private val _library = MutableStateFlow<List<OwnerLibrary>>(emptyList())
    val library: StateFlow<List<OwnerLibrary>> = _library.asStateFlow()

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    /** What to open to join the movie that's playing in the room (null when nothing is). */
    private val _playTarget = MutableStateFlow<PlayTarget?>(null)
    val playTarget: StateFlow<PlayTarget?> = _playTarget.asStateFlow()

    /** True on the phone whose player is the room's clock. */
    private val _isPresenter = MutableStateFlow(false)
    val isPresenter: StateFlow<Boolean> = _isPresenter.asStateFlow()

    /** Whether this phone shares its movie list (and lets others stream from it). */
    private val _sharing = MutableStateFlow(true)
    val sharing: StateFlow<Boolean> = _sharing.asStateFlow()

    private val _rooms = MutableStateFlow<List<Room>>(emptyList())
    val rooms: StateFlow<List<Room>> = _rooms.asStateFlow()

    /** What the host's QR code encodes, e.g. bazooka://join?h=192.168.0.5&p=48765 */
    private val _joinInfo = MutableStateFlow<String?>(null)
    val joinInfo: StateFlow<String?> = _joinInfo.asStateFlow()

    private val _hostAddress = MutableStateFlow<String?>(null)
    val hostAddress: StateFlow<String?> = _hostAddress.asStateFlow()

    private val _events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<SyncEvent> = _events.asSharedFlow()

    /** Fires when someone starts a movie: screens that are open jump into the player. */
    private val _startEvents = MutableSharedFlow<PlayTarget>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val startEvents: SharedFlow<PlayTarget> = _startEvents.asSharedFlow()

    // ---------------- every phone ----------------
    @Volatile private var myId = HOST_ID
    @Volatile private var myKey = ""                       // proves to other phones that I'm in the room
    @Volatile private var allowedKeys: Set<String> = emptySet()   // keys I will stream to
    @Volatile private var ownCatalog: List<CatalogItem> = emptyList()
    private var streamServer: StreamServer? = null

    // ---------------- host only ----------------
    private class Peer(val id: String, val token: String, var name: String, var catalog: List<CatalogItem> = emptyList())
    private class Current(val ownerId: String, val mediaId: Long, val title: String, val lengthMs: Long, val presenterId: String)

    private var server: Server? = null
    private val peers = ConcurrentHashMap<WebSocket, Peer>()
    @Volatile private var current: Current? = null
    private var lastPos = 0L
    private var lastPlaying = false
    private var lastAt = 0L
    private var hasState = false

    // ---------------- guest only ----------------
    private var client: WebSocketClient? = null
    private var lastRoom: Room? = null
    private var leaving = false
    private var pingJob: Job? = null
    private var reconnectJob: Job? = null
    private val samples = ArrayDeque<Pair<Long, Long>>()   // (round trip, offset) pairs
    @Volatile private var offset = 0L                       // hostClock = myClock + offset

    // ---------------- NSD ----------------
    private val nsd: NsdManager? = context.getSystemService(NsdManager::class.java)
    private var regListener: NsdManager.RegistrationListener? = null
    private var discListener: NsdManager.DiscoveryListener? = null
    private var myServiceName: String? = null
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    private fun newToken() = UUID.randomUUID().toString().replace("-", "")
    private fun mediaUri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

    // =====================================================================
    //  Host
    // =====================================================================

    /** Opens a room. Returns false (and sets [status]) if there's no network to host on. */
    fun startRoom(): Boolean {
        leave()
        val ip = localIpv4()
        if (ip == null) {
            _status.value = "Connect to Wi-Fi (or turn on your hotspot) first."
            return false
        }
        return openRoom(ip, "")
    }

    /** Xender-style: makes its own direct Wi-Fi link, so no router or hotspot is needed. */
    fun startDirectRoom() {
        leave()
        if (!direct.supported) {
            _status.value = "This phone can't make a direct link. Use Wi-Fi or a hotspot instead."
            return
        }
        _status.value = "Setting up a direct link…"
        direct.host { result ->
            result.onSuccess { c ->
                openRoom(c.ip, "&s=${Uri.encode(c.ssid)}&w=${Uri.encode(c.pass)}")
            }.onFailure { _status.value = "Couldn't make the direct link: ${it.message}" }
        }
    }

    /** Scanned a direct-link code: join the host's hotspot first, then the room. */
    fun joinDirect(ssid: String, pass: String, host: String, port: Int = PORT) {
        leave()
        _status.value = "Connecting to the host's direct link… (tap Connect if your phone asks)"
        direct.join(ssid, pass) { ok ->
            if (!ok) {
                _status.value = "Couldn't connect to the host's direct link. Stand closer and try again."
            } else {
                keepDirect = true
                join(host, port)
                keepDirect = false
            }
        }
    }

    private fun openRoom(ip: String, extraQuery: String): Boolean {
        leaving = false
        myId = HOST_ID; myKey = newToken(); allowedKeys = emptySet()
        current = null; hasState = false

        val srv = Server(PORT)
        srv.isReuseAddr = true
        server = srv
        srv.start()

        _role.value = Role.HOST
        _hostAddress.value = ip
        _joinInfo.value = "bazooka://join?h=$ip&p=$PORT$extraQuery"
        _status.value = "Room is open."
        _nowPlaying.value = null
        pushRoster()
        pushLibrary()
        advertise()
        beginSharing()
        return true
    }

    private inner class Server(port: Int) : WebSocketServer(InetSocketAddress(port)) {
        override fun onStart() {}

        override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {}

        override fun onClose(conn: WebSocket, code: Int, reason: String?, remote: Boolean) {
            val gone = peers.remove(conn) ?: return
            val c = current
            if (c != null && (c.presenterId == gone.id || c.ownerId == gone.id)) {
                current = null
                announceCurrent()
            }
            pushAllowLists(); pushLibrary(); pushRoster()
        }

        override fun onError(conn: WebSocket?, ex: Exception) {
            if (conn == null) _status.value = "Couldn't open the room: ${ex.message ?: "port busy"}"
        }

        override fun onMessage(conn: WebSocket, message: String) {
            val j = runCatching { JSONObject(message) }.getOrNull() ?: return
            val peer = peers[conn]
            when (j.optString("t")) {
                "hello" -> {
                    val p = Peer(UUID.randomUUID().toString().take(8), newToken(), j.optString("name", "Guest"))
                    peers[conn] = p
                    conn.send(JSONObject().put("t", "welcome").put("room", "$deviceName's room")
                        .put("you", p.id).put("key", p.token).toString())
                    pushAllowLists(); pushLibrary(); pushRoster()
                    current?.let { c ->
                        announceTo(conn, p, c)
                        if (hasState) conn.send(stateJson())
                    }
                }
                "ping" -> conn.send(
                    JSONObject().put("t", "pong").put("c", j.optLong("c")).put("h", System.currentTimeMillis()).toString()
                )
                "catalog" -> peer?.let { it.catalog = parseItems(j.optJSONArray("items")); pushLibrary() }
                "play" -> peer?.let { handlePlay(it.id, j.optString("owner"), j.optLong("media")) }
                "stop" -> if (peer != null && current?.presenterId == peer.id) { current = null; announceCurrent() }
                "cmd" -> routeCommand(j.optString("a"), j.optLong("pos"))
                "srcstate" -> if (peer != null && current?.presenterId == peer.id) {
                    val pos = j.optLong("pos"); val playing = j.optBoolean("playing")
                    fanOutState(pos, playing, except = conn)
                    _events.tryEmit(SyncEvent.Apply(pos, playing))   // the host's own player follows too
                }
            }
        }
    }

    private fun stateJson(): String = JSONObject()
        .put("t", "state").put("pos", lastPos).put("playing", lastPlaying).put("at", lastAt).toString()

    private fun fanOutState(pos: Long, playing: Boolean, except: WebSocket?) {
        lastPos = pos; lastPlaying = playing; lastAt = System.currentTimeMillis(); hasState = true
        val json = stateJson()
        peers.keys.forEach { if (it !== except) runCatching { it.send(json) } }
    }

    private fun nameOf(id: String): String =
        if (id == HOST_ID) deviceName else peers.values.firstOrNull { it.id == id }?.name ?: "someone"

    private fun pushRoster() {
        val list = listOf(Participant(HOST_ID, deviceName, isHost = true, isMe = true)) +
            peers.values.map { Participant(it.id, it.name, isHost = false, isMe = false) }
        _participants.value = list
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("n", it.name).put("h", it.isHost)) }
        runCatching { server?.broadcast(JSONObject().put("t", "roster").put("p", arr).toString()) }
    }

    private fun pushLibrary() {
        val own = OwnerLibrary(HOST_ID, deviceName, true, if (_sharing.value) ownCatalog else emptyList())
        val libs = listOf(own) + peers.values.map { OwnerLibrary(it.id, it.name, false, it.catalog) }
        _library.value = libs
        val arr = JSONArray()
        libs.forEach { arr.put(JSONObject().put("id", it.ownerId).put("n", it.ownerName).put("items", itemsJson(it.items))) }
        runCatching { server?.broadcast(JSONObject().put("t", "library").put("owners", arr).toString()) }
    }

    /** Every phone may stream to every OTHER member, so each one is told the others' keys. */
    private fun pushAllowLists() {
        val tokens = peers.values.map { it.token }
        allowedKeys = tokens.toSet()
        peers.forEach { (conn, p) ->
            val keys = JSONArray()
            (tokens.filter { it != p.token } + myKey).forEach { keys.put(it) }
            runCatching { conn.send(JSONObject().put("t", "allow").put("keys", keys).toString()) }
        }
    }

    /** Someone asked to play [mediaId] from [ownerId]'s phone. The asker becomes the presenter. */
    private fun handlePlay(requesterId: String, ownerId: String, mediaId: Long) {
        val catalog = if (ownerId == HOST_ID) {
            if (_sharing.value) ownCatalog else emptyList()
        } else {
            peers.values.firstOrNull { it.id == ownerId }?.catalog ?: return
        }
        val item = catalog.firstOrNull { it.id == mediaId } ?: return
        current = Current(ownerId, mediaId, item.title, item.durationMs, requesterId)
        hasState = false
        announceCurrent()
    }

    /** Tells everyone (and this phone) what's playing and how each of them reaches it. */
    private fun announceCurrent() {
        val c = current
        if (c == null) {
            _nowPlaying.value = null; _playTarget.value = null; _isPresenter.value = false
            runCatching { server?.broadcast(JSONObject().put("t", "video").put("title", "").toString()) }
            return
        }
        val ownerName = nameOf(c.ownerId)
        val presenterName = nameOf(c.presenterId)
        _nowPlaying.value = NowPlaying(c.title, c.lengthMs, ownerName, presenterName)
        runCatching {
            server?.broadcast(
                JSONObject().put("t", "video").put("title", c.title).put("len", c.lengthMs)
                    .put("owner", ownerName).put("presenter", presenterName).toString()
            )
        }
        peers.forEach { (conn, p) -> announceTo(conn, p, c) }

        val mine = targetFor(c, HOST_ID, myKey)
        _isPresenter.value = c.presenterId == HOST_ID
        _playTarget.value = mine
        _startEvents.tryEmit(mine)
    }

    private fun announceTo(conn: WebSocket, p: Peer, c: Current) {
        // a phone that joins mid-movie first needs the "video" line too
        runCatching {
            conn.send(
                JSONObject().put("t", "video").put("title", c.title).put("len", c.lengthMs)
                    .put("owner", nameOf(c.ownerId)).put("presenter", nameOf(c.presenterId)).toString()
            )
            val o = JSONObject().put("t", "stream").put("presenter", c.presenterId == p.id)
            if (c.ownerId == p.id) o.put("local", true).put("media", c.mediaId)
            else o.put("url", urlFor(c, p.token) ?: "")
            conn.send(o.toString())
        }
    }

    private fun urlFor(c: Current, token: String): String? {
        val ip = if (c.ownerId == HOST_ID) _hostAddress.value
        else peers.entries.firstOrNull { it.value.id == c.ownerId }?.key?.remoteSocketAddress?.address?.hostAddress
        return ip?.let { "http://$it:$STREAM_PORT/v?m=${c.mediaId}&k=$token" }
    }

    private fun targetFor(c: Current, memberId: String, token: String): PlayTarget =
        if (c.ownerId == memberId) PlayTarget(mediaUri(c.mediaId), c.title)
        else PlayTarget((urlFor(c, token) ?: "").toUri(), c.title)

    /** A viewer pressed play / pause / seek: pass it to the presenter, who does it and reports back. */
    private fun routeCommand(action: String, posMs: Long) {
        val c = current ?: return
        if (c.presenterId == HOST_ID) {
            _events.tryEmit(SyncEvent.Command(action, posMs))
        } else {
            peers.entries.firstOrNull { it.value.id == c.presenterId }?.key?.let { conn ->
                runCatching { conn.send(JSONObject().put("t", "cmd").put("a", action).put("pos", posMs).toString()) }
            }
        }
    }

    // =====================================================================
    //  Both roles: calls from the UI and the player
    // =====================================================================

    /** Pick a movie from the room's list; everyone will watch it, and this phone becomes the presenter. */
    fun playMovie(ownerId: String, item: CatalogItem) {
        when (_role.value) {
            Role.HOST -> handlePlay(HOST_ID, ownerId, item.id)
            Role.GUEST -> client?.takeIf { it.isOpen }?.send(
                JSONObject().put("t", "play").put("owner", ownerId).put("media", item.id).toString()
            )
            Role.NONE -> Unit
        }
    }

    /** The presenter's player calls this about once a second. */
    fun publishState(posMs: Long, playing: Boolean) {
        if (!_isPresenter.value) return
        when (_role.value) {
            Role.HOST -> fanOutState(posMs, playing, except = null)
            Role.GUEST -> client?.takeIf { it.isOpen }?.send(
                JSONObject().put("t", "srcstate").put("pos", posMs).put("playing", playing).toString()
            )
            Role.NONE -> Unit
        }
    }

    /** The person pressed play / pause / seek on this phone while watching a room movie. */
    fun localAction(action: String, posMs: Long, playingAfter: Boolean) {
        if (_isPresenter.value) { publishState(posMs, playingAfter); return }
        when (_role.value) {
            Role.HOST -> routeCommand(action, posMs)
            Role.GUEST -> client?.takeIf { it.isOpen }?.send(
                JSONObject().put("t", "cmd").put("a", action).put("pos", posMs).toString()
            )
            Role.NONE -> Unit
        }
    }

    /** The presenter closed the player, so the room has no clock any more. */
    fun playerClosed() {
        if (!_isPresenter.value) return
        when (_role.value) {
            Role.HOST -> { current = null; announceCurrent() }
            Role.GUEST -> client?.takeIf { it.isOpen }?.send(JSONObject().put("t", "stop").toString())
            Role.NONE -> Unit
        }
        _isPresenter.value = false
    }

    // ---------------- sharing my own movies ----------------

    /** Re-reads this phone's videos and tells the room. Cheap; call whenever the room screen opens. */
    fun refreshCatalog() {
        if (_role.value == Role.NONE) return
        scope.launch {
            val videos = runCatching { loadLocalVideos(context) }.getOrDefault(emptyList())
            ownCatalog = videos.take(MAX_CATALOG).map { CatalogItem(ContentUris.parseId(it.uri), it.title, it.durationMs) }
            onCatalogChanged()
        }
    }

    fun setSharing(on: Boolean) {
        _sharing.value = on
        onCatalogChanged()
    }

    private fun onCatalogChanged() {
        when (_role.value) {
            Role.HOST -> pushLibrary()
            Role.GUEST -> sendCatalog()
            Role.NONE -> Unit
        }
    }

    private fun sendCatalog() {
        val items = if (_sharing.value) ownCatalog else emptyList()
        client?.takeIf { it.isOpen }?.send(JSONObject().put("t", "catalog").put("items", itemsJson(items)).toString())
    }

    /** Starts the movie server (so friends can stream from this phone) and keeps the phone awake. */
    private fun beginSharing() {
        streamServer = StreamServer(
            context, STREAM_PORT,
            isAllowed = { key -> key in allowedKeys },
            resolveMedia = { id -> if (_sharing.value && ownCatalog.any { it.id == id }) mediaUri(id) else null },
        ).also { runCatching { it.start() } }
        StreamService.start(context)
        refreshCatalog()
    }

    private fun itemsJson(items: List<CatalogItem>): JSONArray = JSONArray().also { arr ->
        items.forEach { arr.put(JSONObject().put("i", it.id).put("t", it.title).put("d", it.durationMs)) }
    }

    private fun parseItems(arr: JSONArray?): List<CatalogItem> =
        if (arr == null) emptyList()
        else (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            CatalogItem(o.getLong("i"), o.optString("t"), o.optLong("d"))
        }

    // =====================================================================
    //  Guest
    // =====================================================================

    fun join(host: String, port: Int = PORT) {
        leave()
        leaving = false
        lastRoom = Room(host, host, port)
        myId = ""; myKey = ""; allowedKeys = emptySet()
        _role.value = Role.GUEST
        _status.value = "Connecting…"
        beginSharing()
        connectOnce()
    }

    private fun connectOnce() {
        val room = lastRoom ?: return
        val c = object : WebSocketClient(URI("ws://${room.host}:${room.port}")) {
            override fun onOpen(handshakedata: ServerHandshake?) {
                reconnectJob?.cancel()
                send(JSONObject().put("t", "hello").put("name", deviceName).toString())
                startPinging(this)
            }

            override fun onMessage(message: String) {
                runCatching { onHostMessage(message) }
            }

            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                pingJob?.cancel()
                if (!leaving && _role.value == Role.GUEST) {
                    _status.value = "Lost connection. Reconnecting…"
                    scheduleReconnect()
                }
            }

            override fun onError(ex: Exception?) {
                if (_role.value == Role.GUEST && !isOpen) _status.value = "Couldn't reach the room."
            }
        }
        c.connectionLostTimeout = 8
        client = c
        runCatching { c.connect() }
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            repeat(6) {
                delay(2_000)
                if (leaving || _role.value != Role.GUEST || client?.isOpen == true) return@launch
                runCatching { client?.close() }
                connectOnce()
                delay(1_500)
            }
            if (!leaving && client?.isOpen != true) leaveInternal("Couldn't get back into the room.")
        }
    }

    private fun startPinging(c: WebSocketClient) {
        pingJob?.cancel()
        samples.clear()
        pingJob = scope.launch {
            while (isActive && c.isOpen) {
                runCatching { c.send(JSONObject().put("t", "ping").put("c", System.currentTimeMillis()).toString()) }
                delay(3_000)
            }
        }
    }

    private fun onHostMessage(text: String) {
        val j = JSONObject(text)
        when (j.optString("t")) {
            "welcome" -> {
                myId = j.optString("you"); myKey = j.optString("key")
                _status.value = "Connected to ${j.optString("room")}"
                sendCatalog()
            }
            "roster" -> {
                val arr = j.getJSONArray("p")
                _participants.value = (0 until arr.length()).map {
                    val o = arr.getJSONObject(it)
                    Participant(o.optString("id"), o.optString("n"), o.optBoolean("h"), o.optString("id") == myId)
                }
            }
            "library" -> {
                val arr = j.getJSONArray("owners")
                _library.value = (0 until arr.length()).map {
                    val o = arr.getJSONObject(it)
                    OwnerLibrary(o.optString("id"), o.optString("n"), o.optString("id") == myId, parseItems(o.optJSONArray("items")))
                }
            }
            "allow" -> {
                val arr = j.getJSONArray("keys")
                allowedKeys = (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            "video" -> {
                val title = j.optString("title")
                if (title.isBlank()) {
                    _nowPlaying.value = null; _playTarget.value = null; _isPresenter.value = false
                } else {
                    _nowPlaying.value = NowPlaying(title, j.optLong("len"), j.optString("owner"), j.optString("presenter"))
                }
            }
            "stream" -> {
                val title = _nowPlaying.value?.title ?: return
                val target = if (j.optBoolean("local")) PlayTarget(mediaUri(j.optLong("media")), title)
                else PlayTarget(j.optString("url").toUri(), title)
                _isPresenter.value = j.optBoolean("presenter")
                _playTarget.value = target
                _startEvents.tryEmit(target)
            }
            "cmd" -> _events.tryEmit(SyncEvent.Command(j.optString("a"), j.optLong("pos")))
            "pong" -> {
                val now = System.currentTimeMillis()
                val rtt = now - j.getLong("c")
                val off = j.getLong("h") + rtt / 2 - now
                samples.addLast(rtt to off)
                if (samples.size > 8) samples.removeFirst()
                // the sample with the shortest round trip is the most trustworthy
                offset = samples.minByOrNull { it.first }!!.second
            }
            "state" -> {
                val playing = j.getBoolean("playing")
                val pos = j.getLong("pos")
                val hostNow = System.currentTimeMillis() + offset
                val target = if (playing) pos + (hostNow - j.getLong("at")) else pos
                _events.tryEmit(SyncEvent.Apply(target.coerceAtLeast(0L), playing))
            }
            "end" -> leaveInternal("The host ended the room.")
        }
    }

    // =====================================================================
    //  Leaving
    // =====================================================================

    fun leave() = leaveInternal(null)

    private fun leaveInternal(message: String?) {
        val wasInRoom = _role.value != Role.NONE
        leaving = true
        pingJob?.cancel(); reconnectJob?.cancel()

        server?.let { s ->
            runCatching { s.broadcast(JSONObject().put("t", "end").toString()) }
            scope.launch { runCatching { s.stop(500) } }
        }
        server = null
        peers.clear()
        current = null; hasState = false
        unadvertise()

        client?.let { c -> scope.launch { runCatching { c.close() } } }
        client = null

        streamServer?.stop(); streamServer = null
        if (!keepDirect) direct.stop()
        if (wasInRoom) StreamService.stop(context)
        allowedKeys = emptySet(); myKey = ""

        _role.value = Role.NONE
        _participants.value = emptyList()
        _library.value = emptyList()
        _nowPlaying.value = null
        _playTarget.value = null
        _isPresenter.value = false
        _joinInfo.value = null
        _hostAddress.value = null
        _status.value = message ?: ""
    }

    // =====================================================================
    //  NSD: finding rooms without typing anything
    // =====================================================================

    private fun advertise() {
        val manager = nsd ?: return
        val info = NsdServiceInfo().apply {
            serviceName = "$deviceName's room"
            serviceType = SERVICE_TYPE
            port = PORT
        }
        myServiceName = info.serviceName
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) { myServiceName = i.serviceName }
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        regListener = l
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    private fun unadvertise() {
        regListener?.let { l -> runCatching { nsd?.unregisterService(l) } }
        regListener = null
        myServiceName = null
    }

    fun startDiscovery() {
        val manager = nsd ?: return
        if (discListener != null) return
        _rooms.value = emptyList()
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceType.startsWith("_bazooka._tcp") && info.serviceName != myServiceName) {
                    synchronized(resolveQueue) { resolveQueue.addLast(info) }
                    resolveNext()
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                _rooms.value = _rooms.value.filterNot { it.name == info.serviceName }
            }
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) { discListener = null }
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
        }
        discListener = l
        runCatching { manager.discoverServices("_bazooka._tcp", NsdManager.PROTOCOL_DNS_SD, l) }
    }

    fun stopDiscovery() {
        discListener?.let { l -> runCatching { nsd?.stopServiceDiscovery(l) } }
        discListener = null
    }

    /** NsdManager can only resolve one service at a time, so queue them. */
    private fun resolveNext() {
        val manager = nsd ?: return
        val next = synchronized(resolveQueue) {
            if (resolving || resolveQueue.isEmpty()) return
            resolving = true
            resolveQueue.removeFirst()
        }
        runCatching {
            @Suppress("DEPRECATION")
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, code: Int) { done() }
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val host = i.host?.hostAddress
                    if (host != null) {
                        val room = Room(i.serviceName, host, i.port)
                        _rooms.value = _rooms.value.filterNot { it.name == room.name } + room
                    }
                    done()
                }
                private fun done() { synchronized(resolveQueue) { resolving = false }; resolveNext() }
            })
        }.onFailure { synchronized(resolveQueue) { resolving = false } }
    }
}
