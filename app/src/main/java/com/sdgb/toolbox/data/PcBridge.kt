package com.sdgb.toolbox.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 与电脑端服务（Maiba 服务端）通信的最小契约。
 * 手机端只负责界面与本地缓存，真正的成绩抓取与上传都在电脑端完成。
 */
interface PcBridge {
    /** 探测服务是否在线。 */
    suspend fun ping(config: PcConfig): Result<String>

    /** 拉取账号资料。 */
    suspend fun fetchProfile(config: PcConfig): Result<MaiAccount>

    /** 上传本地成绩。 */
    suspend fun uploadScores(
        config: PcConfig,
        account: MaiAccount,
        tracks: List<UploadTrack>
    ): Result<String>
}

class HttpPcBridge : PcBridge {

    override suspend fun ping(config: PcConfig): Result<String> =
        request(config, path = "/api/ping", method = "GET")

    override suspend fun fetchProfile(config: PcConfig): Result<MaiAccount> =
        request(config, path = "/api/profile", method = "GET").map { body ->
            val obj = JSONObject(body)
            MaiAccount(
                userId = obj.optString("userId"),
                name = obj.optString("name"),
                rating = obj.optInt("rating"),
                playCount = obj.optInt("playCount"),
                iconId = obj.optInt("iconId")
            )
        }

    override suspend fun uploadScores(
        config: PcConfig,
        account: MaiAccount,
        tracks: List<UploadTrack>
    ): Result<String> {
        val payload = JSONObject().apply {
            put("userId", account.userId)
            put("name", account.name)
            put("placeId", config.placeId)
            put("clientId", config.clientId)
            put("tracks", JSONArray().apply { tracks.forEach { put(it.toJson()) } })
        }
        return request(
            config = config,
            path = "/api/upload",
            method = "POST",
            body = payload.toString()
        )
    }

    private suspend fun request(
        config: PcConfig,
        path: String,
        method: String,
        body: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(config.baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000
                readTimeout = 15000
                setRequestProperty("Accept", "application/json")
                if (config.token.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${config.token}")
                }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            connection.disconnect()
            if (code in 200..299) text else throw IllegalStateException("HTTP $code：$text")
        }
    }
}

/** 全局单例，界面层直接拿来用。 */
object BridgeHolder {
    val bridge: PcBridge = HttpPcBridge()
}
