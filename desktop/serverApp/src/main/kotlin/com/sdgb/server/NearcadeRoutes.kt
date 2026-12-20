package com.sdgb.server

import com.sdgb.shared.Api
import com.sdgb.shared.UserDto
import com.sun.net.httpserver.HttpExchange
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Nearcade 机厅地图。
 *
 * 手机端不直接持有 Nearcade 令牌：这里代它请求，顺带把结果裁成地图页需要的最小字段。
 * 令牌在 `server.ini` 的 `[nearcade] Token=` 里配置。
 */
class NearcadeRoutes(private val ctx: ServerContext) {

    private data class CacheEntry(val at: Long, val body: JSONObject)

    private val shopCache = ConcurrentHashMap<String, CacheEntry>()
    private val photoCache = ConcurrentHashMap<String, CacheEntry>()
    private val shopTtlMs = 10 * 60_000L
    private val photoTtlMs = 6 * 3600_000L

    private val base get() = ctx.config.nearcadeBaseUrl.trimEnd('/')
    private val token get() = ctx.config.nearcadeToken

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto?): Boolean {
        if (path != Api.NEARCADE_SHOPS && path != Api.NEARCADE_SHOP_PHOTO) return false
        if (method != "GET") return false
        if (user == null) {
            httpError(exchange, 401, "请先登录")
            return true
        }
        if (token.isBlank()) {
            httpError(exchange, 503, "尚未配置 Nearcade 令牌，请在 server.ini 的 [nearcade] 里填写 Token")
            return true
        }
        if (path == Api.NEARCADE_SHOPS) shops(exchange) else photo(exchange)
        return true
    }

    /* ─────────────────────────── 附近机厅 ─────────────────────────── */

    private fun shops(exchange: HttpExchange) {
        val lat = http.query(exchange, "lat").toDoubleOrNull()
        val lng = http.query(exchange, "lng").toDoubleOrNull()
        val radius = http.queryInt(exchange, "radius", 10, 1, 50)
        val limit = http.queryInt(exchange, "limit", 30, 1, 100)
        val page = http.queryInt(exchange, "page", 1, 1, 1000)
        val query = http.query(exchange, "q")

        val key = "shops:$lat:$lng:$radius:$limit:$page:$query"
        cacheGet(shopCache, key, shopTtlMs)?.let { return http.respond(exchange, 200, it) }

        val upstream = if (lat != null && lng != null) {
            buildString {
                append(base).append("/api/discover")
                append("?latitude=").append(lat)
                append("&longitude=").append(lng)
                append("&radius=").append(radius)
                append("&limit=").append(limit)
                append("&includeTimeInfo=true")
                append("&gameTitleIds=1")
            }
        } else {
            buildString {
                append(base).append("/api/shops")
                append("?page=").append(page)
                append("&limit=").append(limit)
                append("&titleIds=1")
                if (query.isNotBlank()) append("&q=").append(URLEncoder.encode(query, "UTF-8"))
            }
        }

        val result = runCatching {
            val arr = upstreamJson(upstream).optJSONArray("shops") ?: JSONArray()
            val out = JSONArray()
            (0 until arr.length()).forEach { i ->
                arr.optJSONObject(i)?.let { out.put(normalizeShop(it)) }
            }
            JSONObject()
                .put("ok", true)
                .put("count", out.length())
                .put("radiusKm", radius)
                .put("shops", out)
        }.getOrElse { e ->
            ctx.log("Nearcade 查询失败：${e.message}")
            httpError(exchange, 502, "Nearcade 查询失败：${e.message}")
            return
        }
        cachePut(shopCache, key, result)
        http.respond(exchange, 200, result)
    }

    /** 只保留地图页要用的字段，顺便把 GCJ02 坐标摊平。 */
    private fun normalizeShop(o: JSONObject): JSONObject {
        val address = o.optJSONObject("address")
        val region = address?.optJSONArray("region")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
        }.orEmpty()

        val games = mutableListOf<JSONObject>()
        o.optJSONArray("games")?.let { arr ->
            (0 until arr.length()).forEach { i ->
                val game = arr.optJSONObject(i) ?: return@forEach
                if (game.optInt("titleId", 1) != 1) return@forEach
                games.add(
                    JSONObject()
                        .put("name", game.optString("name"))
                        .put("version", game.optString("version"))
                        .put("quantity", game.optInt("quantity", 1))
                        .put("cost", game.optString("cost"))
                )
            }
        }

        val coord = o.optJSONObject("location")?.optJSONArray("coordinates")
        return JSONObject()
            .put("id", o.optInt("id"))
            .put("name", o.optString("name"))
            .put("comment", o.optString("comment"))
            .put("address", address?.optString("detailed").orEmpty())
            .put("region", region.joinToString(" · "))
            .put("lat", coord?.optDouble(1) ?: JSONObject.NULL)
            .put("lng", coord?.optDouble(0) ?: JSONObject.NULL)
            .put("distanceKm", o.optDouble("distance", -1.0))
            .put("open", o.optBoolean("isOpen", true))
            .put("machines", games.fold(0) { acc, g -> acc + g.optInt("quantity", 1) })
            .put("games", JSONArray(games))
    }

    /* ─────────────────────────── 店铺照片 ─────────────────────────── */

    private fun photo(exchange: HttpExchange) {
        val id = http.query(exchange, "id").toIntOrNull()
        if (id == null || id <= 0) {
            httpError(exchange, 400, "店铺 id 不合法")
            return
        }
        cacheGet(photoCache, id.toString(), photoTtlMs)?.let { return http.respond(exchange, 200, it) }

        val result = runCatching {
            val url = "${base}/api/shops/$id/photos?limit=1"
            val photos = upstreamJson(url).optJSONArray("photos") ?: JSONArray()
            JSONObject()
                .put("ok", true)
                .put("id", id)
                .put("url", photos.optJSONObject(0)?.optString("url").orEmpty())
        }.getOrElse {
            JSONObject().put("ok", true).put("id", id).put("url", "")
        }
        cachePut(photoCache, id.toString(), result)
        http.respond(exchange, 200, result)
    }

    /* ─────────────────────────── 工具 ─────────────────────────── */

    private fun upstreamJson(url: String): JSONObject {
        val text = String(fetch(url), Charsets.UTF_8)
        return runCatching { JSONObject(text) }
            .getOrElse { throw IllegalStateException("Nearcade 返回的不是 JSON") }
    }

    private fun fetch(url: String): ByteArray = runCatching { fetchOnce(url, null) }.recoverCatching { e ->
        if (!isTrustFailure(e)) throw e
        fetchOnce(url, windowsSslContext)
    }.getOrThrow()

    private fun fetchOnce(url: String, ssl: javax.net.ssl.SSLContext?): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        if (ssl != null && conn is javax.net.ssl.HttpsURLConnection) {
            conn.sslSocketFactory = ssl.socketFactory
        }
        conn.connectTimeout = 8_000
        conn.readTimeout = 20_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Authorization", "Bearer $token")
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "MaiDesktop/1.0")
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code ${String(bytes, Charsets.UTF_8).take(120)}")
            }
            return bytes
        } finally {
            conn.disconnect()
        }
    }

    private fun isTrustFailure(e: Throwable): Boolean {
        var cur: Throwable? = e
        while (cur != null) {
            val name = cur.javaClass.name
            if (name.contains("CertPathValidatorException") || name.contains("SSLHandshakeException")) return true
            if (cur.message?.contains("PKIX") == true) return true
            cur = cur.cause
        }
        return false
    }

    private val windowsSslContext: javax.net.ssl.SSLContext? by lazy {
        runCatching {
            val store = java.security.KeyStore.getInstance("Windows-ROOT")
            store.load(null, null)
            val factory = javax.net.ssl.TrustManagerFactory
                .getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm())
            factory.init(store)
            javax.net.ssl.SSLContext.getInstance("TLS").apply {
                init(null, factory.trustManagers, null)
            }
        }.getOrNull()
    }

    private fun cacheGet(map: ConcurrentHashMap<String, CacheEntry>, key: String, ttl: Long): JSONObject? {
        val entry = map[key] ?: return null
        if (System.currentTimeMillis() - entry.at > ttl) {
            map.remove(key)
            return null
        }
        return entry.body
    }

    private fun cachePut(map: ConcurrentHashMap<String, CacheEntry>, key: String, body: JSONObject) {
        if (map.size > 200) map.clear()
        map[key] = CacheEntry(System.currentTimeMillis(), body)
    }

    private val http get() = ctx.http

    private fun httpError(exchange: HttpExchange, code: Int, message: String): Boolean {
        ctx.http.error(exchange, code, message)
        return true
    }
}
