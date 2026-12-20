package com.sdgb.server

import com.sdgb.shared.Api
import com.sdgb.shared.UserDto
import com.sun.net.httpserver.HttpExchange
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * 成绩导入：只走落雪 OAuth。
 *
 * 流程分两步，密钥始终留在电脑端：
 * 1. `start`：拼出授权链接（带一次性 state），手机端拿去用浏览器打开；
 * 2. `exchange`：手机端在 127.0.0.1:8737 收到回调里的 code 后送回来，
 *    这里用 client_secret 换 access_token，立刻拉玩家资料与全部成绩返回。
 *
 * access_token 有效期 15 分钟，这里只在本次请求里用，不落盘。
 * 落雪的达成率是百分数（101.0 = 101%），统一乘 10000 存成整数，
 * 和手机端成绩模型 [com.sdgb.shared.ScoreDto] 的 achievement 保持一致。
 */
class ImportRoutes(private val ctx: ServerContext) {

    private val http = ctx.http

    private val huali = HualiClient(ctx)

    /** 发出去还没换回来的 state，防止回调被伪造；10 分钟过期。 */
    private val states = ConcurrentHashMap<String, Long>()

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto?): Boolean {
        when (path) {
            Api.OAUTH_LXNS_START, Api.OAUTH_LXNS_EXCHANGE, Api.LXNS_UPDATE -> {
                if (method != "POST") return false
                if (user == null) {
                    http.error(exchange, 401, "请先登录")
                    return true
                }
                when (path) {
                    Api.OAUTH_LXNS_START -> start(exchange)
                    Api.OAUTH_LXNS_EXCHANGE -> exchange(exchange)
                    else -> update(exchange)
                }
            }

            else -> return false
        }
        return true
    }

    /* ─────────────────────────── 发起授权 ─────────────────────────── */

    private fun start(exchange: HttpExchange) {
        val cfg = ctx.config
        if (cfg.lxnsClientId.isBlank() || cfg.lxnsClientSecret.isBlank()) {
            return http.error(
                exchange, 500,
                "电脑端还没配置落雪 OAuth 应用：在 server.ini 的 [lxns] 填 ClientId / ClientSecret"
            )
        }
        val state = UUID.randomUUID().toString().replace("-", "")
        val now = System.currentTimeMillis()
        states.entries.removeIf { now - it.value > 10 * 60_000L }
        states[state] = now

        val url = buildString {
            append(AUTHORIZE)
            append("?response_type=code")
            append("&client_id=").append(enc(cfg.lxnsClientId))
            append("&redirect_uri=").append(enc(cfg.lxnsRedirectUri))
            append("&scope=").append(enc(SCOPE))
            append("&state=").append(state)
        }
        ctx.log("发起落雪授权：${cfg.lxnsClientId}")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("url", url)
                .put("redirectUri", cfg.lxnsRedirectUri)
                .put("state", state)
        )
    }

    /* ─────────────────────────── 换令牌并取成绩 ─────────────────────────── */

    private fun exchange(exchange: HttpExchange) {
        val body = http.readJson(exchange)
        val code = body.optString("code").trim()
        val state = body.optString("state").trim()
        if (code.isBlank()) return http.error(exchange, 400, "缺少授权码 code")
        if (state.isNotBlank() && states.remove(state) == null) {
            ctx.log("落雪回调 state 无效或过期：$state")
            return http.error(exchange, 400, "授权已过期，请重新发起落雪登录")
        }

        val cfg = ctx.config
        val form = listOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to cfg.lxnsRedirectUri,
            "client_id" to cfg.lxnsClientId,
            "client_secret" to cfg.lxnsClientSecret
        ).joinToString("&") { (k, v) -> "$k=${enc(v)}" }

        val tokenJson = runCatching { postForm(TOKEN, form) }
            .onFailure { ctx.log("落雪换令牌失败：${it.message}") }
            .getOrElse { return http.error(exchange, 502, "换取落雪令牌失败：${it.message}") }
        val access = unwrap(tokenJson).optString("access_token").trim()
        if (access.isBlank()) {
            ctx.log("落雪换令牌没有 access_token，返回字段：${tokenJson.keys().asSequence().joinToString(",")}")
            return http.error(exchange, 502, "落雪没有返回 access_token，检查应用配置")
        }

        val player = runCatching { getJson(PLAYER, access) }
            .onFailure { ctx.log("落雪玩家资料读取失败：${it.message}") }
            .getOrElse { return http.error(exchange, 502, "落雪账号信息读取失败：${it.message}") }
        val scoresRaw = runCatching { getText(SCORES, access) }
            .onFailure { ctx.log("落雪成绩读取失败：${it.message}") }
            .getOrElse { return http.error(exchange, 502, "落雪成绩读取失败：${it.message}") }

        // 落雪这里可能是数组、{"scores":[...]}，也可能带 data 包装或直接是空响应。
        val charts = runCatching { parseScores(scoresRaw) }.getOrElse {
            ctx.log("落雪成绩解析失败：${it.message}；返回片段：${scoresRaw.take(160)}")
            return http.error(exchange, 502, "落雪返回的成绩格式不认识：${it.message}")
        }
        if (charts.length() == 0) {
            ctx.log("落雪返回的成绩是空的；返回片段：${scoresRaw.take(160)}")
        }

        val scores = JSONArray()
        for (i in 0 until charts.length()) {
            val c = charts.optJSONObject(i) ?: continue
            scores.put(
                scoreJson(
                    musicId = c.optInt("id"),
                    name = c.optString("song_name"),
                    level = c.optInt("level_index"),
                    achievement = c.optDouble("achievements", 0.0),
                    dxScore = c.optInt("dx_score"),
                    fc = c.optString("fc"),
                    fs = c.optString("fs")
                )
            )
        }
        val name = unwrap(player).optString("name").ifBlank { "落雪玩家" }
        ctx.log("落雪导入成功：$name ${scores.length()} 条")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("source", "lxns")
                .put("name", name)
                .put("rating", unwrap(player).optInt("rating"))
                .put("count", scores.length())
                .put("scores", scores)
                .put("refreshToken", unwrap(tokenJson).optString("refresh_token"))
                .put("iconId", unwrap(player).optJSONObject("icon")?.optInt("id") ?: 0)
                .put("plateId", unwrap(player).optJSONObject("name_plate")?.optInt("id") ?: 0)
        )
    }

    /* ─────────────────────── 静默更新（不走授权页） ─────────────────────── */

    /**
     * 「更新账号」用：先用扫码出来的机台账号 ID 试落雪开发者接口拿资料，
     * 失败再用授权时存下的 refresh_token 换新令牌，顺带把成绩拉全。
     * 两条路都不需要用户再去浏览器点同意。
     */
    private fun update(exchange: HttpExchange) {
        val body = http.readJson(exchange)
        val scan = body.optString("scan").trim()
        val refreshToken = body.optString("refreshToken").trim()
        val cfg = ctx.config
        val notes = mutableListOf<String>()

        var profile: JSONObject? = null
        var source = ""

        // ① 扫码内容本身就是华立登录凭据：直接从华立官方接口拉最新成绩
        if (scan.length >= 20) {
            val data = huali.fetch(scan)
                .onFailure {
                    notes += "华立拉取失败：${it.message}"
                    ctx.log("华立拉取失败：${it.message}")
                }
                .getOrNull()
            if (data != null) {
                val (scoreArr, skipped) = huali.toScoreJson(data)
                if (scoreArr.length() > 0) {
                    ctx.log("华立拉取成功：${data.name} ${scoreArr.length()} 条（曲名未匹配 $skipped）")
                    http.respond(
                        exchange, 200, JSONObject()
                            .put("ok", true)
                            .put("source", "huali")
                            .put("name", data.name)
                            .put("rating", data.rating)
                            .put("count", scoreArr.length())
                            .put("scores", scoreArr)
                            .put("iconId", data.iconId)
                            .put("plateId", data.plateId)
                            .put("refreshToken", "")
                            .put(
                                "notes",
                                if (skipped > 0) "有 $skipped 首华立曲名没对上曲库，已跳过" else ""
                            )
                    )
                    return
                }
                notes += "华立给了 ${data.scores.size} 条成绩，但没有一首能对上曲库"
            }
        }

        // ① 扫码 ID → 开发者 API（好友码一般是 12 位，这里多试几种截取）
        val digits = scan.filter { it.isDigit() }
        if (digits.length >= 6) {
            if (cfg.lxnsDevKey.isBlank()) {
                notes += "电脑端没有配置落雪开发者密钥"
            } else {
                val candidates = listOf(digits.takeLast(12), digits.takeLast(11), digits).distinct()
                for (id in candidates) {
                    val text = runCatching { getRaw("$DEV_PLAYER/$id", cfg.lxnsDevKey) }
                        .onFailure { notes += "开发者接口 $id：${it.message}" }
                        .getOrNull()
                    if (text != null) {
                        profile = runCatching { unwrap(JSONObject(text)) }.getOrNull()
                        if (profile != null) {
                            source = "scan"
                            ctx.log("落雪开发者接口命中：$id")
                            break
                        }
                    }
                }
            }
        }

        // ② refresh_token 兜底；同时用它补全成绩
        var access: String? = null
        var newRefresh: String? = null
        if (refreshToken.isNotBlank() && cfg.lxnsClientId.isNotBlank()) {
            val form = listOf(
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken,
                "client_id" to cfg.lxnsClientId,
                "client_secret" to cfg.lxnsClientSecret
            ).joinToString("&") { (k, v) -> "$k=${enc(v)}" }
            runCatching { postForm(TOKEN, form) }
                .onFailure { notes += "刷新令牌失败：${it.message}" }
                .getOrNull()
                ?.let { token ->
                    val t = unwrap(token)
                    access = t.optString("access_token").ifBlank { null }
                    newRefresh = t.optString("refresh_token").ifBlank { null }
                }
        }

        if (profile == null && access != null) {
            profile = runCatching { getJson(PLAYER, access!!) }
                .onFailure { notes += "读取玩家资料失败：${it.message}" }
                .getOrNull()
            if (profile != null) source = "refresh"
        }

        val p = profile ?: return http.error(
            exchange, 502,
            when {
                refreshToken.isBlank() ->
                    "扫码内容里没有可用的好友码，这个账号也还没存落雪登录凭据；用「添加账号」重新授权一次（只需一次），以后就能直接更新"
                notes.isNotEmpty() -> notes.first()
                else -> "拿不到落雪账号数据"
            }
        )

        val scores = JSONArray()
        if (access != null) {
            val raw = runCatching { getText(SCORES, access!!) }
                .onFailure { notes += "读取成绩失败：${it.message}" }
                .getOrNull()
            if (raw != null) {
                val charts = runCatching { parseScores(raw) }.getOrDefault(JSONArray())
                for (i in 0 until charts.length()) {
                    val c = charts.optJSONObject(i) ?: continue
                    scores.put(
                        scoreJson(
                            musicId = c.optInt("id"),
                            name = c.optString("song_name"),
                            level = c.optInt("level_index"),
                            achievement = c.optDouble("achievements", 0.0),
                            dxScore = c.optInt("dx_score"),
                            fc = c.optString("fc"),
                            fs = c.optString("fs")
                        )
                    )
                }
            }
        }

        val name = p.optString("name").ifBlank { "落雪玩家" }
        ctx.log("落雪更新（$source）：$name ${scores.length()} 条")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("source", source)
                .put("name", name)
                .put("rating", p.optInt("rating"))
                .put("count", scores.length())
                .put("scores", scores)
                .put("refreshToken", newRefresh ?: "")
                .put("iconId", p.optJSONObject("icon")?.optInt("id") ?: 0)
                .put("plateId", p.optJSONObject("name_plate")?.optInt("id") ?: 0)
                .put("notes", notes.joinToString("；"))
        )
    }

    /* ─────────────────────────── 组装 ─────────────────────────── */

    /** 一条成绩：字段名和手机端 SongScore 的 JSON 对齐。 */
    private fun scoreJson(
        musicId: Int,
        name: String,
        level: Int,
        achievement: Double,
        dxScore: Int,
        fc: String,
        fs: String
    ): JSONObject = JSONObject().apply {
        put("musicId", musicId)
        put("name", name)
        put("level", level)
        put("achievement", (achievement * 10000).roundToInt())
        put("dxScore", dxScore)
        put("comboStatus", comboCode(fc))
        put("syncStatus", syncCode(fs))
        put("playedAt", "")
    }

    private fun comboCode(fc: String): Int = when (fc.lowercase()) {
        "fc" -> 1
        "fcp" -> 2
        "ap" -> 3
        "app" -> 4
        else -> 0
    }

    private fun syncCode(fs: String): Int = when (fs.lowercase()) {
        "fs" -> 1
        "fsp" -> 2
        "fsd" -> 3
        "fsdp" -> 4
        else -> 0
    }

    /** 有的接口会把真正的内容包在 `data` 里，两种都认。 */
    private fun unwrap(json: JSONObject): JSONObject = json.optJSONObject("data") ?: json

    /** 成绩响应可能是数组、`{scores:[...]}`、`{data:{scores:[...]}}` 或空响应。 */
    private fun parseScores(raw: String): JSONArray {
        val text = raw.trim().trimStart('\uFEFF')
        if (text.isEmpty()) return JSONArray()
        if (text.startsWith("[")) return JSONArray(text)
        val root = JSONObject(text)
        val data = root.optJSONObject("data")
        return data?.optJSONArray("scores")
            ?: root.optJSONArray("scores")
            ?: data?.optJSONArray("data")
            ?: root.optJSONArray("data")
            ?: root.optJSONArray("items")
            ?: JSONArray()
    }

    private fun enc(raw: String): String =
        URLEncoder.encode(raw, "UTF-8").replace("+", "%20")

    /* ─────────────────────────── HTTP ─────────────────────────── */

    private fun postForm(url: String, form: String): JSONObject =
        JSONObject(request(url, "POST", "application/x-www-form-urlencoded", form, null))

    private fun getJson(url: String, accessToken: String): JSONObject =
        JSONObject(getText(url, accessToken))

    private fun getText(url: String, accessToken: String): String =
        request(url, "GET", null, null, accessToken)

    /** 开发者 API 的鉴权头是纯密钥，不带 Bearer。 */
    private fun getRaw(url: String, devKey: String): String =
        request(url, "GET", null, null, devKey, rawAuth = true)

    private fun request(
        url: String,
        method: String,
        contentType: String?,
        body: String?,
        accessToken: String?,
        rawAuth: Boolean = false
    ): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 10_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "MaiToolbox/1.0")
        if (!accessToken.isNullOrBlank()) {
            conn.setRequestProperty("Authorization", if (rawAuth) accessToken else "Bearer $accessToken")
        }
        if (body != null) {
            conn.doOutput = true
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching {
                    JSONObject(text).optString("message").ifBlank { text }
                }.getOrDefault(text).take(160)
                throw IllegalStateException("HTTP $code ${message.ifBlank { "" }}".trim())
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val AUTHORIZE = "https://maimai.lxns.net/oauth/authorize"
        const val TOKEN = "https://maimai.lxns.net/api/v0/oauth/token"
        const val PLAYER = "https://maimai.lxns.net/api/v0/user/maimai/player"
        const val SCORES = "https://maimai.lxns.net/api/v0/user/maimai/player/scores"
        const val DEV_PLAYER = "https://maimai.lxns.net/api/v0/maimai/player"
        const val SCOPE = "write_player read_user_profile read_player openid profile email"
    }
}
