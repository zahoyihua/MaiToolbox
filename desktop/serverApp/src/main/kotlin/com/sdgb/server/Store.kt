package com.sdgb.server

import com.sdgb.shared.AccountDto
import com.sdgb.shared.CodeDto
import com.sdgb.shared.CommandDto
import com.sdgb.shared.FavoriteDto
import com.sdgb.shared.ScoreDto
import com.sdgb.shared.SenderConfig
import com.sdgb.shared.SessionDto
import com.sdgb.shared.ThemeDto
import com.sdgb.shared.UserDto
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 一次上传/接收的记录，用于审计。 */
data class TransferRecord(
    val id: String = UUID.randomUUID().toString(),
    val kind: String = "",
    val account: String = "",
    val count: Int = 0,
    val note: String = "",
    val at: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("kind", kind)
        put("account", account)
        put("count", count)
        put("note", note)
        put("at", at)
    }

    companion object {
        fun from(o: JSONObject) = TransferRecord(
            id = o.optString("id", UUID.randomUUID().toString()),
            kind = o.optString("kind"),
            account = o.optString("account"),
            count = o.optInt("count"),
            note = o.optString("note"),
            at = o.optLong("at")
        )
    }
}

/** 单个用户名下的业务数据。 */
data class UserData(
    var accounts: List<AccountDto> = emptyList(),
    var scores: List<ScoreDto> = emptyList(),
    var favorites: List<FavoriteDto> = emptyList(),
    var transfers: List<TransferRecord> = emptyList(),
    var commands: List<CommandDto> = emptyList(),
    var currentAccountId: String = "",
    var nextCommandId: Long = 1
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("accounts", JSONArray().also { arr -> accounts.forEach { arr.put(it.toJson()) } })
        put("scores", JSONArray().also { arr -> scores.forEach { arr.put(it.toJson()) } })
        put("favorites", JSONArray().also { arr -> favorites.forEach { arr.put(it.toJson()) } })
        put("transfers", JSONArray().also { arr -> transfers.forEach { arr.put(it.toJson()) } })
        put("commands", JSONArray().also { arr -> commands.forEach { arr.put(it.toJson()) } })
        put("currentAccountId", currentAccountId)
        put("nextCommandId", nextCommandId)
    }

    companion object {
        fun from(o: JSONObject): UserData {
            fun <T> list(key: String, conv: (JSONObject) -> T): List<T> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull {
                    runCatching { conv(arr.getJSONObject(it)) }.getOrNull()
                }
            }
            return UserData(
                accounts = list("accounts") { AccountDto.from(it) },
                scores = list("scores") { ScoreDto.from(it) },
                favorites = list("favorites") { FavoriteDto.from(it) },
                transfers = list("transfers") { TransferRecord.from(it) },
                commands = list("commands") { CommandDto.from(it) },
                currentAccountId = o.optString("currentAccountId"),
                nextCommandId = o.optLong("nextCommandId", 1)
            )
        }
    }
}

/** 电脑端全部持久化状态。 */
data class StoreData(
    var users: List<UserDto> = emptyList(),
    var sessions: List<SessionDto> = emptyList(),
    var codes: List<CodeDto> = emptyList(),
    var userData: Map<String, UserData> = emptyMap(),
    var sender: SenderConfig = SenderConfig(),
    var port: Int = 8737,
    var theme: ThemeDto = ThemeDto()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("users", JSONArray().also { arr -> users.forEach { arr.put(it.toJson()) } })
        put("sessions", JSONArray().also { arr -> sessions.forEach { arr.put(it.toJson()) } })
        put("codes", JSONArray().also { arr -> codes.forEach { arr.put(it.toJson()) } })
        put("userData", JSONObject().also { obj ->
            userData.forEach { (key, value) -> obj.put(key, value.toJson()) }
        })
        put("sender", sender.toJson())
        put("port", port)
        put("theme", theme.toJson())
    }

    companion object {
        fun from(o: JSONObject): StoreData {
            fun <T> list(key: String, conv: (JSONObject) -> T): List<T> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull {
                    runCatching { conv(arr.getJSONObject(it)) }.getOrNull()
                }
            }
            val map = runCatching {
                val obj = o.optJSONObject("userData") ?: JSONObject()
                obj.keys().asSequence().associateWith { key ->
                    UserData.from(obj.optJSONObject(key) ?: JSONObject())
                }
            }.getOrDefault(emptyMap())
            return StoreData(
                users = list("users") { UserDto.from(it) },
                sessions = list("sessions") { SessionDto.from(it) },
                codes = list("codes") { CodeDto.from(it) },
                userData = map,
                sender = o.optJSONObject("sender")?.let { SenderConfig.from(it) } ?: SenderConfig(),
                port = o.optInt("port", 8737),
                theme = o.optJSONObject("theme")?.let { ThemeDto.from(it) } ?: ThemeDto()
            )
        }
    }
}

/**
 * 状态读写。落盘方式由 [MaiStorage] 决定，
 * 换成外部数据库时只替换实现，这里和上层都不用改。
 */
class DesktopStore(private val storage: MaiStorage = JsonFileStorage()) {
    private val lock = Any()
    private var dirty = false

    var data: StoreData = storage.load()
        private set

    init {
        save()
    }

    fun save() {
        synchronized(lock) {
            runCatching { storage.save(data) }
            dirty = false
        }
    }

    /** 只把内存里的改动落盘；没有改动就跳过。 */
    fun flushIfDirty() {
        synchronized(lock) {
            if (!dirty) return
            runCatching { storage.save(data) }
            dirty = false
        }
    }

    fun update(block: (StoreData) -> StoreData): StoreData {
        synchronized(lock) {
            data = block(data)
            runCatching { storage.save(data) }
            dirty = false
            return data
        }
    }

    /** 某个用户的数据，没有就建一份空的。 */
    fun dataOf(userId: String): UserData = data.userData[userId] ?: UserData()

    fun updateUserData(userId: String, block: (UserData) -> UserData) {
        update { current ->
            val existing = current.userData[userId] ?: UserData()
            current.copy(userData = current.userData + (userId to block(existing)))
        }
    }

    fun userOfToken(token: String): UserDto? {
        if (token.isBlank()) return null
        val session = data.sessions.firstOrNull { it.token == token } ?: return null
        return data.users.firstOrNull { it.localId == session.userId }
    }

    /** 只更新内存里的 lastSeen，由定时任务批量落盘，避免每个请求整库重写。 */
    fun touchSession(token: String) {
        synchronized(lock) {
            data = data.copy(
                sessions = data.sessions.map {
                    if (it.token == token) it.copy(lastSeen = System.currentTimeMillis()) else it
                }
            )
            dirty = true
        }
    }

    fun addCommand(userId: String, type: String, payload: String = ""): CommandDto {
        var created: CommandDto? = null
        updateUserData(userId) { userData ->
            val dto = CommandDto(id = userData.nextCommandId, type = type, payload = payload)
            created = dto
            userData.copy(
                commands = (listOf(dto) + userData.commands).take(200),
                nextCommandId = userData.nextCommandId + 1
            )
        }
        return created ?: CommandDto()
    }

    fun recordTransfer(userId: String, kind: String, account: String, count: Int, note: String = "") {
        updateUserData(userId) { userData ->
            userData.copy(
                transfers = (listOf(
                    TransferRecord(kind = kind, account = account, count = count, note = note)
                ) + userData.transfers).take(200)
            )
        }
    }
}
