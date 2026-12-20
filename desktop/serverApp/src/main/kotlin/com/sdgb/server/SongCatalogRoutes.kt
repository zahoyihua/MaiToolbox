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

/**
 * 国服曲库。
 *
 * 数据源：CrazyKidCN/maimaiDX-CN-songs-database 的 maidata.json（1324 首，含 STD/DX 等级、分类、版本、封面文件名）。
 * 服务端下载一次后缓存到数据目录，手机端通过 [Api.SONGS] 读取；封面走 [Api.SONG_COVER] 代理并落盘，
 * 手机就不必直连 GitHub。
 */
class SongCatalogRoutes(private val ctx: ServerContext) {

    private val http = ctx.http
    private val cacheFile = File(ctx.config.dataDir, "songs.json")
    private val coverDir = File(ctx.config.dataDir, "covers")
    private val lock = Any()

    private val coverName = Regex("^[A-Za-z0-9_.-]{1,80}\\.(png|jpg|jpeg)$", RegexOption.IGNORE_CASE)

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto?): Boolean {
        when (path) {
            Api.SONGS -> {
                if (method != "GET") return false
                if (user == null) {
                    http.error(exchange, 401, "请先登录")
                    return true
                }
                list(exchange)
            }

            Api.SONG_COVER -> {
                if (method != "GET") return false
                cover(exchange)
            }

            else -> return false
        }
        return true
    }

    /* ─────────────────────────── 曲库 JSON ─────────────────────────── */

    private fun list(exchange: HttpExchange) {
        val force = http.query(exchange, "refresh") == "1"
        val ttlMs = ctx.config.songsTtlHours * 3600_000L
        val cached = cacheFile.isFile
        val fresh = cached && System.currentTimeMillis() - cacheFile.lastModified() < ttlMs

        var refreshError: String? = null
        if (!fresh || force) {
            refreshError = refresh()
        }
        if (!cacheFile.isFile) {
            return http.error(exchange, 502, refreshError ?: "曲库不可用")
        }
        val songs = runCatching { JSONArray(cacheFile.readText(Charsets.UTF_8)) }.getOrElse {
            return http.error(exchange, 500, "曲库缓存损坏：${it.message}")
        }
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("count", songs.length())
                .put("updatedAt", cacheFile.lastModified())
                .put("stale", !fresh)
                .put("refreshError", refreshError ?: JSONObject.NULL)
                .put("songs", songs)
        )
    }

    /** @return 出错说明；成功为 null。 */
    private fun refresh(): String? = synchronized(lock) {
        val tmp = File(cacheFile.parentFile, "songs.json.tmp")
        return try {
            val bytes = download(ctx.config.songsUrl, 20 * 1024 * 1024)
            val text = String(bytes, Charsets.UTF_8)
            val arr = JSONArray(text)
            if (arr.length() == 0) throw IllegalStateException("曲库是空的")
            tmp.writeBytes(bytes)
            Files.move(
                tmp.toPath(), cacheFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
            )
            ctx.log("曲库已更新：${arr.length()} 首")
            null
        } catch (e: Throwable) {
            runCatching { tmp.delete() }
            val message = e.message ?: e.toString()
            ctx.log("曲库更新失败：$message")
            message
        }
    }

    /* ─────────────────────────── 封面代理 ─────────────────────────── */

    private fun cover(exchange: HttpExchange) {
        val name = http.query(exchange, "file").trim()
        if (!coverName.matches(name)) {
            return http.error(exchange, 400, "封面文件名不合法")
        }
        val local = File(coverDir, name)
        if (!local.isFile) {
            coverDir.mkdirs()
            val url = ctx.config.songsCoverBase.trimEnd('/') + "/" + name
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

    /** 简单 GET，跟随跳转，限制最大字节数。 */
    private fun download(url: String, maxBytes: Int): ByteArray {
        return runCatching { fetch(url, maxBytes, null) }.recoverCatching { e ->
            // 有些机器的 JDK 证书库不跟系统走（PKIX），退一步用 Windows 根证书
            if (!isTrustFailure(e)) throw e
            fetch(url, maxBytes, windowsSslContext)
        }.getOrThrow()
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

    private fun fetch(url: String, maxBytes: Int, ssl: javax.net.ssl.SSLContext?): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        if (ssl != null && conn is javax.net.ssl.HttpsURLConnection) {
            conn.sslSocketFactory = ssl.socketFactory
        }
        conn.connectTimeout = 10_000
        conn.readTimeout = 20_000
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
