package com.sdgb.shared

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/* ─────────────────────────── 数据模型 ─────────────────────────── */

/** 一个舞萌账号。手机与电脑端共用同一份 JSON 形状。 */
data class AccountDto(
    val localId: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val name: String = "",
    val rating: Int = 0,
    val playCount: Int = 0,
    val iconId: Int = 0,
    val accessCode: String = "",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("localId", localId)
        put("userId", userId)
        put("name", name)
        put("rating", rating)
        put("playCount", playCount)
        put("iconId", iconId)
        put("accessCode", accessCode)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun from(o: JSONObject) = AccountDto(
            localId = o.optString("localId", UUID.randomUUID().toString()),
            userId = o.optString("userId"),
            name = o.optString("name"),
            rating = o.optInt("rating"),
            playCount = o.optInt("playCount"),
            iconId = o.optInt("iconId"),
            accessCode = o.optString("accessCode"),
            updatedAt = o.optLong("updatedAt")
        )
    }
}

data class ScoreDto(
    val musicId: Int = 0,
    val name: String = "",
    val level: Int = 0,
    val achievement: Int = 0,
    val dxScore: Int = 0,
    val comboStatus: Int = 0,
    val syncStatus: Int = 0,
    val playedAt: String = ""
) {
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
        fun from(o: JSONObject) = ScoreDto(
            musicId = o.optInt("musicId"),
            name = o.optString("name"),
            level = o.optInt("level"),
            achievement = o.optInt("achievement"),
            dxScore = o.optInt("dxScore"),
            comboStatus = o.optInt("comboStatus"),
            syncStatus = o.optInt("syncStatus"),
            playedAt = o.optString("playedAt")
        )
    }
}

data class FavoriteDto(
    val kind: Int = 0,
    val itemId: Int = 0,
    val name: String = "",
    val owned: Boolean = true
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("kind", kind)
        put("itemId", itemId)
        put("name", name)
        put("owned", owned)
    }

    companion object {
        fun from(o: JSONObject) = FavoriteDto(
            kind = o.optInt("kind"),
            itemId = o.optInt("itemId"),
            name = o.optString("name"),
            owned = o.optBoolean("owned", true)
        )
    }
}

/** 电脑端下发给手机的指令。 */
data class CommandDto(
    val id: Long = 0,
    val type: String = "",
    val payload: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val done: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("payload", payload)
        put("createdAt", createdAt)
        put("done", done)
    }

    companion object {
        fun from(o: JSONObject) = CommandDto(
            id = o.optLong("id"),
            type = o.optString("type"),
            payload = o.optString("payload"),
            createdAt = o.optLong("createdAt"),
            done = o.optBoolean("done")
        )
    }
}

/**
 * 外观设置。手机端把明暗模式与配色种子推给电脑端，
 * 电脑端据此切换自己的明暗与配色。
 */
data class ThemeDto(
    val mode: String = "system",
    val seed: String = "#6750A4",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("mode", mode)
        put("seed", seed)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun from(o: JSONObject) = ThemeDto(
            mode = o.optString("mode", "system"),
            seed = o.optString("seed", "#6750A4"),
            updatedAt = o.optLong("updatedAt")
        )
    }
}

/* ─────────────────────────── 用户与会话 ─────────────────────────── */

/** 注册用户。手机号或邮箱至少有一个。 */
data class UserDto(
    val localId: String = UUID.randomUUID().toString(),
    val phone: String = "",
    val email: String = "",
    val nickname: String = "",
    val passwordHash: String = "",
    val salt: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val verified: Boolean = true
) {
    /** 对外输出的安全视图，绝不带密码。 */
    fun toPublicJson(): JSONObject = JSONObject().apply {
        put("localId", localId)
        put("phone", maskPhone(phone))
        put("email", maskEmail(email))
        put("nickname", nickname)
        put("createdAt", createdAt)
        put("verified", verified)
    }

    fun toJson(): JSONObject = toPublicJson().apply {
        put("phoneRaw", phone)
        put("emailRaw", email)
        put("passwordHash", passwordHash)
        put("salt", salt)
    }

    companion object {
        fun from(o: JSONObject) = UserDto(
            localId = o.optString("localId", UUID.randomUUID().toString()),
            phone = o.optString("phoneRaw").ifBlank { o.optString("phone") },
            email = o.optString("emailRaw").ifBlank { o.optString("email") },
            nickname = o.optString("nickname"),
            passwordHash = o.optString("passwordHash"),
            salt = o.optString("salt"),
            createdAt = o.optLong("createdAt"),
            verified = o.optBoolean("verified", true)
        )
    }
}

