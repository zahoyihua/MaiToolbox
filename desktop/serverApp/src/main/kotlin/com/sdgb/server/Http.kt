package com.sdgb.server

import com.sun.net.httpserver.HttpExchange
import org.json.JSONObject
import java.net.URLDecoder

/** 请求体超过上限时抛出，路由层翻成 413。 */
class BodyTooLarge : RuntimeException("请求体过大")

/**
 * HTTP 收发的公共部分：鉴权头、JSON 读取、统一响应与 CORS。
 * 路由只关心业务，不再各自处理字节流。
 */
class HttpResponder(
    private val corsOrigin: String,
    private val log: (String) -> Unit
) {
    companion object {
        /** 单次请求体上限，防止手机端上传超大包把内存打满。 */
        const val MAX_BODY_BYTES = 1024 * 1024
    }

    fun bearer(exchange: HttpExchange): String =
        (exchange.requestHeaders.getFirst("Authorization") ?: "")
            .removePrefix("Bearer")
            .trim()

    fun readJson(exchange: HttpExchange): JSONObject {
        val declared = exchange.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
        if (declared != null && declared > MAX_BODY_BYTES) throw BodyTooLarge()
        val bytes = exchange.requestBody.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_BODY_BYTES) throw BodyTooLarge()
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
        val text = String(bytes, Charsets.UTF_8)
        return runCatching { JSONObject(text.ifBlank { "{}" }) }.getOrDefault(JSONObject())
    }

    fun respond(exchange: HttpExchange, code: Int, body: JSONObject) =
        respondRaw(exchange, code, body.toString())

    fun respondRaw(exchange: HttpExchange, code: Int, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        if (corsOrigin.isNotBlank()) {
            exchange.responseHeaders.add("Access-Control-Allow-Origin", corsOrigin)
            exchange.responseHeaders.add("Access-Control-Allow-Headers", "Authorization, Content-Type")
            exchange.responseHeaders.add(
                "Access-Control-Allow-Methods",
                "GET, POST, PUT, DELETE, OPTIONS"
            )
        }
        if (code == 204) {
            exchange.sendResponseHeaders(204, -1)
        } else {
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        log("${exchange.requestMethod} ${exchange.requestURI.path} -> $code")
    }

    fun error(exchange: HttpExchange, code: Int, message: String) =
        respond(exchange, code, JSONObject().put("error", message))

    fun query(exchange: HttpExchange, name: String): String =
        exchange.requestURI.query
            ?.split('&')
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.let { URLDecoder.decode(it, "UTF-8") }
            .orEmpty()

    fun queryInt(exchange: HttpExchange, name: String, def: Int, min: Int, max: Int): Int =
        query(exchange, name).toIntOrNull()?.coerceIn(min, max) ?: def
}
