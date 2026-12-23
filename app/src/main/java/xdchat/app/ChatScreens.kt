package xdchat.app

import androidx.compose.material.icons.rounded.Search
import xdchat.core.ui.LocalSnack
import xdchat.core.ui.act
import xdchat.core.ui.userMessage

import androidx.compose.material.icons.rounded.Shortcut

import androidx.compose.material.icons.rounded.Groups

import androidx.compose.material.icons.rounded.Campaign

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Mic
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.Request
import xdchat.core.ApiException
import xdchat.core.Conversation
import xdchat.core.Crypto
import xdchat.core.JsonX
import xdchat.core.MediaItem
import xdchat.core.Message
import xdchat.core.Ok
import xdchat.core.clockTime
import xdchat.core.json
import xdchat.core.name
import xdchat.core.relativeTime
import xdchat.core.type
import xdchat.core.ui.Avatar
import xdchat.core.ui.ErrorBox
import xdchat.core.ui.LoadingBox
import xdchat.core.ui.MEDIA_EXPIRED_TEXT
import xdchat.core.ui.MediaGrid
import xdchat.core.ui.MediaViewer
import xdchat.core.ui.MessageBox
import xdchat.core.ui.OnNearEnd
import xdchat.core.ui.UserName
import xdchat.core.ui.ViewerItem
import java.io.File

// ---------- crypto helpers ----------

object Dm {
    private val keys = HashMap<String, ByteArray>()

    fun key(app: XdApp, conv: Conversation): ByteArray? {
        val priv = app.store.privateKey ?: return null
        val pub = conv.peer.publicKey ?: return null
        val me = app.store.me.value?.id ?: return null
        val id = "$me:${conv.peer.id}:$pub"
        synchronized(keys) { keys[id]?.let { return it } }
        // a malformed peer key must never crash the app: treat it as "can't decrypt"
        val k = runCatching { Crypto.conversationKey(priv, pub, me, conv.peer.id) }.getOrNull() ?: return null
        return synchronized(keys) { keys.getOrPut(id) { k } }
    }

    fun decode(key: ByteArray?, body: String): DmPayload? {
        if (key == null) return null
        val plain = Crypto.decryptText(key, body) ?: return null
        return runCatching { JsonX.decodeFromString(DmPayload.serializer(), plain) }.getOrNull()
    }

    fun encode(key: ByteArray, p: DmPayload): String = Crypto.encryptText(key, JsonX.encodeToString(DmPayload.serializer(), p))

    fun preview(p: DmPayload?): String = when {
        p == null -> "Encrypted message"
        p.s != null -> if (p.s.type == "post") "Shared a post" else "Shared a video"
        p.m.any { it.kind == "voice" } -> "Voice message"
        p.m.any { it.kind == "round" } -> "Video message"
        p.t.isNotBlank() -> p.t
        p.m.any { it.kind == "file" } -> p.m.first { it.kind == "file" }.n ?: "File"
        p.m.any { it.kind == "video" } -> "Video"
        p.m.isNotEmpty() -> "Photo"
        else -> ""
    }

    private val locks = HashMap<String, Mutex>()

    /** Downloads and decrypts an attachment into the cache; returns the plain file. */
    suspend fun file(app: XdApp, ctx: Context, ref: DmMedia, url: String): File {
        val ext = when (ref.kind) { "video", "round" -> "mp4"; "gif" -> "gif"; "voice" -> "m4a"; else -> "webp" }
        // documents keep their name (other apps open them by extension) and live in the shared files/ cache
        val out = if (ref.kind == "file") fileCacheFor(ctx, ref.id, ref.n ?: "file") else File(ctx.cacheDir, "dm/${ref.id}.$ext")
        val lock = synchronized(locks) { locks.getOrPut(ref.id) { Mutex() } }
        return lock.withLock {
            if (out.exists()) return@withLock out
            withContext(Dispatchers.IO) {
                val bytes = app.api.http.newCall(Request.Builder().url(url).build()).execute().use {
                    if (!it.isSuccessful) throw ApiException(it.code, "Download failed")
                    it.body.bytes()
                }
                out.parentFile?.mkdirs()
                out.writeBytes(Crypto.open(Crypto.unb64(ref.k), bytes))
                out
            }
        }
    }
}

// ---------- chat ----------

class ChatVm(private val app: XdApp, val cid: Long) : ViewModel() {
    var conv by mutableStateOf<Conversation?>(null)
    var error by mutableStateOf<String?>(null)
    val messages = mutableStateListOf<Message>() // newest first
    val payloads = mutableStateMapOf<Long, DmPayload?>()
    val pending = mutableStateListOf<PendingMsg>()
    var peerRead by androidx.compose.runtime.mutableLongStateOf(0L)
    var typing by mutableStateOf(false)
    var replyTo by mutableStateOf<Message?>(null)
    var peerOnline by mutableStateOf(false)
    var peerLastSeen by mutableStateOf<String?>(null)
    var end by mutableStateOf(false)
    var key: ByteArray? = null
    private var typingJob: Job? = null
    private var lastTypingSent = 0L
    private var loadingMore = false
    private var nextLocalId = 1L
    /** Your messages waiting to be sent here, soonest first (only you see them). */
    val scheduled = mutableStateListOf<Message>()
    var scheduledCount by androidx.compose.runtime.mutableIntStateOf(0)
    var queueVersion by androidx.compose.runtime.mutableIntStateOf(0)