data class SessionDto(
    val token: String = "",
    val userId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val lastSeen: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("token", token)
        put("userId", userId)
        put("createdAt", createdAt)
        put("lastSeen", lastSeen)
    }

    companion object {
        fun from(o: JSONObject) = SessionDto(
            token = o.optString("token"),
            userId = o.optString("userId"),
            createdAt = o.optLong("createdAt"),
            lastSeen = o.optLong("lastSeen")
        )
    }
}

data class CodeDto(
    val target: String = "",
    val code: String = "",
    val channel: String = "email",
    val purpose: String = "register",
    val expiresAt: Long = 0,
    val used: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("target", target)
        put("code", code)
        put("channel", channel)
        put("purpose", purpose)
        put("expiresAt", expiresAt)
        put("used", used)
    }

    companion object {
        fun from(o: JSONObject) = CodeDto(
            target = o.optString("target"),
            code = o.optString("code"),
            channel = o.optString("channel", "email"),
            purpose = o.optString("purpose", "register"),
            expiresAt = o.optLong("expiresAt"),
            used = o.optBoolean("used", false)
        )
    }
}

/** 邮件/短信发送配置，密钥只存在电脑上。 */
data class SenderConfig(
    val devMode: Boolean = true,
    val smtpHost: String = "",
    val smtpPort: Int = 465,
    val smtpUser: String = "",
    val smtpPassword: String = "",
    val smtpFrom: String = "",
    val smsProvider: String = "aliyun",
    val smsKeyId: String = "",
    val smsKeySecret: String = "",
    val smsSignName: String = "",
    val smsTemplateCode: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("devMode", devMode)
        put("smtpHost", smtpHost)
        put("smtpPort", smtpPort)
        put("smtpUser", smtpUser)
        put("smtpPassword", smtpPassword)
        put("smtpFrom", smtpFrom)
        put("smsProvider", smsProvider)
        put("smsKeyId", smsKeyId)
        put("smsKeySecret", smsKeySecret)
        put("smsSignName", smsSignName)
        put("smsTemplateCode", smsTemplateCode)
    }

    companion object {
        fun from(o: JSONObject) = SenderConfig(
            devMode = o.optBoolean("devMode", true),
            smtpHost = o.optString("smtpHost"),
            smtpPort = o.optInt("smtpPort", 465),
            smtpUser = o.optString("smtpUser"),
            smtpPassword = o.optString("smtpPassword"),
            smtpFrom = o.optString("smtpFrom"),
            smsProvider = o.optString("smsProvider", "aliyun"),
            smsKeyId = o.optString("smsKeyId"),
            smsKeySecret = o.optString("smsKeySecret"),
            smsSignName = o.optString("smsSignName"),
            smsTemplateCode = o.optString("smsTemplateCode")
        )
    }
}

fun maskPhone(phone: String): String =
    if (phone.length >= 7) phone.take(3) + "****" + phone.takeLast(4) else phone

fun maskEmail(email: String): String {
    val at = email.indexOf('@')
    if (at <= 0) return email
    val name = email.substring(0, at)
    val head = if (name.length <= 2) name.take(1) else name.take(2)
    return head + "***" + email.substring(at)
}

fun isPhone(target: String): Boolean = target.matches(Regex("^1[3-9]\\d{9}$"))

