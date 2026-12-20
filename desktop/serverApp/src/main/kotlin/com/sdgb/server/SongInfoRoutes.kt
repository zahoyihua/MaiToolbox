package com.sdgb.server

import com.sdgb.shared.Api
import com.sdgb.shared.UserDto
import com.sun.net.httpserver.HttpExchange
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.Normalizer

/**
 * 曲目详情（水鱼查分器的公开谱面数据）。
 *
 * 国服曲库里只有曲名与等级，没有 BPM、谱师、音符数量；这些从水鱼的
 * `music_data` 补齐：电脑端下载一次缓存 24 小时，手机端按曲名查询。
 * 匹配用归一化曲名（忽略大小写、空格与全/半角），国服 1324 首里能对上 98% 以上。
 */
class SongInfoRoutes(private val ctx: ServerContext) {

    private companion object {
        const val LXNS_SONG_LIST = "https://maimai.lxns.net/api/v0/maimai/song/list"
    }

    private val http = ctx.http
    private val cacheFile = File(ctx.config.dataDir, "divingfish-music.json")
    private val coverDir = File(ctx.config.dataDir, "df-covers")
    private val lxnsFile = File(ctx.config.dataDir, "lxns-songs.json")
    private val lock = Any()

    /** 归一化曲名 → 该曲名下的所有版本（SD / DX）。 */
    private var index: Map<String, List<JSONObject>> = emptyMap()
    private var indexStamp = -1L