    init {
        hydrateFromCache()
        load()
        viewModelScope.launch { app.realtime.events.collect { handle(it) } }
    }

    private fun hydrateFromCache() {
        val uid = app.store.me.value?.id ?: return
        viewModelScope.launch {
            val c = app.cache.loadDms(uid)?.firstOrNull { it.id == cid }
            if (conv == null && c != null) {
                conv = c
                peerRead = c.peerRead
                peerOnline = c.peer.online
                peerLastSeen = c.peer.lastSeen
                key = withContext(Dispatchers.Default) { Dm.key(app, c) }
            }
            val cached = app.cache.loadDmMessages(uid, cid)
            if (messages.isEmpty() && cached != null) {
                add(cached)
            }
        }
    }

    private fun saveCache() {
        val uid = app.store.me.value?.id ?: return
        val snap = messages.take(50)
        viewModelScope.launch { app.cache.saveDmMessages(uid, cid, snap) }
    }

    fun load() {
        viewModelScope.launch {
            try {
                val c: Conversation = app.api.get("/dm/$cid")
                scheduledCount = c.scheduled
                conv = c
                peerRead = c.peerRead
                peerOnline = c.peer.online
                peerLastSeen = c.peer.lastSeen
                key = withContext(Dispatchers.Default) { Dm.key(app, c) }
                val page: List<Message> = app.api.get("/dm/$cid/messages")
                messages.clear()
                add(page)
                end = page.size < 50
                error = null
                saveCache()
                markRead()
            } catch (e: ApiException) {
                if (conv == null) error = e.message
            }
        }
    }

    private fun add(list: List<Message>, front: Boolean = false) {
        list.forEach { payloads[it.id] = Dm.decode(key, it.body) }
        if (front) messages.addAll(0, list) else messages.addAll(list)
    }

    fun loadMore() {
        if (end || loadingMore || messages.isEmpty()) return
        loadingMore = true
        viewModelScope.launch {
            runCatching { app.api.get<List<Message>>("/dm/$cid/messages?before=${messages.last().id}") }
                .onSuccess { add(it); end = it.size < 50 }
            loadingMore = false
        }
    }

