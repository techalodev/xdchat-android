package xdchat.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import xdchat.core.ChatInfo
import xdchat.core.Conversation
import xdchat.core.Ok
import xdchat.core.ServicePage
import xdchat.core.json
import xdchat.core.name
import xdchat.core.relativeTime
import xdchat.core.type
import xdchat.core.ui.Avatar
import xdchat.core.ui.ErrorBox
import xdchat.core.ui.LoadingBox
import xdchat.core.ui.MessageBox
import xdchat.core.ui.UserName
import xdchat.core.ui.userMessage

/** A row of the merged chat list. */
data class ChatEntry(val pinned: Boolean, val pinPos: Long, val time: String, val item: Any)

class ChatsVm(private val app: XdApp) : ViewModel() {
    val items = mutableStateListOf<Conversation>()
    var loaded by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var refreshing by mutableStateOf(false)
    val rooms = mutableStateListOf<ChatInfo>()
    /** The xdChat service chat (login codes, important notices). */
    var service by mutableStateOf<ServicePage?>(null)

    init {
        hydrateFromCache()
        load()
        viewModelScope.launch {
            app.realtime.events.collect {
                if (it.type in setOf("dm.message", "dm.read", "dm.delete", "dm.update", "ws.open", "user.banned", "profile.update", "dm.chat_deleted", "dm.cleared")) load()
                if (it.type.startsWith("chat.") && it.type !in setOf("chat.reaction", "chat.poll", "chat.comments")) loadRooms()
                if (it.type.startsWith("service.") || it.type == "ws.open") loadService()
            }
        }
    }

    private fun hydrateFromCache() {
        val uid = app.store.me.value?.id ?: return
        viewModelScope.launch {
            val cachedDms = app.cache.loadDms(uid)
            val cachedRooms = app.cache.loadRooms(uid)
            val cachedService = app.cache.loadService(uid)
            if (items.isEmpty() && cachedDms != null) items.addAll(cachedDms)
            if (rooms.isEmpty() && cachedRooms != null) rooms.addAll(cachedRooms)
            if (service == null && cachedService != null) service = cachedService
            if (cachedDms != null || cachedRooms != null) loaded = true
        }
    }

    fun loadService() {
        val uid = app.store.me.value?.id
        viewModelScope.launch {
            runCatching { app.api.get<ServicePage>("/me/service") }.onSuccess {
                service = it
                if (uid != null) app.cache.saveService(uid, it)
            }
        }
    }

    fun loadRooms() {
        val uid = app.store.me.value?.id
        viewModelScope.launch {
            runCatching { app.api.get<List<ChatInfo>>("/chats") }.onSuccess {
                rooms.clear()
                rooms.addAll(it)
                if (uid != null) app.cache.saveRooms(uid, it)
            }
        }
    }

    fun roomFlag(c: ChatInfo, name: String, value: Boolean) {
        viewModelScope.launch {
            runCatching {
                when (name) {
                    "leave" -> app.api.post<Ok>("/chats/${c.id}/leave")
                    else -> app.api.post<kotlinx.serialization.json.JsonObject>("/chats/${c.id}/$name", json("value" to value))
                }
            }
            loadRooms()
        }
    }

    fun load(pull: Boolean = false) {
        val uid = app.store.me.value?.id
        refreshing = pull
        loadRooms()
        loadService()
        viewModelScope.launch {
            try {
                val list: List<Conversation> = app.api.get("/dm")
                items.clear()
                items.addAll(list)
                error = null
                if (uid != null) app.cache.saveDms(uid, list)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (items.isEmpty()) error = e.userMessage()
            }
            loaded = true
            refreshing = false
        }
    }

    /** Saves the order of pinned chats (top first), optimistic. */
    fun savePinOrder(order: List<PinnedRow>) {
        order.forEachIndexed { pos, r ->
            if (r.kind == "dm") items.indexOfFirst { it.id == r.id }.takeIf { it >= 0 }?.let { items[it] = items[it].copy(pinPos = pos.toLong()) }
            else rooms.indexOfFirst { it.id == r.id }.takeIf { it >= 0 }?.let { rooms[it] = rooms[it].copy(me = rooms[it].me.copy(pinPos = pos.toLong())) }
        }
        viewModelScope.launch {
            runCatching { app.api.put<Ok>("/pins", json("items" to order.map { json("kind" to it.kind, "id" to it.id) })) }
            load()
        }
    }

