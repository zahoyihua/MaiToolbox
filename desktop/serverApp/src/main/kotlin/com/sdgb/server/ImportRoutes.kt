package com.sdgb.server

import com.sdgb.shared.Api
import com.sdgb.shared.UserDto
import com.sun.net.httpserver.HttpExchange
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/**
 * 成绩导入：不再自己去网关取数，直接用查分器的接口。
 *
 * - 水鱼 diving-fish：`query/player` 是公开接口，填 QQ 号（用户名）就能拉到全部成绩。
 * - 落雪 lxns：个人 API 要 `Authorization: Bearer <token>`，token 由用户在账号页填，
 *   这里只在这一次请求里转发，不落盘、不写日志。
 *
 * 两家的达成率都是百分数（101.0 表示 101%），这里统一乘 10000 存成整数，
 * 和本机成绩模型 [SongScore.achievement] 保持一致。
 */
class ImportRoutes(private val ctx: ServerContext) {

    private val http = ctx.http

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto?): Boolean {
        when (path) {
            Api.IMPORT_DIVINGFISH, Api.IMPORT_LXNS -> {
                if (method != "POST") return false
                if (user == null) {
                    http.error(exchange, 401, "请先登录")
                    return true
                }
                if (path == Api.IMPORT_DIVINGFISH) divingFish(exchange) else lxns(exchange)
            }

            else -> return false
        }
        return true
    }

    /* ─────────────────────────── 水鱼 ─────────────────────────── */

    private fun divingFish(exchange: HttpExchange) {
        val username = http.readJson(exchange).optString("username").trim()
        if (username.isBlank()) return http.error(exchange, 400, "请填水鱼的用户名（一般是 QQ 号）")

        val payload = JSONObject().put("username", username).put("b50", false)
        val json = runCatching { request(DF_PLAYER, "POST", payload.toString(), null) }
            .getOrElse { return http.error(exchange, 502, "水鱼查询失败：${it.message}") }

        val charts = json.optJSONArray("charts")
        if (charts == null) {
            val message = json.optString("message").ifBlank { "水鱼没有返回成绩，检查用户名" }
            return http.error(exchange, 502, message)
        }

        val scores = JSONArray()
        for (i in 0 until charts.length()) {
            val c = charts.optJSONObject(i) ?: continue
            scores.put(
                scoreJson(
                    musicId = c.optInt("song_id"),
                    name = c.optString("title"),
                    level = c.optInt("level_index"),
                    achievement = c.optDouble("achievements", 0.0),
                    dxScore = c.optInt("dxScore"),
                    fc = c.optString("fc"),
                    fs = c.optString("fs")
                )
            )
        }
        ctx.log("水鱼导入成功：$username ${scores.length()} 条")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("source", "divingfish")
                .put("username", json.optString("username").ifBlank { username })
                .put("name", json.optString("nickname").ifBlank { username })
                .put("rating", json.optInt("rating"))
                .put("count", scores.length())
                .put("scores", scores)
        )
    }

    /* ─────────────────────────── 落雪 ─────────────────────────── */

    private fun lxns(exchange: HttpExchange) {
        val token = http.readJson(exchange).optString("token").trim()
        if (token.isBlank()) return http.error(exchange, 400, "请填落雪的个人 API token")

        val player = runCatching { request(LXNS_PLAYER, "GET", null, token) }
            .getOrElse { return http.error(exchange, 502, "落雪账号信息读取失败：${it.message}") }
        val raw = runCatching { requestText(LXNS_SCORES, "GET", token) }
            .getOrElse { return http.error(exchange, 502, "落雪成绩读取失败：${it.message}") }

        // 落雪这里既可能返回 {"scores":[...]}，也可能直接给数组。
        val charts = runCatching {
            if (raw.trimStart().startsWith("[")) JSONArray(raw)
            else JSONObject(raw).optJSONArray("scores")
        }.getOrNull() ?: return http.error(exchange, 502, "落雪返回的成绩格式不认识")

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
        ctx.log("落雪导入成功：${player.optString("name")} ${scores.length()} 条")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("source", "lxns")
                .put("name", player.optString("name").ifBlank { "落雪玩家" })
                .put("rating", player.optInt("rating"))
                .put("count", scores.length())
                .put("scores", scores)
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

    /* ─────────────────────────── HTTP ─────────────────────────── */

    private fun request(url: String, method: String, body: String?, token: String?): JSONObject =
        JSONObject(requestText(url, method, token, body))

    private fun requestText(
        url: String,
        method: String,
        token: String? = null,
        body: String? = null
    ): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 10_000
        conn.readTimeout = 25_000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "MaiToolbox/1.0")
        if (!token.isNullOrBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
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
        const val DF_PLAYER = "https://www.diving-fish.com/api/maimaidxprober/query/player"
        const val LXNS_PLAYER = "https://maimai.lxns.net/api/v0/user/maimai/player"
        const val LXNS_SCORES = "https://maimai.lxns.net/api/v0/user/maimai/player/scores"
    }
}
