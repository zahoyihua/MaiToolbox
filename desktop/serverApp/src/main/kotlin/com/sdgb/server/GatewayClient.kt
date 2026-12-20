package com.sdgb.server

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * mai-gateway 的接入层。
 *
 * 只做三件事：
 *  1. 从 gateway.ini 读管理端口 / 抓包目录 / token 文件（不再写死 8099）；
 *  2. 通过管理口拿最近条目；
 *  3. 直接从 data 目录的 jsonl 抓包文件里解析游戏抓到的账号资料（完整报文，不受管理页预览长度限制）。
 *
 * 解析不到就明确返回失败，不编造数据。
 */
class GatewayClient(val script: File) {

    val dir: File = script.parentFile
    private val ini: Map<String, Map<String, String>> = parseIni(File(dir, "gateway.ini"))

    private fun value(section: String, key: String, def: String = ""): String =
        ini[section]?.get(key)?.takeIf { it.isNotBlank() } ?: def

    val adminPort: Int = value("gateway", "adminport", "8099").toIntOrNull() ?: 8099
    val adminBase: String = "http://127.0.0.1:$adminPort"
    val captureDir: File = File(dir, value("gateway", "capturedir", "data")).let {
        if (it.isAbsolute) it else File(dir, it.path)
    }
    val tokenFile: File = File(captureDir, "admin.token")

    private fun token(): String = runCatching {
        tokenFile.takeIf { it.exists() }?.readText(Charsets.UTF_8)?.trim().orEmpty()
    }.getOrDefault("")

    /** 网关是否可达（管理口能返回 JSON 即视为运行中）。 */
    fun status(): JSONObject {
        val out = JSONObject()
            .put("configured", true)
            .put("script", script.path)
            .put("adminBase", adminBase)
            .put("captureDir", captureDir.path)
        val probe = runCatching {
            val text = httpGet("$adminBase/api/entries?limit=1")
            JSONObject(text)
        }
        out.put("running", probe.isSuccess)
        if (probe.isSuccess) {
            out.put("total", probe.getOrThrow().optInt("total"))
        } else {
            out.put("detail", probe.exceptionOrNull()?.message ?: "网关未运行")
        }
        return out
    }

    /** 管理口是否已经在应答（启动就绪判断用）。 */
    fun adminReachable(): Boolean = runCatching {
        JSONObject(httpGet("$adminBase/api/entries?limit=1"))
        true
    }.getOrDefault(false)

    /** 管理口的最近条目（只有预览，完整报文在 jsonl 里）。 */
    fun entries(limit: Int): Result<JSONObject> = runCatching {
        JSONObject(httpGet("$adminBase/api/entries?limit=${limit.coerceIn(1, 200)}"))
    }

    /**
     * 把手机扫到的二维码内容交给网关，由网关向你的服务器发起登录。
     * 过期判断网关也会做一次，这里只是转发并翻译错误。
     */
    fun login(code: String, userId: String): Result<JSONObject> = runCatching {
        val payload = JSONObject().put("code", code).put("userId", userId).toString()
        val text = httpRequest("POST", "$adminBase/api/login/qr", payload)
        val json = JSONObject(text)
        if (!json.optBoolean("ok")) {
            val upstream = json.optString("body")
            val msg = json.optString("error").ifBlank {
                if (upstream.isNotBlank()) "登录被拒绝：$upstream" else "登录失败 HTTP ${json.optInt("status")}"
            }
            error(msg)
        }
        json
    }

    /**
     * 从抓包文件里找账号资料。优先取最近、path 像“用户资料/登录”的记录。
     * @param userId 指定 userId 时只接受匹配的记录；为空则取最新一条能解析出东西的。
     */
    fun profile(userId: String = ""): Result<JSONObject> = runCatching {
        val files = captureDir.listFiles { f ->
            f.isFile && f.name.startsWith("all") && f.name.endsWith(".jsonl")
        }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (files.isEmpty()) error("抓包目录里还没有数据：${captureDir.path}")

        var best: JSONObject? = null
        var bestPath = ""
        var bestTs = ""
        for (file in files.take(4)) {
            for (line in tailLines(file, 400)) {
                val rec = runCatching { JSONObject(line) }.getOrNull() ?: continue
                val path = rec.optString("path")
                val bodies = listOf(rec.optString("respBodyText"), rec.optString("reqBodyText"))
                for (body in bodies) {
                    if (body.isBlank()) continue
                    val found = extractAccount(body) ?: continue
                    val foundUser = found.optString("userId")
                    if (userId.isNotBlank() && foundUser.isNotBlank() && foundUser != userId) continue
                    if (userId.isNotBlank() && foundUser.isBlank()) continue
                    // 有更多字段的优先；字段数相同则保留更新的
                    if (best == null || found.length() >= best!!.length()) {
                        best = found
                        bestPath = path
                        bestTs = rec.optString("ts")
                    }
                }
            }
            if (best != null && best!!.optString("userId").isNotBlank() && userId.isNotBlank()) break
        }
        val result = best ?: error(
            "网关还没有抓到账号资料。先在游戏里登录一次（网关保持运行、encryption 配成 none 才能读到明文）"
        )
        result.put("sourcePath", bestPath).put("sourceTs", bestTs).put("captureDir", captureDir.path)
    }

