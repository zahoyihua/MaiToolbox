package com.sdgb.toolbox.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 与电脑端（MaiDesktop）通信的客户端。
 * 全部接口走 Bearer Token；地址可以是局域网 IP，也可以是公网 HTTPS 域名。
 */
class PcClient {

    /* ─────────────────────────── 账号体系 ─────────────────────────── */

    /** 申请验证码，channel = sms / email。开发模式下会把验证码一起返回。 */
    suspend fun requestCode(
        baseUrl: String,
        target: String,
        channel: String,
        purpose: String = "register"
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("target", target)
            put("channel", channel)
            put("purpose", purpose)
        }
        return request(baseUrl, "/api/auth/code", "POST", null, body)
    }

    /** 注册并直接拿到会话令牌。 */
    suspend fun register(
        baseUrl: String,
        phone: String,
        email: String,
        password: String,
        code: String,
        nickname: String
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("phone", phone)
            put("email", email)
            put("password", password)
            put("code", code)
            put("nickname", nickname)
        }
        return request(baseUrl, "/api/auth/register", "POST", null, body)
    }

    suspend fun login(baseUrl: String, account: String, password: String): Result<JSONObject> {
        val body = JSONObject().apply {
            put("account", account)
            put("password", password)
        }
        return request(baseUrl, "/api/auth/login", "POST", null, body)
    }

    suspend fun me(baseUrl: String, token: String): Result<JSONObject> =
        request(baseUrl, "/api/auth/me", "GET", token, null)

    suspend fun logout(baseUrl: String, token: String): Result<JSONObject> =
        request(baseUrl, "/api/auth/logout", "POST", token, JSONObject())

    suspend fun ping(baseUrl: String): Result<JSONObject> =
        request(baseUrl, "/api/ping", "GET", null, null)

    suspend fun pushAccount(baseUrl: String, token: String, account: MaiAccount): Result<JSONObject> {
        val body = JSONObject().apply {
            put("account", account.toJson())
        }
        return request(baseUrl, "/api/accounts", "POST", token, body)
    }

    suspend fun pushScores(
        baseUrl: String,
        token: String,
        accountName: String,
        scores: List<SongScore>
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("account", accountName)
            put(
                "scores",
                JSONArray().also { arr -> scores.forEach { arr.put(it.toJson()) } }
            )
        }
        return request(baseUrl, "/api/scores", "POST", token, body)
    }

    suspend fun pushFavorites(
        baseUrl: String,
        token: String,
        accountName: String,
        favorites: List<FavoriteItem>
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("account", accountName)
            put(
                "favorites",
                JSONArray().also { arr -> favorites.forEach { arr.put(it.toJson()) } }
            )
        }
        return request(baseUrl, "/api/favorites", "POST", token, body)
    }

    /** 下发一条指令给电脑端（再由它转给街机端网关）。 */
    suspend fun sendCommand(
        baseUrl: String,
        token: String,
        type: String,
        payload: String = ""
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("type", type)
            put("payload", payload)
        }
        return request(baseUrl, "/api/commands", "POST", token, body)
    }

    suspend fun pollCommands(
        baseUrl: String,
        token: String,
        since: Long
    ): Result<List<JSONObject>> {
        return request(baseUrl, "/api/commands?since=$since", "GET", token, null).map { json ->
            val arr = json.optJSONArray("commands") ?: JSONArray()
            (0 until arr.length()).map { arr.getJSONObject(it) }
        }
    }

    suspend fun ackCommand(baseUrl: String, token: String, id: Long): Result<JSONObject> {
        val body = JSONObject().apply {
            put("id", id)
            put("ack", true)
        }
        return request(baseUrl, "/api/commands", "POST", token, body)
    }

    suspend fun pushTheme(
        baseUrl: String,
        token: String,
        mode: String,
        seed: String
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("mode", mode)
            put("seed", seed)
            put("updatedAt", System.currentTimeMillis())
        }
        return request(baseUrl, "/api/theme", "PUT", token, body)
    }

    /** 只读：电脑端外部程序是否在跑。 */
    suspend fun toolStatus(baseUrl: String, token: String): Result<ToolSnapshot> =
        request(baseUrl, "/api/tool/status", "GET", token, null).map { json ->
            ToolSnapshot(
                configured = json.optBoolean("configured"),
                name = json.optString("name"),
                running = json.optBoolean("running"),
                detail = json.optString("detail")
            )
        }

    /** 网关（mai-gateway）状态：是否找到脚本、管理口是否可达。 */
    suspend fun gatewayStatus(baseUrl: String, token: String): Result<ToolSnapshot> =
        request(baseUrl, "/api/gateway/status", "GET", token, null).map { json ->
            ToolSnapshot(
                configured = json.optBoolean("configured"),
                name = "Mai Gateway",
                running = json.optBoolean("running"),
                detail = json.optString("detail")
            )
        }

    /** 从网关抓到的最新报文里解析账号资料。 */
    suspend fun gatewayProfile(
        baseUrl: String,
        token: String,
        userId: String
    ): Result<MaiAccount> =
        request(baseUrl, "/api/gateway/profile?userId=" + java.net.URLEncoder.encode(userId, "UTF-8"), "GET", token, null)
            .map { json ->
                MaiAccount(
                    localId = "",
                    userId = json.optString("userId"),
                    name = json.optString("name"),
                    rating = json.optInt("rating"),
                    playCount = json.optInt("playCount"),
                    iconId = json.optInt("iconId"),
                    accessCode = json.optString("accessCode"),
                    updatedAt = System.currentTimeMillis()
                )
            }

    /** 把扫到的二维码内容经电脑端交给网关执行登号。 */
    suspend fun gatewayLogin(
        baseUrl: String,
        token: String,
        code: String,
        userId: String,
        scannedAt: Long
    ): Result<JSONObject> {
        val body = JSONObject().apply {
            put("code", code)
            put("userId", userId)
            put("scannedAt", scannedAt)
        }
        return request(baseUrl, "/api/gateway/login", "POST", token, body)
    }

    /** 让电脑端生成一个机台可扫的登号二维码（15 分钟有效）。 */
    suspend fun chimeQr(baseUrl: String, token: String, accountLocalId: String): Result<ChimeQr> {
        val body = JSONObject().put("accountLocalId", accountLocalId)
        return request(baseUrl, "/api/chime/qr", "POST", token, body).map { json ->
            ChimeQr(
                code = json.optString("code"),
                name = json.optString("name"),
                userId = json.optString("userId"),
                expiresAt = json.optLong("expiresAt"),
                ttlSeconds = json.optInt("ttlSeconds", 900)
            )
        }
    }

    /** 国服曲库：电脑端缓存后的 maidata.json 数组。 */
    suspend fun songs(baseUrl: String, token: String, force: Boolean = false): Result<JSONArray> =
        request(baseUrl, "/api/songs" + if (force) "?refresh=1" else "", "GET", token, null)
            .map { it.optJSONArray("songs") ?: JSONArray() }

    /** 曲目详情：电脑端从落雪查分器补齐的谱面数据。 */
    suspend fun songInfo(
        baseUrl: String,
        token: String,
        title: String,
        type: String = ""
    ): Result<SongInfo> {
        val path = buildString {
            append("/api/song/info?title=").append(java.net.URLEncoder.encode(title, "UTF-8"))
            if (type.isNotBlank()) append("&type=").append(type)
        }
        return request(baseUrl, path, "GET", token, null).map { json ->
            val song = json.optJSONObject("song")
            if (!json.optBoolean("found") || song == null) {
                SongInfo(found = false, title = title)
            } else {
                SongInfo(
                    found = true,
                    id = song.optString("id"),
                    title = song.optString("title"),
                    type = song.optString("type"),
                    artist = song.optJSONObject("basic_info")?.optString("artist").orEmpty(),
                    genre = song.optJSONObject("basic_info")?.optString("genre").orEmpty(),
                    bpm = song.optJSONObject("basic_info")?.optInt("bpm") ?: 0,
                    releaseDate = song.optJSONObject("basic_info")?.optString("release_date").orEmpty(),
                    from = song.optJSONObject("basic_info")?.optString("from").orEmpty(),
                    ds = song.optJSONArray("ds")?.let { arr ->
                        (0 until arr.length()).map { arr.optDouble(it, 0.0) }
                    }.orEmpty(),
                    levels = song.optJSONArray("level")?.let { arr ->
                        (0 until arr.length()).map { arr.optString(it) }
                    }.orEmpty(),
                    charts = song.optJSONArray("charts")?.let { arr ->
                        (0 until arr.length()).mapNotNull { i ->
                            val c = arr.optJSONObject(i) ?: return@mapNotNull null
                            SongChartInfo(
                                notes = c.optJSONArray("notes")?.let { n ->
                                    (0 until n.length()).map { n.optInt(it) }
                                }.orEmpty(),
                                charter = c.optString("charter").takeIf { it != "-" }.orEmpty()
                            )
                        }
                    }.orEmpty(),
                    coverPath = json.optString("coverPath"),
                    lxnsId = json.optInt("lxnsId")
                )
            }
        }
    }

    /** Nearcade 附近机厅；没定位时按店铺列表返回。 */
    suspend fun nearbyShops(
        baseUrl: String,
        token: String,
        lat: Double? = null,
        lng: Double? = null,
        radiusKm: Int = 10,
        limit: Int = 30,
        query: String = ""
    ): Result<List<NearbyShop>> {
        val path = buildString {
            append("/api/nearcade/shops?radius=").append(radiusKm)
            append("&limit=").append(limit)
            if (lat != null && lng != null) {
                append("&lat=").append(lat)
                append("&lng=").append(lng)
            }
            if (query.isNotBlank()) {
                append("&q=").append(java.net.URLEncoder.encode(query, "UTF-8"))
            }
        }
        return request(baseUrl, path, "GET", token, null).map { json ->
            val arr = json.optJSONArray("shops") ?: JSONArray()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                NearbyShop(
                    id = o.optInt("id"),
                    name = o.optString("name"),
                    address = o.optString("address"),
                    region = o.optString("region"),
                    lat = o.optDouble("lat", 0.0),
                    lng = o.optDouble("lng", 0.0),
                    distanceKm = o.optDouble("distanceKm", -1.0),
                    machines = o.optInt("machines", 0),
                    open = o.optBoolean("open", true),
                    games = o.optJSONArray("games")?.let { games ->
                        (0 until games.length()).mapNotNull { games.optJSONObject(it)?.optString("name") }
                    }.orEmpty(),
                    comment = o.optString("comment")
                )
            }
        }
    }

    /** 店铺首图；没有照片时返回空串。 */
    suspend fun shopPhoto(baseUrl: String, token: String, id: Int): Result<String> =
        request(baseUrl, "/api/nearcade/photo?id=$id", "GET", token, null)
            .map { it.optString("url") }

    /* ─────────────────────────── 成绩导入（落雪 OAuth） ─────────────────────────── */

    /** 让电脑端拼一个落雪授权链接；密钥留在电脑端，手机端只拿链接。 */
    suspend fun lxnsAuthStart(baseUrl: String, token: String): Result<LxnsAuth> =
        request(baseUrl, "/api/oauth/lxns/start", "POST", token, JSONObject())
            .map { json ->
                LxnsAuth(
                    url = json.optString("url"),
                    redirectUri = json.optString("redirectUri"),
                    state = json.optString("state")
                )
            }
            .mapCatching { auth ->
                if (auth.url.isBlank()) throw IllegalStateException("电脑端没有返回授权链接")
                auth
            }

    /** 把回调里的 code 交给电脑端换令牌，并顺带拉回全部成绩。 */
    suspend fun lxnsAuthExchange(
        baseUrl: String,
        token: String,
        code: String,
        state: String
    ): Result<ImportResult> {
        val body = JSONObject().put("code", code).put("state", state)
        return request(baseUrl, "/api/oauth/lxns/exchange", "POST", token, body, readTimeoutMs = 40_000)
            .map { parseImport(it) }
    }

    /** 静默更新：优先用扫码 ID 调开发者接口，失败再由电脑端用 refresh_token 兜底。 */
    suspend fun lxnsUpdate(
        baseUrl: String,
        token: String,
        scan: String,
        refreshToken: String
    ): Result<ImportResult> {
        val body = JSONObject().put("scan", scan).put("refreshToken", refreshToken)
        return request(baseUrl, "/api/lxns/update", "POST", token, body, readTimeoutMs = 40_000)
            .map { parseImport(it) }
    }

    private suspend fun request(
        baseUrl: String,
        path: String,
        method: String,
        token: String?,
        body: JSONObject?,
        readTimeoutMs: Int = 12_000
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeServerUrl(baseUrl)
            val connection = (URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 6000
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/json")
                if (!token.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            connection.disconnect()
            if (code in 200..299) {
                JSONObject(text.ifBlank { "{}" })
            } else {
                throw IllegalStateException(
                    runCatching { JSONObject(text).optString("error") }.getOrDefault("HTTP $code")
                )
            }
        }
    }
}

