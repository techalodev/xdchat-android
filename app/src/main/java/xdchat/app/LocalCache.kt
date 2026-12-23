package xdchat.app

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import xdchat.core.ChatInfo
import xdchat.core.ChatMsg
import xdchat.core.Conversation
import xdchat.core.JsonX
import xdchat.core.Message
import xdchat.core.ServicePage
import java.io.File

/**
 * Lightweight per-account disk cache (chat lists + recent messages) and persistent message drafts.
 * DM messages are cached in their server-provided E2E-encrypted form and decrypted only in memory.
 */
class LocalCache(private val context: Context) {
    private val draftPrefs = context.getSharedPreferences("drafts", Context.MODE_PRIVATE)
    private val _drafts = MutableStateFlow(loadAllDrafts())
    val drafts: StateFlow<Map<String, String>> = _drafts.asStateFlow()

    private fun loadAllDrafts(): Map<String, String> =
        draftPrefs.all.entries.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotBlank() }?.let { k to it } }.toMap()

    fun dmDraftKey(uid: Long, cid: Long) = "$uid:dm:$cid"
    fun roomDraftKey(uid: Long, cid: Long) = "$uid:room:$cid"

    fun draftDm(uid: Long?, cid: Long): String = if (uid == null) "" else _drafts.value[dmDraftKey(uid, cid)].orEmpty()
    fun draftRoom(uid: Long?, cid: Long): String = if (uid == null) "" else _drafts.value[roomDraftKey(uid, cid)].orEmpty()

    fun saveDraftDm(uid: Long?, cid: Long, text: String) {
        if (uid == null) return
        saveDraftKey(dmDraftKey(uid, cid), text)
    }

    fun saveDraftRoom(uid: Long?, cid: Long, text: String) {
        if (uid == null) return
        saveDraftKey(roomDraftKey(uid, cid), text)
    }

    private fun saveDraftKey(key: String, text: String) {
        val clean = if (text.isBlank()) "" else text
        val cur = _drafts.value[key].orEmpty()
        if (cur == clean) return
        draftPrefs.edit {
            if (clean.isEmpty()) remove(key) else putString(key, clean)
        }
        val next = _drafts.value.toMutableMap()
        if (clean.isEmpty()) next.remove(key) else next[key] = clean
        _drafts.value = next
    }

    private fun dir(uid: Long): File = File(context.cacheDir, "xd_cache_$uid")

    private suspend fun <T> writeJson(uid: Long, name: String, ser: KSerializer<T>, value: T) =
        withContext(Dispatchers.IO) {
            runCatching {
                val d = dir(uid).apply { mkdirs() }
                val tmp = File(d, "$name.tmp")
                tmp.writeText(JsonX.encodeToString(ser, value))
                tmp.renameTo(File(d, name))
            }
        }

    private suspend fun <T> readJson(uid: Long, name: String, ser: KSerializer<T>): T? =
        withContext(Dispatchers.IO) {
            runCatching {
                val f = File(dir(uid), name)
                if (!f.exists()) return@runCatching null
                JsonX.decodeFromString(ser, f.readText())
            }.getOrNull()
        }

    suspend fun saveDms(uid: Long, list: List<Conversation>) = writeJson(uid, "dms.json", ListSerializer(Conversation.serializer()), list)
    suspend fun loadDms(uid: Long): List<Conversation>? = readJson(uid, "dms.json", ListSerializer(Conversation.serializer()))

    suspend fun saveRooms(uid: Long, list: List<ChatInfo>) = writeJson(uid, "rooms.json", ListSerializer(ChatInfo.serializer()), list)
    suspend fun loadRooms(uid: Long): List<ChatInfo>? = readJson(uid, "rooms.json", ListSerializer(ChatInfo.serializer()))

    suspend fun saveService(uid: Long, page: ServicePage) = writeJson(uid, "service.json", ServicePage.serializer(), page)
    suspend fun loadService(uid: Long): ServicePage? = readJson(uid, "service.json", ServicePage.serializer())

    suspend fun saveDmMessages(uid: Long, cid: Long, list: List<Message>) =
        writeJson(uid, "dm_$cid.json", ListSerializer(Message.serializer()), list.take(50))

    suspend fun loadDmMessages(uid: Long, cid: Long): List<Message>? =
        readJson(uid, "dm_$cid.json", ListSerializer(Message.serializer()))

    suspend fun saveRoomMessages(uid: Long, cid: Long, list: List<ChatMsg>) =
        writeJson(uid, "room_$cid.json", ListSerializer(ChatMsg.serializer()), list.take(50))

    suspend fun loadRoomMessages(uid: Long, cid: Long): List<ChatMsg>? =
        readJson(uid, "room_$cid.json", ListSerializer(ChatMsg.serializer()))

    fun clearAccount(uid: Long) {
        val prefix = "$uid:"
        draftPrefs.edit {
            draftPrefs.all.keys.filter { it.startsWith(prefix) }.forEach { remove(it) }
        }
        _drafts.value = _drafts.value.filterKeys { !it.startsWith(prefix) }
        runCatching { dir(uid).deleteRecursively() }
    }
}