    /** 在任意 JSON 文本里递归找账号字段，找不到返回 null。 */
    private fun extractAccount(text: String): JSONObject? {
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: runCatching { JSONArray(text) }.getOrNull()
            ?: return null
        val out = JSONObject()
        collect(root, out)
        return if (out.length() == 0) null else out
    }

    private fun collect(node: Any?, out: JSONObject) {
        when (node) {
            is JSONObject -> {
                for (key in node.keys()) {
                    val v = node.opt(key)
                    if (v is JSONObject || v is JSONArray) {
                        collect(v, out)
                    } else if (v != null && v != JSONObject.NULL) {
                        aliasOf(key)?.let { field ->
                            if (!out.has(field) && readable(v)) out.put(field, v)
                        }
                    }
                }
            }
            is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), out)
        }
    }

    private fun readable(v: Any): Boolean = when (v) {
        is String -> v.isNotBlank() && v.length <= 64
        is Int, is Long -> true
        is Double -> v > 0
        is Boolean -> true
        else -> false
    }

    private fun aliasOf(key: String): String? = when (key.lowercase()) {
        "userid", "user_id" -> "userId"
        "username", "user_name", "playername", "nickname", "name" -> "name"
        "rating", "playerrating", "userrating" -> "rating"
        "playcount", "userplaycount", "playcounttotal" -> "playCount"
        "iconid", "usericonid" -> "iconId"
        "accesscode", "access_code" -> "accessCode"
        else -> null
    }

    private fun httpGet(url: String): String = httpRequest("GET", url)

    private fun httpRequest(method: String, url: String, body: String? = null): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 1500
            readTimeout = 20000
            setRequestProperty("Accept", "application/json")
            token().takeIf { it.isNotBlank() }?.let { setRequestProperty("x-admin-token", it) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        return try {
            val code = connection.responseCode
            val text = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                // 网关会把“二维码已过期”等说明放在 JSON 的 error 里
                val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()
                error(msg?.takeIf { it.isNotBlank() } ?: "网关管理口 HTTP $code")
            }
            text
        } finally {
            connection.disconnect()
        }
    }

    /** 从文件尾部读最多 maxLines 行，避免把几 MB 的 jsonl 全读进内存。 */
    private fun tailLines(file: File, maxLines: Int): List<String> {
        val maxBytes = 4L * 1024 * 1024
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                val start = (len - maxBytes).coerceAtLeast(0)
                raf.seek(start)
                val bytes = ByteArray((len - start).toInt())
                raf.readFully(bytes)
                val text = String(bytes, Charsets.UTF_8)
                val lines = text.split('\n')
                // 从文件中间开始时第一行可能不完整，丢掉
                (if (start > 0) lines.drop(1) else lines)
                    .filter { it.isNotBlank() }
                    .takeLast(maxLines)
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private fun parseIni(file: File): Map<String, Map<String, String>> {
            if (!file.exists()) return emptyMap()
            val out = mutableMapOf<String, MutableMap<String, String>>()
            var section = "default"
            file.readLines(Charsets.UTF_8).forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) return@forEach
                val header = Regex("^\\[(.+)]$").find(line)
                if (header != null) {
                    section = header.groupValues[1].trim().lowercase()
                    out.getOrPut(section) { mutableMapOf() }
                } else {
                    val idx = line.indexOf('=')
                    if (idx > 0) {
                        out.getOrPut(section) { mutableMapOf() }[line.substring(0, idx).trim().lowercase()] =
                            line.substring(idx + 1).trim()
                    }
                }
            }
            return out
        }

        /**
         * 找 gateway.js：显式路径 > -Dmai.gateway.path > MAI_GATEWAY_PATH > 工程同级目录 mai-gateway。
         * @param explicit 来自 server.ini / 命令行，传目录也可以
         */
        fun locate(explicit: File? = null): GatewayClient? {
            val raw = explicit
                ?: (System.getProperty("mai.gateway.path") ?: System.getenv("MAI_GATEWAY_PATH"))
                    ?.takeIf { it.isNotBlank() }?.let(::File)
            val explicitScript = raw?.let { if (it.isDirectory) File(it, "gateway.js") else it }
            val candidates = buildList {
                if (explicitScript != null) add(explicitScript)
                val cwd = File(System.getProperty("user.dir"))
                add(File(cwd, "mai-gateway/gateway.js"))
                cwd.parentFile?.let { add(File(it, "mai-gateway/gateway.js")) }
                add(File(System.getProperty("user.home"), "Desktop/mai-gateway/gateway.js"))
            }
            val script = candidates.firstOrNull { it.isFile } ?: return null
            return GatewayClient(script)
        }
    }
}

/** 把网关包装成进程管理 + ExternalTool。 */
object GatewaySetup {
    fun client(config: ServerConfig): GatewayClient? = GatewayClient.locate(config.gatewayScript)

    fun process(
        client: GatewayClient?,
        config: ServerConfig,
        log: (String) -> Unit
    ): GatewayProcess? = client?.let { GatewayProcess(it, config.nodeExe, log) }

    fun tool(client: GatewayClient?, process: GatewayProcess?): ExternalTool? =
        if (client != null && process != null) GatewayTool(client, process) else null
}