object PcBridgeHolder {
    val client = PcClient()
}

/** 从查分器导入回来的成绩。 */
data class ImportResult(
    val name: String,
    val rating: Int,
    val scores: List<SongScore>,
    /** 落雪刷新令牌，30 天有效且每次刷新都会换新的，必须存下来。 */
    val refreshToken: String = "",
    /** 这次数据是怎么来的：scan（扫码走开发者接口）或 refresh（用刷新令牌）。 */
    val source: String = "",
    val iconId: Int = 0,
    val plateId: Int = 0
)

private fun parseImport(json: JSONObject): ImportResult {
    val arr = json.optJSONArray("scores") ?: JSONArray()
    return ImportResult(
        name = json.optString("name"),
        rating = json.optInt("rating"),
        scores = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { SongScore.fromJson(it) }
        },
        refreshToken = json.optString("refreshToken"),
        source = json.optString("source"),
        iconId = json.optInt("iconId"),
        plateId = json.optInt("plateId")
    )
}

/** 落雪授权链接：手机端拿去用浏览器打开，回调会落在 redirectUri。 */
data class LxnsAuth(
    val url: String,
    val redirectUri: String,
    val state: String
)

/** 电脑端生成的一次登号二维码。 */
data class ChimeQr(
    val code: String,
    val name: String,
    val userId: String,
    val expiresAt: Long,
    val ttlSeconds: Int
)

