package com.sdgb.toolbox.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 难度档位名称。 */
val DIFFICULTY_NAMES = listOf("Basic", "Advanced", "Expert", "Master", "Re:Master")

fun diffName(level: Int): String =
    DIFFICULTY_NAMES.getOrElse(level) { "难度 ${level + 1}" }

/** 一个字面难度标签（A/B/C/D/E）。 */
fun diffLetter(level: Int): String =
    listOf("A", "B", "C", "D", "E").getOrElse(level) { "?" }

/** 一个已绑定的舞萌账号。 */
data class MaiAccount(
    val localId: String = UUID.randomUUID().toString(),
    val userId: String,
    val name: String,
    val rating: Int = 0,
    val playCount: Int = 0,
    val iconId: Int = 0,
    /** 落雪名牌（背景板）ID，主页账号卡拿它当背景。 */
    val plateId: Int = 0,
    val accessCode: String = "",
    /** 落雪 OAuth 的 refresh_token，用来免授权更新；属于隐私凭据，只存本机。 */
    val refreshToken: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("localId", localId)
        put("userId", userId)
        put("name", name)
        put("rating", rating)
        put("playCount", playCount)
        put("iconId", iconId)
        put("plateId", plateId)
        put("accessCode", accessCode)
        put("refreshToken", refreshToken)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = MaiAccount(
            localId = o.optString("localId", UUID.randomUUID().toString()),
            userId = o.optString("userId", ""),
            name = o.optString("name", ""),
            rating = o.optInt("rating", 0),
            playCount = o.optInt("playCount", 0),
            iconId = o.optInt("iconId", 0),
            plateId = o.optInt("plateId", 0),
            accessCode = o.optString("accessCode", ""),
            refreshToken = o.optString("refreshToken", ""),
            updatedAt = o.optLong("updatedAt", 0L)
        )
    }
}

/** Nearcade 上的一家机厅。坐标是 GCJ02，和高德瓦片对齐。 */
data class NearbyShop(
    val id: Int,
    val name: String,
    val address: String,
    val region: String,
    val lat: Double,
    val lng: Double,
    val distanceKm: Double,
    val machines: Int,
    val open: Boolean,
    val games: List<String>,
    val comment: String = ""
)

/** 内网穿透的固定入口：App 的服务器地址始终以它为准，避免旧值残留导致连不上。 */
const val DESKTOP_SERVER_URL = "https://knew-bug-standings-answered.trycloudflare.com"

/** 电脑端连接配置。 */
data class PcConfig(
    val baseUrl: String = DESKTOP_SERVER_URL,
    val token: String = "",
    val placeId: String = "5305",
    val clientId: String = "A63E01F4233"
) {
    val connected: Boolean get() = baseUrl.isNotBlank() && token.isNotBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("baseUrl", baseUrl)
        put("token", token)
        put("placeId", placeId)
        put("clientId", clientId)
    }

    companion object {
        fun fromJson(o: JSONObject) = PcConfig(
            baseUrl = o.optString("baseUrl", DESKTOP_SERVER_URL),
            token = o.optString("token", ""),
            placeId = o.optString("placeId", "5305"),
            clientId = o.optString("clientId", "A63E01F4233")
        )
    }
}

/** 一首歌的成绩。 */
data class SongScore(
    val musicId: Int,
    val name: String,
    val level: Int,
    val achievement: Int,
    val dxScore: Int = 0,
    val comboStatus: Int = 0,
    val syncStatus: Int = 0,
    val playedAt: String = ""
) {
    val achievementText: String
        get() = if (achievement <= 0) "尚未游玩"
        else String.format("%.4f%%", achievement / 10000.0)

    val rankText: String
        get() = when {
            achievement <= 0 -> "—"
            achievement >= 1005000 -> "SSS+"
            achievement >= 1000000 -> "SSS"
            achievement >= 995000 -> "SS"
            achievement >= 990000 -> "S+"
            achievement >= 975000 -> "S"
            achievement >= 950000 -> "AAA"
            achievement >= 925000 -> "AA"
            achievement >= 900000 -> "A"
            achievement >= 800000 -> "B"
            achievement >= 700000 -> "C"
            else -> "D"
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("musicId", musicId)
        put("name", name)
        put("level", level)
        put("achievement", achievement)
        put("dxScore", dxScore)
        put("comboStatus", comboStatus)
        put("syncStatus", syncStatus)
        put("playedAt", playedAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = SongScore(
            musicId = o.optInt("musicId"),
            name = o.optString("name", ""),
            level = o.optInt("level"),
            achievement = o.optInt("achievement"),
            dxScore = o.optInt("dxScore"),
            comboStatus = o.optInt("comboStatus"),
            syncStatus = o.optInt("syncStatus"),
            playedAt = o.optString("playedAt", "")
        )
    }
}

/** 待上传的单曲记录。 */
data class UploadTrack(
    val musicId: Int,
    val level: Int,
    val achievement: Int,
    val dxScore: Int = 0,
    val comboStatus: Int = 0,
    val syncStatus: Int = 0,
    val isClear: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("musicId", musicId)
        put("level", level)
        put("achievement", achievement)
        put("dxScore", dxScore)
        put("comboStatus", comboStatus)
        put("syncStatus", syncStatus)
        put("isClear", isClear)
    }
}

/** 上传历史记录，用于失败重试与审计。 */
data class UploadRecord(
    val id: String = UUID.randomUUID().toString(),
    val accountName: String,
    val trackCount: Int,
    val success: Boolean,
    val message: String,
    val at: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("accountName", accountName)
        put("trackCount", trackCount)
        put("success", success)
        put("message", message)
        put("at", at)
    }

    companion object {
        fun fromJson(o: JSONObject) = UploadRecord(
            id = o.optString("id", UUID.randomUUID().toString()),
            accountName = o.optString("accountName", ""),
            trackCount = o.optInt("trackCount", 0),
            success = o.optBoolean("success", false),
            message = o.optString("message", ""),
            at = o.optLong("at", 0L)
        )
    }
}

/** 一台机厅记录（区域查询用）。 */
data class MachineHall(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val address: String = "",
    val area: String = "",
    val machineCount: Int = 1,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("address", address)
        put("area", area)
        put("machineCount", machineCount)
        put("note", note)
        put("createdAt", createdAt)
    }

    companion object {
        fun fromJson(o: JSONObject) = MachineHall(
            id = o.optString("id", UUID.randomUUID().toString()),
            name = o.optString("name", ""),
            address = o.optString("address", ""),
            area = o.optString("area", ""),
            machineCount = o.optInt("machineCount", 1),
            note = o.optString("note", ""),
            createdAt = o.optLong("createdAt", 0L)
        )
    }
}

/** 收藏品条目。 */
data class FavoriteItem(
    val kind: Int,
    val itemId: Int,
    val name: String,
    val owned: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind)
        put("itemId", itemId)
        put("name", name)
        put("owned", owned)
    }

    companion object {
        fun fromJson(o: JSONObject) = FavoriteItem(
            kind = o.optInt("kind"),
            itemId = o.optInt("itemId"),
            name = o.optString("name", ""),
            owned = o.optBoolean("owned", true)
        )
    }
}

/** 内部工具：JSON 数组与列表互转。 */
inline fun <T> List<T>.toJsonArray(crossinline conv: (T) -> JSONObject): JSONArray {
    val arr = JSONArray()
    forEach { arr.put(conv(it)) }
    return arr
}