    private fun handle(ev: JsonObject) {
        when (ev.type) {
            "dm.message", "dm.update" -> {
                val m = JsonX.decodeFromJsonElement(Message.serializer(), ev["message"]!!)
                if (m.conversationId != cid) return
                payloads[m.id] = Dm.decode(key, m.body)
                val i = messages.indexOfFirst { it.id == m.id }
                if (i >= 0) messages[i] = m else if (ev.type == "dm.message") messages.add(0, m)
                saveCache()
                if (m.senderId != app.store.me.value?.id) {
                    typing = false
                    markRead()
                }
            }
            "dm.delete" -> if (ev.long("conversation_id") == cid) { messages.removeAll { it.id == ev.long("message_id") }; saveCache() }
            "dm.read" -> if (ev.long("conversation_id") == cid && ev.long("user_id") != app.store.me.value?.id) {
                peerRead = maxOf(peerRead, ev.long("message_id"))
            }
            "dm.typing" -> if (ev.long("conversation_id") == cid) {
                typing = true
                typingJob?.cancel()
                typingJob = viewModelScope.launch { delay(4000); typing = false }
            }
            "dm.reaction" -> if (ev.long("conversation_id") == cid) {
                val i = messages.indexOfFirst { it.id == ev.long("message_id") }
                if (i >= 0) messages[i] = messages[i].copy(
                    reactions = JsonX.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(xdchat.core.Reaction.serializer()), ev["reactions"]!!)
                )
            }
            "presence" -> if (ev.long("user_id") == conv?.peer?.id) {
                peerOnline = ev["online"].toString() == "true"
                if (!peerOnline) peerLastSeen = java.time.OffsetDateTime.now().toString()
            }
            "dm.chat_deleted", "dm.cleared" -> if (ev.long("conversation_id") == cid) {
                messages.clear()
                payloads.clear()
                load()
            }
            "dm.scheduled" -> if (ev.long("conversation_id") == cid) { scheduledCount = ev.int("count"); queueVersion++ }
            "ws.open" -> load()
        }
    }

    /** Loads the queue and decrypts it (the key is shared, so your own messages decrypt too). */
    suspend fun loadScheduled(): List<Message> {
        val list: List<Message> = app.api.get("/dm/$cid/scheduled")
        list.forEach { payloads[it.id] = Dm.decode(key, it.body) }
        scheduled.clear(); scheduled.addAll(list)
        scheduledCount = list.size
        return list
    }

    suspend fun sendNow(m: Message) { app.api.post<Message>("/messages/${m.id}/send-now") }

    suspend fun editScheduled(m: Message, text: String) {
        val k = key ?: throw ApiException(0, "Messages can't be encrypted on this device")
        val old = payloads[m.id] ?: throw ApiException(0, "This message can't be decrypted")
        val body = withContext(Dispatchers.Default) { Dm.encode(k, old.copy(t = text)) }
        app.api.patch<Message>("/messages/${m.id}", json("body" to body))
    }

    suspend fun reschedule(m: Message, at: String) { app.api.patch<Message>("/messages/${m.id}", json("schedule_at" to at)) }

    suspend fun deleteScheduled(m: Message) { app.api.delete<Ok>("/messages/${m.id}") }

    /** Toggles one of your reactions (up to 3 different ones per message); the list comes back over the socket. */
    fun react(m: Message, emoji: String) {
        val cur = messages.firstOrNull { it.id == m.id } ?: m
        viewModelScope.launch {
            runCatching {
                val (remove, path) = xdchat.core.ui.reactionCall("/messages/${m.id}", cur.reactions, app.store.me.value?.id ?: 0L, emoji)
                if (remove) app.api.delete<JsonObject>(path) else app.api.put<JsonObject>(path, json("emoji" to emoji))
            }
        }
    }

    fun flag(name: String, value: Boolean) {
        viewModelScope.launch { runCatching { conv = app.api.post("/dm/$cid/$name", json("value" to value)) } }
    }

    fun markRead() {
        val me = app.store.me.value?.id
        val latest = messages.firstOrNull { it.senderId != me } ?: return
        viewModelScope.launch { runCatching { app.api.post<Ok>("/dm/$cid/read", json("message_id" to latest.id)) } }
    }

    fun onTyping() {
        val now = System.currentTimeMillis()
        if (now - lastTypingSent > 3000) {
            lastTypingSent = now
            app.realtime.sendTyping(cid)
        }
    }

    fun enqueueText(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val r = replyTo
        val item = PendingMsg(
            localId = nextLocalId++,
            text = clean,
            replyId = r?.id,
            replySenderId = r?.senderId,
            replyPreview = r?.let { Dm.preview(payloads[it.id]).take(120) },
        )
        replyTo = null
        pending.add(0, item)
        dispatchPending(item)
    }

    fun retryPending(localId: Long) {
        val i = pending.indexOfFirst { it.localId == localId }
        if (i < 0) return
        val fresh = pending[i].copy(failed = null)
        pending[i] = fresh
        dispatchPending(fresh)
    }

    fun removePending(localId: Long) {
        pending.removeAll { it.localId == localId }
    }

    private fun dispatchPending(item: PendingMsg) {
        viewModelScope.launch {
            try {
                val k = key ?: throw ApiException(0, "Messages can't be encrypted on this device")
                val reply = item.replyId?.let { ReplyRef(it, item.replySenderId ?: 0L, item.replyPreview.orEmpty()) }
                val payload = DmPayload(item.text, emptyList(), r = reply)
                val body = withContext(Dispatchers.Default) { Dm.encode(k, payload) }
                val m: Message = app.api.post("/dm/$cid/messages", json("body" to body, "media_ids" to emptyList<String>()))
                pending.removeAll { it.localId == item.localId }
                if (messages.none { it.id == m.id }) {
                    payloads[m.id] = payload
                    messages.add(0, m)
                }
                saveCache()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val i = pending.indexOfFirst { it.localId == item.localId }
                if (i >= 0) pending[i] = pending[i].copy(failed = e.userMessage())
            }
        }
    }

    suspend fun send(ctx: Context, text: String, att: AttachmentState, scheduleAt: String? = null) {
        val k = key ?: throw ApiException(0, "Messages can't be encrypted on this device")
        val refs = uploadEncrypted(app, ctx, att.items.toList())
        val reply = replyTo?.let { r -> ReplyRef(r.id, r.senderId, Dm.preview(payloads[r.id]).take(120)) }
        val payload = DmPayload(text.trim(), refs, r = reply)
        val body = withContext(Dispatchers.Default) { Dm.encode(k, payload) }
        val m: Message = app.api.post("/dm/$cid/messages", json("body" to body, "media_ids" to refs.map { it.id }, "schedule_at" to scheduleAt))
        if (m.scheduledAt != null) {
            payloads[m.id] = payload
            scheduledCount = maxOf(scheduledCount, scheduled.size + 1)
        } else if (messages.none { it.id == m.id }) {
            payloads[m.id] = payload
            messages.add(0, m)
            saveCache()
        }
        replyTo = null
        att.clear()
    }

    suspend fun sendVoice(ctx: Context, file: File, durationMs: Long, wave: List<Int>) {
        val k = key ?: throw ApiException(0, "Messages can't be encrypted on this device")
        val ref = uploadEncrypted(app, ctx, listOf(xdchat.core.LocalMedia(file, "audio/mp4", "voice", null, null)))
            .first().copy(d = durationMs, wv = wave)
        val reply = replyTo?.let { r -> ReplyRef(r.id, r.senderId, Dm.preview(payloads[r.id]).take(120)) }
        val payload = DmPayload("", listOf(ref), r = reply)
        val body = withContext(Dispatchers.Default) { Dm.encode(k, payload) }
        val m: Message = app.api.post("/dm/$cid/messages", json("body" to body, "media_ids" to listOf(ref.id)))
        if (messages.none { it.id == m.id }) {
            payloads[m.id] = payload
            messages.add(0, m)
        }
        replyTo = null
        file.delete()
    }

    /** Round video message (encrypted like any DM media; kind "round"). */
    suspend fun sendRound(ctx: Context, file: File, durationMs: Long) {
        val k = key ?: throw ApiException(0, "Messages can't be encrypted on this device")
        val ref = uploadEncrypted(app, ctx, listOf(xdchat.core.LocalMedia(file, "video/mp4", "round", null, null))).first().copy(d = durationMs)
        val reply = replyTo?.let { r -> ReplyRef(r.id, r.senderId, Dm.preview(payloads[r.id]).take(120)) }
        val payload = DmPayload("", listOf(ref), r = reply)
        val body = withContext(Dispatchers.Default) { Dm.encode(k, payload) }
        val m: Message = app.api.post("/dm/$cid/messages", json("body" to body, "media_ids" to listOf(ref.id)))
        if (messages.none { it.id == m.id }) {
            payloads[m.id] = payload
            messages.add(0, m)
        }
        replyTo = null
        file.delete()
    }

    suspend fun edit(m: Message, text: String) {
        val k = key ?: return
        val old = payloads[m.id] ?: return
        val body = Dm.encode(k, old.copy(t = text.trim()))
        app.api.patch<Message>("/messages/${m.id}", json("body" to body))
    }

    suspend fun delete(m: Message, forAll: Boolean) {
        app.api.delete<Ok>("/messages/${m.id}?scope=${if (forAll) "all" else "me"}")
        messages.removeAll { it.id == m.id }
        saveCache()
    }

    /**
     * Plays an encrypted audio file through the music player. The tapped track is decrypted and starts at once;
     * the newer audio files of this chat are decrypted after it and appended to the queue.
     */
    fun playAudio(ctx: Context, mediaId: String, nameOf: (Long) -> String) {
        val all = messages.reversed().flatMap { m ->
            payloads[m.id]?.m.orEmpty().filter { it.kind == "file" && isAudioName(it.n) }
                .mapNotNull { r -> m.media.firstOrNull { it.id == r.id }?.url?.let { url -> Triple(r, url, nameOf(m.senderId)) } }
        }
        val start = all.indexOfFirst { it.first.id == mediaId }
        if (start < 0) return
        viewModelScope.launch {
            suspend fun track(t: Triple<DmMedia, String, String>) =
                chatTrack(t.first.id, t.first.n ?: "Audio", t.third, android.net.Uri.fromFile(Dm.file(app, ctx, t.first, t.second)).toString())
            runCatching { app.music.play(listOf(track(all[start])), 0) }.onFailure { return@launch }
            for (t in all.drop(start + 1)) runCatching { app.music.append(listOf(track(t))) }
        }
    }

    var gone by mutableStateOf(false)

    /** Clear history: the chat stays. forAll deletes the messages for both people. */
    suspend fun clearHistory(forAll: Boolean) {
        app.api.post<Ok>("/dm/$cid/clear?scope=${if (forAll) "all" else "me"}")
        messages.clear(); payloads.clear()
        saveCache()
    }

    suspend fun deleteChat(forAll: Boolean) {
        app.api.delete<Ok>("/dm/$cid?scope=${if (forAll) "all" else "me"}")
        if (forAll) gone = true else { messages.clear(); payloads.clear() }
        saveCache()
    }
}