fun isEmail(target: String): Boolean =
    target.matches(Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"))

/* ─────────────────────────── 协议常量 ─────────────────────────── */

object Api {
    const val PING = "/api/ping"
    const val PAIR = "/api/pair"

    const val AUTH_CODE = "/api/auth/code"
    const val AUTH_REGISTER = "/api/auth/register"
    const val AUTH_LOGIN = "/api/auth/login"
    const val AUTH_ME = "/api/auth/me"
    const val AUTH_LOGOUT = "/api/auth/logout"

    const val THEME = "/api/theme"
    const val ACCOUNTS = "/api/accounts"
    const val ACCOUNT_DELETE = "/api/accounts/delete"
    const val SCORES = "/api/scores"
    const val FAVORITES = "/api/favorites"
    const val UPLOADS = "/api/uploads"
    const val COMMANDS = "/api/commands"

    /** 网关（mai-gateway）相关：状态、抓包列表、从抓包里解析出的账号资料。 */
    const val GATEWAY_STATUS = "/api/gateway/status"
    const val GATEWAY_ENTRIES = "/api/gateway/entries"
    const val GATEWAY_PROFILE = "/api/gateway/profile"
    const val GATEWAY_LOGIN = "/api/gateway/login"

    /** 机台扫码登号：手机端取二维码，网关凭 qrCode 兑换 userID + token。 */
    const val CHIME_QR = "/api/chime/qr"
    const val CHIME_RESOLVE = "/api/chime/resolve"

    /** 国服曲库：曲目 JSON（需登录）与封面代理（公开）。 */
    const val SONGS = "/api/songs"
    const val SONG_COVER = "/api/songs/cover"

    /** 曲目详情（落雪谱面数据，需登录）与高清封面代理（公开）。 */
    const val SONG_INFO = "/api/song/info"
    const val SONG_INFO_COVER = "/api/song/cover"

    /** Nearcade 机厅地图：附近店铺与店铺照片（电脑端代理，需登录）。 */
    const val NEARCADE_SHOPS = "/api/nearcade/shops"
    const val NEARCADE_SHOP_PHOTO = "/api/nearcade/photo"

    /** 成绩导入：落雪 OAuth 授权（需登录本服务）。 */
    const val OAUTH_LXNS_START = "/api/oauth/lxns/start"
    const val OAUTH_LXNS_EXCHANGE = "/api/oauth/lxns/exchange"
    const val LXNS_UPDATE = "/api/lxns/update"

    const val VERSION = "1.0.0"
}

object CmdType {
    /** 切换当前账号：payload = localId */
    const val SWITCH_ACCOUNT = "switch_account"

    /** 旧名，保留兼容：手机端发 change_account 时按 switch_account 处理。 */
    const val CHANGE_ACCOUNT = "change_account"

    /** 刷新账号资料：payload = localId */
    const val REFRESH_ACCOUNT = "refresh_account"

    /** 上传成绩：payload = 账号 localId */
    const val UPLOAD_SCORES = "upload_scores"

    /** 上传收藏品：payload = 账号 localId */
    const val UPLOAD_FAVORITES = "upload_favorites"

    /** 让手机端重新拉一次全部数据 */
    const val SYNC_ALL = "sync_all"
}

/* ─────────────────────────── JSON 小工具 ─────────────────────────── */

fun <T> List<T>.toJsonArray(conv: (T) -> JSONObject): JSONArray {
    val arr = JSONArray()
    forEach { arr.put(conv(it)) }
    return arr
}

fun parseArray(raw: String?, conv: (JSONObject) -> AccountDto): List<AccountDto> =
    runCatching {
        val arr = JSONArray(raw ?: "[]")
        (0 until arr.length()).map { conv(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

fun parseScores(raw: String?): List<ScoreDto> = runCatching {
    val arr = JSONArray(raw ?: "[]")
    (0 until arr.length()).map { ScoreDto.from(arr.getJSONObject(it)) }
}.getOrDefault(emptyList())

fun parseFavorites(raw: String?): List<FavoriteDto> = runCatching {
    val arr = JSONArray(raw ?: "[]")
    (0 until arr.length()).map { FavoriteDto.from(arr.getJSONObject(it)) }
}.getOrDefault(emptyList())

fun parseCommands(raw: String?): List<CommandDto> = runCatching {
    val arr = JSONArray(raw ?: "[]")
    (0 until arr.length()).map { CommandDto.from(arr.getJSONObject(it)) }
}.getOrDefault(emptyList())

fun parseAccounts(raw: String?): List<AccountDto> = runCatching {
    val arr = JSONArray(raw ?: "[]")
    (0 until arr.length()).map { AccountDto.from(arr.getJSONObject(it)) }
}.getOrDefault(emptyList())