    fun flag(c: Conversation, name: String, value: Boolean) {
        viewModelScope.launch {
            runCatching {
                when (name) {
                    "delete_me" -> app.api.delete<Ok>("/dm/${c.id}?scope=me")
                    "delete_all" -> app.api.delete<Ok>("/dm/${c.id}?scope=all")
                    "clear_me" -> app.api.post<Ok>("/dm/${c.id}/clear?scope=me")
                    "clear_all" -> app.api.post<Ok>("/dm/${c.id}/clear?scope=all")
                    else -> app.api.post<Conversation>("/dm/${c.id}/$name", json("value" to value))
                }
            }
            load()
        }
    }
}

@Composable
fun ChatsScreen(nav: Nav) {
    val app = LocalContext.current.xd
    val vm: ChatsVm = viewModel { ChatsVm(app) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var newMenu by remember { mutableStateOf(false) }
    val connected by app.realtime.connected.collectAsState()
    val drafts by app.cache.drafts.collectAsState()
    val meId = currentMe()?.id
    Scaffold(topBar = {
        Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
            TopAppBar(title = {
                Column {
                    Text("Messages")
                    if (!connected) {
                        Text(
                            "Connecting…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }, actions = {
                IconButton(onClick = { vm.load(pull = true) }) { Icon(Icons.Rounded.Refresh, "Refresh") }
                Box {
                    IconButton(onClick = { newMenu = true }) { Icon(Icons.Rounded.Edit, "New") }
                    DropdownMenu(newMenu, { newMenu = false }) {
                        if (LocalContext.current.xd.flags.collectAsState().value.newChats) {
                            MenuItem("New group", Icons.Rounded.Groups) { newMenu = false; nav.newChat("group") }
                            MenuItem("New channel", Icons.Rounded.Campaign) { newMenu = false; nav.newChat("channel") }
                        }
                    }
                }
            })
            Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "All", "chats" to "Chats", "groups" to "Groups", "channels" to "Channels").forEach { (k, l) ->
                    FilterChip(filter == k, { filter = k }, label = { Text(l) })
                }
            }
        }
    }) { pad ->
        // one list for private chats, groups and channels; pinned first (in your order), then by last activity
        val entries = buildList {
            if (filter == "all" || filter == "chats") vm.items.forEach { add(ChatEntry(it.pinned, it.pinPos, it.lastMessage?.createdAt ?: "", it)) }
            vm.rooms.filter { r -> filter == "all" || (filter == "groups" && !r.channel) || (filter == "channels" && r.channel) }
                .forEach { add(ChatEntry(it.me.pinned, it.me.pinPos, it.lastMessage?.createdAt ?: "", it)) }
        }.sortedWith(compareByDescending<ChatEntry> { it.pinned }.thenBy { if (it.pinned) it.pinPos else 0L }.thenByDescending { it.time })
        var reordering by remember { mutableStateOf(false) }
        // the order is one list across chats, groups and channels, so always reorder all pins (not just the filtered tab)
        if (reordering) ReorderPinsSheet(
            (vm.items.filter { it.pinned }.map { ChatEntry(true, it.pinPos, it.lastMessage?.createdAt ?: "", it) } +
                vm.rooms.filter { it.me.pinned }.map { ChatEntry(true, it.me.pinPos, it.lastMessage?.createdAt ?: "", it) })
                .sortedWith(compareBy<ChatEntry> { it.pinPos }.thenByDescending { it.time })
                .map { e ->
                    when (val x = e.item) {
                        is Conversation -> PinnedRow("d${x.id}", "dm", x.id, if (x.saved) "Saved messages" else x.peer.name()) {
                            if (x.saved) SavedAvatar(40.dp) else Avatar(x.peer.avatar, 40.dp)
                        }
                        is ChatInfo -> PinnedRow("r${x.id}", "chat", x.id, x.title) { ChatAvatar(x.avatar, x.channel, 40.dp) }
                        else -> error("unknown")
                    }
                },
            onSave = { order -> vm.savePinOrder(order) },
            onDismiss = { reordering = false },
        )
        xdchat.core.ui.RefreshBox(vm.refreshing, { vm.load(pull = true) }, indicatorTop = pad.calculateTopPadding()) {
            when {
                !vm.loaded -> LoadingBox(Modifier.padding(pad).fillMaxSize())
                vm.error != null && entries.isEmpty() -> xdchat.core.ui.ScrollFill(Modifier.padding(pad)) { ErrorBox(vm.error!!) { vm.load(pull = true) } }
                // the xdChat chat is always there in All / Chats, so the list is never empty there
                entries.isEmpty() && filter != "all" && filter != "chats" -> xdchat.core.ui.ScrollFill(Modifier.padding(pad)) {
                    MessageBox(
                        Icons.Outlined.ChatBubbleOutline,
                        when (filter) { "groups" -> "No groups yet"; "channels" -> "No channels yet"; else -> "No messages yet" },
                        text = if (filter == "chats" || filter == "all") "Start a chat from someone's profile" else "Create one with the pencil button or find one in search",
                    )
                }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = 96.dp)) {
                    // the xdChat chat (security alerts) is always on top, above pinned chats, even while empty
                    if (filter == "all" || filter == "chats") item(key = "service") { ServiceRow(vm.service ?: ServicePage()) { nav.service() } }
                    if (entries.isEmpty()) item(key = "empty") {
                        MessageBox(
                            Icons.Outlined.ChatBubbleOutline,
                            "No messages yet",
                            Modifier.fillMaxWidth().padding(top = 48.dp),
                            text = "Start a chat from someone's profile",
                        )
                    }
                    val canReorder = vm.items.count { it.pinned } + vm.rooms.count { it.me.pinned } > 1
                    items(entries, key = { e -> (e.item as? Conversation)?.let { "d${it.id}" } ?: "r${(e.item as ChatInfo).id}" }) { e ->
                        when (val x = e.item) {
                            is Conversation -> {
                                val draft = meId?.let { drafts[app.cache.dmDraftKey(it, x.id)] }
                                ChatRow(app, x, draft, canReorder, onReorder = { reordering = true }, onFlag = { name, v -> vm.flag(x, name, v) }) { nav.chat(x.id) }
                            }
                            is ChatInfo -> {
                                val draft = meId?.let { drafts[app.cache.roomDraftKey(it, x.id)] }
                                RoomRow(x, draft, canReorder, onReorder = { reordering = true }, onFlag = { name, v -> vm.roomFlag(x, name, v) }) { nav.room(x.id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftOrPreview(draft: String?, preview: String, unread: Int) {
    if (!draft.isNullOrBlank()) {
        val err = MaterialTheme.colorScheme.error
        val onSurface = MaterialTheme.colorScheme.onSurfaceVariant
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = err, fontWeight = FontWeight.Medium)) { append("Draft: ") }
                withStyle(SpanStyle(color = onSurface)) { append(draft.replace('\n', ' ')) }
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        Text(
            preview,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (unread > 0) FontWeight.SemiBold else null,
            color = if (unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RoomRow(c: ChatInfo, draft: String?, canReorder: Boolean, onReorder: () -> Unit, onFlag: (String, Boolean) -> Unit, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val last = c.lastMessage
    val preview = when {
        last == null -> if (c.channel) "Channel created" else "Group created"
        c.channel || last.sender == null -> last.preview()
        last.mine -> "You: ${last.preview()}"
        else -> "${last.sender!!.name()}: ${last.preview()}"
    }
    ListItem(
        leadingContent = { ChatAvatar(c.avatar, c.channel, 52.dp) },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (c.channel) Icons.Rounded.Campaign else Icons.Rounded.Groups, null, Modifier.padding(end = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                xdchat.core.ui.VerifiedTitle(c.title, c.verified, Modifier.weight(1f, fill = false))
                if (c.me.muted) Icon(Icons.Rounded.NotificationsOff, "Muted", Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.me.pinned) Icon(Icons.Rounded.PushPin, "Pinned", Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (menu) ChatActionsSheet(
                header = {
                    ListItem(
                        leadingContent = { ChatAvatar(c.avatar, c.channel, 44.dp) },
                        headlineContent = { Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(xdchat.core.memberLabel(c.memberCount, c.channel)) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                },
                actions = listOfNotNull(
                    ChatAction(if (c.me.pinned) "Unpin" else "Pin", Icons.Rounded.PushPin) { onFlag("pin", !c.me.pinned) },
                    if (c.me.pinned && canReorder) ChatAction("Reorder pinned", Icons.Rounded.SwapVert, run = onReorder) else null,
                    ChatAction(if (c.me.muted) "Unmute" else "Mute", if (c.me.muted) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff) { onFlag("mute", !c.me.muted) },
                    if (c.me.role != "owner") ChatAction(if (c.channel) "Leave channel" else "Leave group", Icons.AutoMirrored.Rounded.Logout, destructive = true) { onFlag("leave", true) } else null,
                ),
                onDismiss = { menu = false },
            )
        },
        supportingContent = { DraftOrPreview(draft, preview, c.unread) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(xdchat.core.listTime(last?.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.unread > 0) {
                    Spacer(Modifier.height(6.dp))
                    Badge(containerColor = if (c.me.muted) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary) {
                        Text(if (c.unread > 99) "99+" else "${c.unread}")
                    }
                }
            }
        },
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = { menu = true }),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(app: XdApp, c: Conversation, draft: String?, canReorder: Boolean, onReorder: () -> Unit, onFlag: (String, Boolean) -> Unit, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var deleteAsk by remember { mutableStateOf(false) }
    var clearAsk by remember { mutableStateOf(false) }
    val preview = remember(c.lastMessage?.id, c.lastMessage?.editedAt) {
        c.lastMessage?.let { m ->
            val text = Dm.preview(Dm.decode(Dm.key(app, c), m.body))
            if (m.senderId == app.store.me.value?.id) "You: $text" else text
        } ?: ""
    }
    ListItem(
        leadingContent = {
            if (c.saved) SavedAvatar(52.dp) else Box {
                Avatar(c.peer.avatar, 52.dp)
                if (c.peer.online) OnlineDot(Modifier.align(Alignment.BottomEnd))
            }
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c.saved) Text("Saved messages", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                else UserName(c.peer, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
                if (c.muted) Icon(Icons.Rounded.NotificationsOff, "Muted", Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.pinned) Icon(Icons.Rounded.PushPin, "Pinned", Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (menu) ChatActionsSheet(
                header = {
                    ListItem(
                        leadingContent = { if (c.saved) SavedAvatar(44.dp) else Avatar(c.peer.avatar, 44.dp) },
                        headlineContent = { if (c.saved) Text("Saved messages") else UserName(c.peer) },
                        supportingContent = { if (!c.saved) Text("@${c.peer.handle}", maxLines = 1) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                },
                actions = listOfNotNull(
                    ChatAction(if (c.pinned) "Unpin" else "Pin", Icons.Rounded.PushPin) { onFlag("pin", !c.pinned) },
                    if (c.pinned && canReorder) ChatAction("Reorder pinned", Icons.Rounded.SwapVert, run = onReorder) else null,
                    if (!c.saved) ChatAction(if (c.muted) "Unmute" else "Mute", if (c.muted) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff) { onFlag("mute", !c.muted) } else null,
                    ChatAction("Clear history", Icons.Rounded.CleaningServices, destructive = true) { clearAsk = true },
                    ChatAction("Delete chat", Icons.Rounded.Delete, destructive = true) { deleteAsk = true },
                ),
                onDismiss = { menu = false },
            )
            if (deleteAsk) DeleteChatDialog(saved = c.saved, onDismiss = { deleteAsk = false }) { forAll -> onFlag(if (forAll) "delete_all" else "delete_me", true) }
            if (clearAsk) ClearHistoryDialog(peer = if (c.saved) null else c.peer.name(), onDismiss = { clearAsk = false }) { forAll -> onFlag(if (forAll) "clear_all" else "clear_me", true) }
        },
        supportingContent = { DraftOrPreview(draft, preview, c.unread) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(xdchat.core.listTime(c.lastMessage?.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.unread > 0) {
                    Spacer(Modifier.height(6.dp))
                    Badge(containerColor = if (c.muted) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary) { Text(if (c.unread > 99) "99+" else "${c.unread}") }
                }
            }
        },
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = { menu = true }),
    )
}

@Composable
fun SavedAvatar(size: androidx.compose.ui.unit.Dp) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Bookmark, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(size * 0.5f))
        }
    }
}

@Composable
fun OnlineDot(modifier: Modifier = Modifier) {
    Box(
        modifier.size(14.dp).background(MaterialTheme.colorScheme.background, CircleShape).padding(2.dp)
            .background(Color(0xFF4CAF50), CircleShape)
    )
}

fun presenceText(online: Boolean, lastSeen: String?): String? = when {
    online -> "online"
    lastSeen != null -> "last seen ${relativeTime(lastSeen)}${if (xdchat.core.DisplayPrefs.absoluteTime) "" else " ago"}".replace("now ago", "just now")
    else -> null
}
