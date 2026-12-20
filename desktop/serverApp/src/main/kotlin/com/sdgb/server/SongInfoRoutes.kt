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
 * 曲目详情（落雪查分器的公开谱面数据）。
 *
 * 国服曲库里只有曲名与等级，没有 BPM、谱师、音符数量；这些从落雪的
 * `song/list?notes=true` 补齐：电脑端下载一次缓存 24 小时，手机端按曲名查询。
 * 匹配用归一化曲名（忽略大小写、空格与全/半角）。
 *
 * 落雪的曲目 ID 同时也是谱面预览页和封面资源的 ID，所以一并回给手机端。
 */
class SongInfoRoutes(private val ctx: ServerContext) {

    private companion object {
        const val SONG_LIST = "https://maimai.lxns.net/api/v0/maimai/song/list?notes=true"
        const val JACKET_BASE = "https://assets2.lxns.net/maimai/jacket"
    }

    private val http = ctx.http
    private val cacheFile = File(ctx.config.dataDir, "lxns-songs.json")
    private val jacketDir = File(ctx.config.dataDir, "lxns-jackets")
    private val lock = Any()

    /** 归一化曲名 → 落雪曲目。 */
    private var index: Map<String, List<JSONObject>> = emptyMap()
    private var indexStamp = -1L

    /** 版本号 → 版本名；分类代码 → 中文分类名。 */
    private var versionNames: Map<Int, String> = emptyMap()
    private var genreNames: Map<String, String> = emptyMap()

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
        if (!cacheFile.isFile) {
            return http.error(exchange, 502, ensureError ?: "落雪曲目数据不可用")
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
        val chosen = candidates.first()
        val id = chosen.optInt("id")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("found", true)
                .put("refreshError", ensureError ?: JSONObject.NULL)
                .put("song", convert(chosen, type))
                .put("coverPath", Api.SONG_INFO_COVER + "?id=" + id)
                .put("lxnsId", id)
        )
    }

    /**
     * 把落雪曲目折成手机端已有的「水鱼式」结构，避免两边同时改协议：
     * `basic_info`（艺术家/BPM/初出/发行）+ `level`/`ds`/`charts`。
     */
    private fun convert(song: JSONObject, type: String): JSONObject {
        val (kind, diffs) = diffArray(song, type)
        val levels = JSONArray()
        val ds = JSONArray()
        val charts = JSONArray()
        for (i in 0 until diffs.length()) {
            val d = diffs.optJSONObject(i) ?: continue
            levels.put(d.optString("level"))
            ds.put(d.optDouble("level_value", 0.0))
            val notes = d.optJSONObject("notes")
            charts.put(
                JSONObject()
                    .put(
                        "notes", JSONArray().apply {
                            put(notes?.optInt("tap") ?: 0)
                            put(notes?.optInt("hold") ?: 0)
                            put(notes?.optInt("slide") ?: 0)
                            put(notes?.optInt("touch") ?: 0)
                            put(notes?.optInt("break") ?: 0)
                        }
                    )
                    .put(
                        "charter",
                        d.optString("note_designer").takeIf { it.isNotBlank() && it != "-" }.orEmpty()
                    )
            )
        }
        val genre = song.optString("genre")
        return JSONObject().apply {
            put("id", song.optInt("id").toString())
            put("title", song.optString("title"))
            put("type", kind)
            put(
                "basic_info", JSONObject()
                    .put("artist", song.optString("artist"))
                    .put("genre", genreNames[genre] ?: genre)
                    .put("bpm", song.optInt("bpm"))
                    .put("release_date", song.optString("release_date"))
                    .put("from", versionNames[song.optInt("version")] ?: "")
            )
            put("level", levels)
            put("ds", ds)
            put("charts", charts)
        }
    }

    /** 取标准 / DX 谱面；没有对应谱面时退到另一个。 */
    private fun diffArray(song: JSONObject, type: String): Pair<String, JSONArray> {
        val diffs = song.optJSONObject("difficulties")
        val std = diffs?.optJSONArray("standard") ?: JSONArray()
        val dx = diffs?.optJSONArray("dx") ?: JSONArray()
        return when {
            type == "SD" && std.length() > 0 -> "SD" to std
            type == "DX" && dx.length() > 0 -> "DX" to dx
            dx.length() > 0 -> "DX" to dx
            else -> "SD" to std
        }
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
        val ttlMs = ctx.config.songsTtlHours * 3600_000L
        val fresh = cacheFile.isFile && System.currentTimeMillis() - cacheFile.lastModified() < ttlMs
        if (fresh) return null
        val tmp = File(cacheFile.parentFile, "lxns-songs.json.tmp")
        return try {
            val bytes = download(SONG_LIST, 16 * 1024 * 1024)
            val songs = JSONObject(String(bytes, Charsets.UTF_8)).optJSONArray("songs")
            if (songs == null || songs.length() == 0) throw IllegalStateException("落雪曲目列表是空的")
            tmp.writeBytes(bytes)
            Files.move(
                tmp.toPath(), cacheFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
            )
            indexStamp = -1L
            ctx.log("落雪曲目数据已更新：${songs.length()} 条")
            null
        } catch (e: Throwable) {
            runCatching { tmp.delete() }
            val message = e.message ?: e.toString()
            ctx.log("落雪曲目数据更新失败：$message")
            if (cacheFile.isFile) null else message
        }
    }

    private fun indexSnapshot(): Map<String, List<JSONObject>> {
        val stamp = cacheFile.lastModified()
        if (stamp == indexStamp) return index
        val root = runCatching {
            JSONObject(cacheFile.readText(Charsets.UTF_8))
        }.getOrNull() ?: return index
        val arr = root.optJSONArray("songs") ?: JSONArray()
        val out = HashMap<String, MutableList<JSONObject>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("title")
            if (name.isBlank() || o.optInt("id") <= 0) continue
            out.getOrPut(normalize(name)) { mutableListOf() }.add(o)
        }
        index = out.mapValues { it.value.toList() }
        versionNames = buildVersionNames(root.optJSONArray("versions"))
        genreNames = buildGenreNames(root.optJSONArray("genres"))
        indexStamp = stamp
        return index
    }

    private fun buildVersionNames(arr: JSONArray?): Map<Int, String> {
        if (arr == null) return emptyMap()
        val out = HashMap<Int, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optInt("version")
            val title = o.optString("title")
            if (id > 0 && title.isNotBlank()) out[id] = title
        }
        return out
    }

    private fun buildGenreNames(arr: JSONArray?): Map<String, String> {
        if (arr == null) return emptyMap()
        val out = HashMap<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val code = o.optString("genre")
            val title = o.optString("title")
            if (code.isNotBlank() && title.isNotBlank()) out[code] = title
        }
        return out
    }

    /* ─────────────────────────── 封面代理 ─────────────────────────── */

    private fun cover(exchange: HttpExchange) {
        val id = http.query(exchange, "id").trim()
        if (!id.matches(Regex("^\\d{1,8}$"))) return http.error(exchange, 400, "曲目 id 不合法")
        val local = File(jacketDir, "$id.png")
        if (!local.isFile) {
            jacketDir.mkdirs()
            val url = "$JACKET_BASE/$id.png"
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