/** 一个难度的谱面信息：notes 依次是 TAP / HOLD / SLIDE / TOUCH / BREAK。 */
data class SongChartInfo(
    val notes: List<Int> = emptyList(),
    val charter: String = ""
)

/** 落雪补全的曲目详情。 */
data class SongInfo(
    val found: Boolean = false,
    val id: String = "",
    val title: String = "",
    val type: String = "",
    val artist: String = "",
    val genre: String = "",
    val bpm: Int = 0,
    val releaseDate: String = "",
    val from: String = "",
    val ds: List<Double> = emptyList(),
    val levels: List<String> = emptyList(),
    val charts: List<SongChartInfo> = emptyList(),
    val coverPath: String = "",
    /** 落雪曲目 ID，谱面预览（v.awmc.cc）按它取谱；0 表示没对上。 */
    val lxnsId: Int = 0
)

/**
 * 补全用户填的服务器地址：
 * - 已写 http:// 或 https:// 就原样用；
 * - localhost / IPv4 / IPv6 这类本机与局域网地址补 http；
 * - 其余（公网域名）补 https，避免明文传输令牌。
 */
fun normalizeServerUrl(raw: String): String {
    val text = raw.trim().trimEnd('/')
    if (text.isEmpty()) return text
    if (text.startsWith("http://") || text.startsWith("https://")) return text
    val host = text.substringBefore('/').substringBefore(':')
    val local = host.equals("localhost", true) ||
        host.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")) ||
        host.startsWith("[")
    return (if (local) "http://" else "https://") + text
}