    /** 归一化曲名 → 落雪曲目 ID（谱面预览按落雪 ID 取谱）。 */
    private var lxnsIndex: Map<String, Int> = emptyMap()
    private var lxnsStamp = -1L

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto?): Boolean {
        when (path) {
            Api.SONG_INFO -> {
                if (method != "GET") return false
                if (user == null) {
                    http.error(exchange, 401, "请先登录")
                    return true
                }
                info(exchange)
            }

            Api.SONG_INFO_COVER -> {
                if (method != "GET") return false
                cover(exchange)
            }

            else -> return false
        }
        return true
    }

    /* ─────────────────────────── 曲目详情 ─────────────────────────── */

    private fun info(exchange: HttpExchange) {
        val title = http.query(exchange, "title").trim()
        val type = http.query(exchange, "type").trim().uppercase()
        if (title.isBlank()) return http.error(exchange, 400, "缺少 title")

        val ensureError = ensureCache()
        if (cacheFile.isFile.not()) {
            return http.error(exchange, 502, ensureError ?: "水鱼数据不可用")
        }
        val map = indexSnapshot()
        val key = normalize(title)
        val candidates = map[key].orEmpty().ifEmpty { fuzzy(map, key) }
        if (candidates.isEmpty()) {
            http.respond(
                exchange, 200, JSONObject()
                    .put("ok", true)
                    .put("found", false)
                    .put("refreshError", ensureError ?: JSONObject.NULL)
            )
            return
        }
        val chosen = when {
            type == "SD" -> candidates.firstOrNull { it.optString("type") == "SD" } ?: candidates.first()
            type == "DX" -> candidates.firstOrNull { it.optString("type") == "DX" } ?: candidates.first()
            else -> candidates.firstOrNull { it.optString("type") == "DX" } ?: candidates.first()
        }
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("found", true)
                .put("refreshError", ensureError ?: JSONObject.NULL)
                .put("song", chosen)
                .put("coverPath", Api.SONG_INFO_COVER + "?id=" + chosen.optString("id"))
                .put("lxnsId", lxnsIdOf(title))
        )
    }

    /** 曲名归一化：去空格、统一全半角、转小写。 */
    private fun normalize(raw: String): String {
        val folded = runCatching { Normalizer.normalize(raw, Normalizer.Form.NFKC) }.getOrDefault(raw)
        return folded.lowercase().filterNot { it.isWhitespace() || it == '\u3000' }
    }

    /** 精确匹配失败时退一步：互相包含且长度接近的那条。 */
    private fun fuzzy(map: Map<String, List<JSONObject>>, key: String): List<JSONObject> {
        if (key.length < 3) return emptyList()
        var best: String? = null
        var bestScore = Int.MAX_VALUE
        for ((k, _) in map) {
            val score = when {
                k == key -> 0
                k.contains(key) || key.contains(k) -> kotlin.math.abs(k.length - key.length)
                else -> continue
            }
            if (score < bestScore) {
                bestScore = score
                best = k
            }
        }
        return best?.let { map[it] }.orEmpty()
    }

    /* ─────────────────────────── 数据缓存 ─────────────────────────── */

    /** @return 本次刷新失败的说明；没刷新或成功为 null。 */
    private fun ensureCache(): String? = synchronized(lock) {
        val ttlMs = ctx.config.dfTtlHours * 3600_000L
        val fresh = cacheFile.isFile && System.currentTimeMillis() - cacheFile.lastModified() < ttlMs
        if (fresh) return null
        val tmp = File(cacheFile.parentFile, "divingfish-music.json.tmp")
        return try {
            val bytes = download(ctx.config.dfMusicUrl, 8 * 1024 * 1024)
            val arr = JSONArray(String(bytes, Charsets.UTF_8))
            if (arr.length() == 0) throw IllegalStateException("水鱼数据是空的")
            tmp.writeBytes(bytes)
            Files.move(
                tmp.toPath(), cacheFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
            )
            indexStamp = -1L
            ctx.log("水鱼曲目数据已更新：${arr.length()} 条")
            null
        } catch (e: Throwable) {
            runCatching { tmp.delete() }
            val message = e.message ?: e.toString()
            ctx.log("水鱼曲目数据更新失败：$message")
            if (cacheFile.isFile) null else message
        }
    }

    private fun indexSnapshot(): Map<String, List<JSONObject>> {
        val stamp = cacheFile.lastModified()
        if (stamp == indexStamp) return index
        val built = runCatching {
            val arr = JSONArray(cacheFile.readText(Charsets.UTF_8))
            val out = HashMap<String, MutableList<JSONObject>>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("title")
                if (name.isBlank()) continue
                out.getOrPut(normalize(name)) { mutableListOf() }.add(o)
            }
            out.mapValues { it.value.toList() }
        }.getOrDefault(emptyMap())
        index = built
        indexStamp = stamp
        return built
    }

    /* ─────────────────────────── 落雪曲目 ID ─────────────────────────── */

    /**
     * 谱面预览（v.awmc.cc）按落雪曲目 ID 取谱，和水鱼的 id 不是一套。
     * 这里按归一化曲名把两边对上，对不上返回 0，界面上就不显示入口。
     */
    private fun lxnsIdOf(title: String): Int {
        runCatching { ensureLxns() }
        return lxnsSnapshot()[normalize(title)] ?: 0
    }

    private fun ensureLxns() = synchronized(lock) {
        val ttlMs = ctx.config.dfTtlHours * 3600_000L
        val fresh = lxnsFile.isFile && System.currentTimeMillis() - lxnsFile.lastModified() < ttlMs
        if (fresh) return@synchronized
        val tmp = File(lxnsFile.parentFile, "lxns-songs.json.tmp")
        runCatching {
            val bytes = download(LXNS_SONG_LIST, 8 * 1024 * 1024)
            val songs = JSONObject(String(bytes, Charsets.UTF_8)).optJSONArray("songs")
            if (songs == null || songs.length() == 0) throw IllegalStateException("落雪曲目列表是空的")
            tmp.writeBytes(bytes)
            Files.move(
                tmp.toPath(), lxnsFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
            )
            lxnsStamp = -1L
            ctx.log("落雪曲目列表已更新：${songs.length()} 条")
        }.onFailure {
            runCatching { tmp.delete() }
            ctx.log("落雪曲目列表更新失败：${it.message}")
        }
    }

    private fun lxnsSnapshot(): Map<String, Int> {
        val stamp = lxnsFile.lastModified()
        if (stamp == lxnsStamp) return lxnsIndex
        val built = runCatching {
            val arr = JSONObject(lxnsFile.readText(Charsets.UTF_8)).optJSONArray("songs") ?: JSONArray()
            val out = HashMap<String, Int>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optInt("id")
                val name = o.optString("title")
                if (id <= 0 || name.isBlank()) continue
                out.putIfAbsent(normalize(name), id)
            }
            out
        }.getOrDefault(emptyMap())
        lxnsIndex = built
        lxnsStamp = stamp
        return built
    }

    /* ─────────────────────────── 封面代理 ─────────────────────────── */

    private fun cover(exchange: HttpExchange) {
        val id = http.query(exchange, "id").trim()
        if (!id.matches(Regex("^\\d{1,8}$"))) return http.error(exchange, 400, "曲目 id 不合法")
        val local = File(coverDir, "$id.png")
        if (!local.isFile) {
            coverDir.mkdirs()
            val url = ctx.config.dfCoverBase.trimEnd('/') + "/$id.png"
            val ok = runCatching { download(url, 4 * 1024 * 1024) }.fold(
                onSuccess = { bytes -> runCatching { local.writeBytes(bytes) }.isSuccess },
                onFailure = { false }
            )
            if (!ok) return http.error(exchange, 502, "封面下载失败")
        }
        val bytes = local.readBytes()
        exchange.responseHeaders.add("Content-Type", "image/png")
        exchange.responseHeaders.add("Cache-Control", "public, max-age=604800")
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    /* ─────────────────────────── 下载 ─────────────────────────── */

    private fun download(url: String, maxBytes: Int): ByteArray =
        runCatching { fetch(url, maxBytes, null) }.recoverCatching { e ->
            if (!isTrustFailure(e)) throw e
            fetch(url, maxBytes, windowsSslContext)
        }.getOrThrow()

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

    private fun fetch(url: String, maxBytes: Int, ssl: javax.net.ssl.SSLContext?): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        if (ssl != null && conn is javax.net.ssl.HttpsURLConnection) {
            conn.sslSocketFactory = ssl.socketFactory
        }
        conn.connectTimeout = 10_000
        conn.readTimeout = 25_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "MaiDesktop/1.0")
        try {
            val code = conn.responseCode
            if (code != 200) throw IllegalStateException("HTTP $code")
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > maxBytes) throw IllegalStateException("内容超过 ${maxBytes / 1024}KB")
                }
            }
            return out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }
}