@Composable
fun ChatWithScreen(userId: Long, nav: Nav) {
    val app = LocalContext.current.xd
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(userId) {
        runCatching { app.api.post<Conversation>("/dm/with/$userId") }
            .onSuccess { nav.replaceWithChat(it.id) }
            .onFailure { error = it.userMessage() }
    }
    if (error != null) {
        Scaffold(topBar = { BackTopBar("", nav::back) }) { MessageBox(Icons.Rounded.PersonOff, error!!, Modifier.padding(it)) }
    } else LoadingBox()
}

@Composable
fun ChatScreen(cid: Long, nav: Nav) {
    val app = LocalContext.current.xd
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val vm: ChatVm = viewModel(key = "chat-$cid") { ChatVm(app, cid) }
    val att = rememberAttachments(snack)
    var attachSheet by remember { mutableStateOf(false) }
    if (attachSheet) AttachSheet(att, onPoll = null) { attachSheet = false }
    val hideVoice = app.prefs.state.observed().hideVoice
    val sel = remember(cid) { Selection() }
    LaunchedEffect(vm.messages.size) { sel.keepOnly(vm.messages.map { it.id }) }
    /** selected messages, oldest first */
    fun picked() = vm.messages.filter { it.id in sel }.reversed()
    var deleteSelected by remember { mutableStateOf(false) }
    var forwardingDm by remember { mutableStateOf<List<Message>?>(null) }
    forwardingDm?.let { fms ->
        val meNow = currentMe()
        val items = remember(fms) {
            fms.mapNotNull { fm ->
                val p = vm.payloads[fm.id] ?: return@mapNotNull null
                val from = if (fm.senderId == meNow?.id) (meNow?.let { it.displayName ?: it.handle } ?: "") else (vm.conv?.peer?.name() ?: "")
                dmFwd(app, fm, p, from)
            }
        }
        ForwardTargetsSheet(
            count = items.size,
            onChat = { c -> forwardToRoom(app, c.id, items) },
            onUser = { u -> forwardToUser(app, u.id, items) },
            onDismiss = { forwardingDm = null; sel.clear() },
        )
    }
    if (deleteSelected) {
        val ms = picked()
        DeleteSelectedDialog(ms.size, forMeOption = true, forEveryone = vm.conv?.saved != true && ms.all { it.senderId == currentMe()?.id },
            onDismiss = { deleteSelected = false }) { forAll ->
            sel.clear()
            scope.act(snack) { deleteAll(ms) { vm.delete(it, forAll) } }
        }
    }
    val meId = currentMe()?.id
    var field by remember(cid, meId) {
        val d = app.cache.draftDm(meId, cid)
        mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(d, androidx.compose.ui.text.TextRange(d.length)))
    }
    val text = field.text
    fun setText(v: String) { field = androidx.compose.ui.text.input.TextFieldValue(v, androidx.compose.ui.text.TextRange(v.length)) }
    var sending by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Message?>(null) }
    LaunchedEffect(field.text, editing) {
        if (editing == null) app.cache.saveDraftDm(meId, cid, field.text)
    }
    fun doSend(at: String?) {
        val target = editing
        if (target == null && at == null && att.items.isEmpty()) {
            val t = text
            setText("")
            app.cache.saveDraftDm(meId, cid, "")
            vm.enqueueText(t)
            return
        }
        sending = true
        scope.act(snack) {
            try {
                if (target != null) vm.edit(target, text) else vm.send(ctx, text, att, at)
                setText("")
                if (target == null) app.cache.saveDraftDm(meId, cid, "")
                editing = null
                if (at != null) snack.showSnackbar("Scheduled")
            } finally {
                sending = false
            }
        }
    }
    var scheduling by remember { mutableStateOf(false) }
    if (scheduling) ScheduleDialog(onDismiss = { scheduling = false }) { at -> doSend(at) }
    var queueOpen by remember { mutableStateOf(false) }
    if (queueOpen) ScheduledQueueSheet(
        title = "Scheduled",
        refreshKey = vm.queueVersion,
        load = { vm.loadScheduled().map { m -> QueueItem(m.id, m.scheduledAt, Dm.preview(vm.payloads[m.id]), vm.payloads[m.id]?.t) } },
        onSendNow = { item -> vm.scheduled.firstOrNull { it.id == item.id }?.let { vm.sendNow(it) } },
        onEdit = { item, t -> vm.scheduled.firstOrNull { it.id == item.id }?.let { vm.editScheduled(it, t) } },
        onReschedule = { item, at -> vm.scheduled.firstOrNull { it.id == item.id }?.let { vm.reschedule(it, at) } },
        onDelete = { item -> vm.scheduled.firstOrNull { it.id == item.id }?.let { vm.deleteScheduled(it) } },
        onDismiss = { queueOpen = false },
    )
    val rec = rememberRecordCtl()
    val list = rememberLazyListState()
    list.OnNearEnd { vm.loadMore() }

    DisposableEffect(cid) {
        app.openChatId = cid
        Notifs.clearDm(ctx, cid)
        onDispose { if (app.openChatId == cid) app.openChatId = null }
    }
    LaunchedEffect(vm.messages.firstOrNull()?.id) { if (list.firstVisibleItemIndex < 3) list.animateScrollToItem(0) }
    LaunchedEffect(vm.gone) { if (vm.gone) nav.back() }
    var chatDelete by remember { mutableStateOf(false) }
    if (chatDelete) DeleteChatDialog(saved = vm.conv?.saved == true, onDismiss = { chatDelete = false }) { forAll ->
        scope.act(snack) { vm.deleteChat(forAll); if (forAll) nav.back() }
    }
    var chatClear by remember { mutableStateOf(false) }
    if (chatClear) ClearHistoryDialog(peer = vm.conv?.takeIf { !it.saved }?.peer?.name(), onDismiss = { chatClear = false }) { forAll ->
        scope.act(snack) { vm.clearHistory(forAll); snack.showSnackbar("History cleared") }
    }

    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(searching, query.isNotBlank()) {
        var guard = 0
        while (searching && query.isNotBlank() && !vm.end && guard++ < 40) { vm.loadMore(); delay(400) }
    }
    val conv = vm.conv
    Scaffold(
        topBar = {
            if (sel.active) SelectionTopBar(
                sel.ids.size,
                onClose = sel::clear,
                onCopy = { copySelected(ctx, picked().map { vm.payloads[it.id]?.t.orEmpty() }); sel.clear() },
                onForward = { forwardingDm = picked() },
                onDelete = { deleteSelected = true },
            ) else if (searching) ChatSearchBar(query, { query = it }) { searching = false; query = "" }
            else
            TopAppBar(
                title = {
                    if (conv != null) {
                        Row(
                            Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = !conv.saved) { nav.profile(conv.peer.id) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (conv.saved) SavedAvatar(36.dp) else Avatar(conv.peer.avatar, 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                if (conv.saved) Text("Saved messages", style = MaterialTheme.typography.titleMedium)
                                else UserName(conv.peer, style = MaterialTheme.typography.titleMedium)
                                val sub = when {
                                    conv.saved -> null
                                    vm.typing -> "typing…"
                                    else -> presenceText(vm.peerOnline, vm.peerLastSeen) ?: "@${conv.peer.handle}"
                                }
                                if (sub != null) Text(
                                    sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (vm.typing || vm.peerOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = nav::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    if (conv != null) {
                        var menu by remember { mutableStateOf(false) }
                        val callsOn = ctx.xd.flags.collectAsState().value.calls
                        val callPerms =rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { res ->
                            if (res[android.Manifest.permission.RECORD_AUDIO] == true) ctx.xd.calls.call(conv.peer)
                        }
                        fun startCall() {
                            val need = buildList { add(android.Manifest.permission.RECORD_AUDIO); if (android.os.Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS) }
                            callPerms.launch(need.toTypedArray())
                        }
                        if (!conv.saved && conv.peer.canCall && callsOn) IconButton(onClick = { startCall() }) { Icon(Icons.Rounded.Call, "Call") }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                            DropdownMenu(menu, { menu = false }) {
                                // order: search → profile → notifications → pin → delete
                                MenuItem("Search", Icons.Rounded.Search) { menu = false; searching = true }
                                if (!conv.saved) MenuItem("View profile", Icons.Rounded.Person) { menu = false; nav.profile(conv.peer.id) }
                                if (!conv.saved) MenuItem(if (conv.muted) "Unmute" else "Mute", if (conv.muted) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff) { menu = false; vm.flag("mute", !conv.muted) }
                                MenuItem(if (conv.pinned) "Unpin chat" else "Pin chat", Icons.Rounded.PushPin) { menu = false; vm.flag("pin", !conv.pinned) }
                                MenuItem("Clear history", Icons.Rounded.CleaningServices) { menu = false; chatClear = true }
                                MenuItem("Delete chat", Icons.Rounded.Delete) { menu = false; chatDelete = true }
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            val c = vm.conv
            if (c != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.navigationBarsPadding().imePadding()) {
                        when {
                            c.peer.banned -> Note("This account is banned")
                            c.peer.publicKey == null -> Note("This user can't receive messages yet")
                            vm.key == null -> Note("Messages can't be decrypted on this device. Sign in again with your password.")
                            else -> {
                                ScheduledPill(vm.scheduledCount) { queueOpen = true }
                                vm.replyTo?.let { r ->
                                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.AutoMirrored.Rounded.Reply, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            if (r.senderId == meId) Text("You", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                                            else xdchat.core.ui.UserName(c.peer, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, small = true)
                                            Text(Dm.preview(vm.payloads[r.id]), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        IconButton(onClick = { vm.replyTo = null }) { Icon(Icons.Rounded.Close, "Cancel reply") }
                                    }
                                }
                                if (editing != null) {
                                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Editing", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                        TextAction("Cancel", { editing = null; setText("") })
                                    }
                                }
                                AttachmentStrip(att, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
                                FormatBar(field, { field = it })
                                if (rec.phase == RecPhase.Preview) RecordPreview(rec, sending) { r ->
                                    sending = true
                                    scope.act(snack) {
                                        try {
                                            if (r.round) vm.sendRound(ctx, r.file, r.durationMs) else vm.sendVoice(ctx, r.file, r.durationMs, r.wave ?: List(48) { 3 })
                                            rec.sent()
                                        } finally { sending = false }
                                    }
                                } else
                                Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (rec.phase == RecPhase.Recording) RecordingInfo(rec)
                                    if (rec.phase != RecPhase.Recording) TextField(
                                        value = field,
                                        onValueChange = { if (it.text.length <= xdchat.core.Limits.MESSAGE) { field = it; vm.onTyping() } },
                                        placeholder = { Text("Message") },
                                        trailingIcon = {
                                            IconButton(onClick = { attachSheet = true }, enabled = !att.full && !sending && editing == null) {
                                                Icon(Icons.Rounded.AttachFile, "Attach")
                                            }
                                        },
                                        maxLines = 6,
                                        shape = RoundedCornerShape(24.dp),
                                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                        colors = TextFieldDefaults.colors(
                                            focusedIndicatorColor = Color.Transparent,
                                            unfocusedIndicatorColor = Color.Transparent,
                                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    // tap: voice <-> round video; hold: record; release: preview
                                    if (rec.phase == RecPhase.Recording || (text.isBlank() && att.items.isEmpty() && editing == null && !sending && !hideVoice)) {
                                        RecordButton(rec)
                                    } else
                                    SendButton(
                                        enabled = !sending && (text.isNotBlank() || (editing == null && att.items.isNotEmpty())) && text.length <= xdchat.core.Limits.MESSAGE,
                                        sending = sending,
                                        onClick = { doSend(null) },
                                        // hold to send later
                                        onLongClick = if (editing == null) ({ scheduling = true }) else null,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize()) {
        when {
            conv == null && vm.error != null -> ErrorBox(vm.error!!, Modifier.padding(pad)) { vm.load() }
            conv == null -> LoadingBox(Modifier.padding(pad).fillMaxSize())
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                reverseLayout = true,
                contentPadding = PaddingValues(
                    top = pad.calculateTopPadding() + 8.dp,
                    bottom = pad.calculateBottomPadding() + 8.dp,
                    start = 12.dp,
                    end = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(vm.pending, key = { "p-${it.localId}" }) { p ->
                    PendingBubble(p, onRetry = { vm.retryPending(p.localId) }, onDelete = { vm.removePending(p.localId) })
                }
                itemsIndexed(vm.messages, key = { _, it -> it.id }) { i, m ->
                    // newest first + reverse layout: show the date above the first message of each day
                    val older = vm.messages.getOrNull(i + 1)
                    Column {
                    if (if (older == null) vm.end else !xdchat.core.sameDay(older.createdAt, m.createdAt)) xdchat.core.ui.DateChip(m.createdAt)
                    androidx.compose.runtime.CompositionLocalProvider(LocalAudioQueue provides { mid -> vm.playAudio(ctx, mid) { id -> if (id == meId) "You" else conv.peer.name() } }) {
                    SelectableMessage(sel, m.id) {
                    Bubble(
                        app = app,
                        m = m,
                        payload = vm.payloads[m.id],
                        mine = m.senderId == meId,
                        read = m.id <= vm.peerRead,
                        onEdit = { editing = m; setText(vm.payloads[m.id]?.t ?: "") },
                        onReply = { vm.replyTo = m; editing = null },
                        onReact = { e -> vm.react(m, e) },
                        meId = meId ?: 0,
                        nameOf = { id -> if (id == meId) "You" else conv.peer.name() },
                        onOpenUser = nav::profile,
                        onForward = { forwardingDm = listOf(m) },
                        onOpenShare = { r -> when (r.type) { "post" -> nav.post(r.id); "story" -> r.a?.let(nav::stories); else -> nav.clip(r.id) } },
                        onDelete = { forAll -> scope.act(snack) { vm.delete(m, forAll) } },
                        selecting = sel.active,
                        onSelect = { sel.toggle(m.id) },
                    )
                    }
                    }
                    }
                }
                if (vm.end) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "End-to-end encrypted",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        // search over decrypted messages (E2E: only this device can read them); older pages load while searching
        if (searching && conv != null) {
            val q = query.trim()
            val hits = if (q.isEmpty()) emptyList() else vm.messages.mapNotNull { m ->
                val tx = vm.payloads[m.id]?.t ?: return@mapNotNull null
                if (!tx.contains(q, ignoreCase = true)) null
                else SearchHit(m.id, if (m.senderId == meId) "You" else conv.peer.name(), tx, m.createdAt)
            }
            ChatSearchResults(q, hits, busy = !vm.end, onOpen = { h ->
                searching = false; query = ""
                scope.launch { vm.messages.indexOfFirst { it.id == h.key }.takeIf { it >= 0 }?.let { list.animateScrollToItem(it) } }
            }, modifier = Modifier.padding(top = pad.calculateTopPadding()))
        }
        // date of what is on screen while scrolling
        xdchat.core.ui.FloatingDate(list, { k -> vm.messages.firstOrNull { it.id == k }?.createdAt },
            Modifier.align(Alignment.TopCenter).padding(top = pad.calculateTopPadding() + 8.dp),
            hasChip = { k ->
                val i = vm.messages.indexOfFirst { it.id == k }
                i >= 0 && vm.messages.getOrNull(i + 1).let { o -> if (o == null) vm.end else !xdchat.core.sameDay(o.createdAt, vm.messages[i].createdAt) }
            })
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(20.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    app: XdApp,
    m: Message,
    payload: DmPayload?,
    mine: Boolean,
    read: Boolean,
    onEdit: () -> Unit,
    onDelete: (Boolean) -> Unit,
    onOpenShare: (ShareRef) -> Unit,
    onReply: () -> Unit,
    onReact: (String) -> Unit,
    meId: Long,
    nameOf: (Long) -> String = { "" },
    onOpenUser: (Long) -> Unit = {},
    onForward: () -> Unit = {},
    selecting: Boolean = false,
    onSelect: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<Int?>(null) }
    val container = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(20.dp, 20.dp, if (mine) 6.dp else 20.dp, if (mine) 20.dp else 6.dp)

    // Map encrypted refs to server media rows (for expiry state) and decrypted local files.
    val voice = payload?.m.orEmpty().filter { it.kind == "voice" }
    val refs = payload?.m.orEmpty().filter { it.kind != "voice" && it.kind != "file" && it.kind != "round" }
    val roundFiles = payload?.m.orEmpty().filter { it.kind == "round" }.map { r ->
        val row = m.media.firstOrNull { it.id == r.id }
        produceState<File?>(null, r.id, row?.url) { value = row?.url?.let { url -> runCatching { Dm.file(app, ctx, r, url) }.getOrNull() } }
    }
    val fileRefs = payload?.m.orEmpty().filter { it.kind == "file" }
    val voiceFiles = voice.map { r ->
        val row = m.media.firstOrNull { it.id == r.id }
        r to produceState<File?>(null, r.id, row?.url) { value = row?.url?.let { url -> runCatching { Dm.file(app, ctx, r, url) }.getOrNull() } }
    }
    val rows = refs.map { r -> m.media.firstOrNull { it.id == r.id } ?: MediaItem(r.id, r.kind, expired = true) }
    val files = refs.mapIndexed { i, r ->
        val row = rows[i]
        produceState<File?>(null, r.id, row.url) {
            value = row.url?.let { url -> runCatching { Dm.file(app, ctx, r, url) }.getOrNull() }
        }
    }
    val items = rows.mapIndexed { i, row -> row.copy(width = refs[i].w, height = refs[i].h, kind = refs[i].kind) }

    xdchat.core.ui.SwipeToReply(onReply = onReply, modifier = Modifier.fillMaxWidth(), enabled = !selecting) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
    // inner box = the bubble itself, so the menu pops up next to it (not at the screen edge)
    Box {
    // tap = menu, long press (also on photos, cards and files inside) = select
    androidx.compose.runtime.CompositionLocalProvider(xdchat.core.ui.LocalLongPress provides onSelect) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .background(container)
                .combinedClickable(onClick = { menu = true }, onLongClick = onSelect)
                .padding(4.dp)
        ) {
            val t = when {
                payload == null -> "Unable to decrypt this message"
                else -> payload.t
            }
            xdchat.core.ui.BubbleLayout(top = { Column {
            payload?.f?.let { from ->
                Text("Forwarded from $from", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
            }
            if (items.isNotEmpty()) {
                MediaGrid(items, model = { item -> files[items.indexOf(item)].value }, onOpen = { viewer = it })
            }
            payload?.r?.let { r ->
                Row(
                    Modifier.padding(horizontal = 6.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                        .background(content.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Box(Modifier.width(3.dp).height(36.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(nameOf(r.from), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                        Text(r.text.ifBlank { "Message" }, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.8f))
                    }
                }
            }
            payload?.s?.let { ref -> SharedCard(ref) { onOpenShare(ref) } }
            fileRefs.forEach { r ->
                val row = m.media.firstOrNull { it.id == r.id }
                FileCard(r.n ?: "file", r.sz ?: row?.size ?: 0L, content, expired = row?.url == null, mediaId = r.id) {
                    Dm.file(app, ctx, r, row?.url ?: throw xdchat.core.ApiException(410, "File expired"))
                }
            }
            roundFiles.forEach { f -> RoundVideo(f.value?.let { android.net.Uri.fromFile(it).toString() }) }
            voiceFiles.forEach { (r, f) ->
                if (m.media.firstOrNull { it.id == r.id }?.expired != false && f.value == null) {
                    Text("Voice message unavailable", style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.7f), modifier = Modifier.padding(10.dp))
                } else VoiceBubble(f.value, r.d ?: 0L, r.wv ?: List(48) { 3 }, content)
            }
            } }, footer = {
            // text on the left, time pinned to the right edge of the bubble
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = if (t.isEmpty()) Arrangement.End else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                if (t.isNotEmpty()) {
                    xdchat.core.ui.ExpandableText(
                        if (payload == null) androidx.compose.ui.text.AnnotatedString(t) else xdchat.core.ui.linkify(t),
                        Modifier.weight(1f, fill = false),
                        collapsedLines = xdchat.core.ui.Collapse.MESSAGE,
                        color = if (payload == null) content.copy(alpha = 0.6f) else content,
                    )
                }
                Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (m.editedAt != null) "edited · " else "") + clockTime(m.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = content.copy(alpha = 0.7f),
                    )
                    if (mine) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            if (read) Icons.Rounded.DoneAll else Icons.Rounded.Done,
                            if (read) "Read" else "Sent",
                            tint = content.copy(alpha = if (read) 1f else 0.7f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            }, bottom = { Column {
            xdchat.core.ui.ReactionChips(
                m.reactions, meId, content,
                onToggle = { emoji, _ -> onReact(emoji) },
                onOpenUser = onOpenUser,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (rows.any { it.expired }) {
                Text(
                    MEDIA_EXPIRED_TEXT,
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            } })
        }
        }
        xdchat.core.ui.MessageMenu(menu, { menu = false }, onReact = { e -> menu = false; onReact(e) }) {
            MenuItem("Reply", Icons.AutoMirrored.Rounded.Reply) { menu = false; onReply() }
            if (payload != null) MenuItem("Forward", Icons.Rounded.Shortcut) { menu = false; onForward() }
            if (!payload?.t.isNullOrEmpty()) MenuItem("Copy", Icons.Rounded.ContentCopy) { menu = false; ctx.copyText(payload!!.t) }
            if (mine && payload != null) MenuItem("Edit", Icons.Rounded.Edit) { menu = false; onEdit() }
            MenuItem("Select", Icons.Rounded.CheckCircle) { menu = false; onSelect() }
            MenuItem("Delete", Icons.Rounded.Delete) { menu = false; confirmDelete = true }
        }
    }
    }
    }
    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete message?") },
            text = { Column {
                androidx.compose.material3.TextButton(onClick = { confirmDelete = false; onDelete(false) }, modifier = Modifier.fillMaxWidth()) { Text("Delete for me") }
                androidx.compose.material3.TextButton(
                    onClick = { confirmDelete = false; onDelete(true) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete for everyone") }
            } },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    viewer?.let { start ->
        MediaViewer(items.mapIndexed { i, it -> ViewerItem(files[i].value?.let { f -> if (it.kind == "video") android.net.Uri.fromFile(f).toString() else f }, it.kind == "video") }, start) { viewer = null }
    }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit) = xdchat.core.ui.TextAction(text, onClick)

@Suppress("unused")
private val unusedShape = CircleShape

@Composable
fun DeleteChatDialog(saved: Boolean, onDismiss: () -> Unit, onDelete: (forAll: Boolean) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete chat?") },
        text = { Column {
            androidx.compose.material3.TextButton(onClick = { onDismiss(); onDelete(false) }, modifier = Modifier.fillMaxWidth()) { Text("Delete for me") }
            if (!saved) androidx.compose.material3.TextButton(
                onClick = { onDismiss(); onDelete(true) },
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete for both") }
        } },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
/** Clear history (the chat stays in the list). [peer] null = Saved messages (only "for me"). */
@Composable
fun ClearHistoryDialog(peer: String?, onDismiss: () -> Unit, onClear: (forAll: Boolean) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear history?") },
        text = { Column {
            Text("All messages in this chat will be removed. The chat stays in your list.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp))
            androidx.compose.material3.TextButton(onClick = { onDismiss(); onClear(false) }, modifier = Modifier.fillMaxWidth()) { Text("Clear for me") }
            if (peer != null) androidx.compose.material3.TextButton(
                onClick = { onDismiss(); onClear(true) },
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Clear for me and $peer") }
        } },
        confirmButton = {},
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}