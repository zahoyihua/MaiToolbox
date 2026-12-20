package com.sdgb.server

import com.sdgb.shared.UserDto
import com.sun.net.httpserver.HttpExchange
import org.json.JSONObject

/** 外部程序（默认就是 mai-gateway）的启停与只读抓包。 */
class ToolRoutes(private val ctx: ServerContext) {

    private val http = ctx.http

    companion object {
        const val STATUS = "/api/tool/status"
        const val START = "/api/tool/start"
        const val STOP = "/api/tool/stop"
        const val CAPTURES = "/api/tool/captures"
        private val paths = setOf(STATUS, START, STOP, CAPTURES)
    }

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto): Boolean {
        if (path !in paths) return false
        val tool = ctx.tool
        when {
            path == STATUS && method == "GET" -> {
                val status = tool?.status()
                http.respond(
                    exchange, 200, JSONObject()
                        .put("configured", tool != null)
                        .put("name", tool?.displayName ?: "")
                        .put("running", status?.running ?: false)
                        .put("detail", status?.detail ?: "未配置外部程序")
                )
            }

            path == START && method == "POST" -> {
                if (tool == null) return http.error(exchange, 400, "未配置外部程序").let { true }
                val result = tool.start()
                result.onSuccess { ctx.log("外部程序已启动：${tool.displayName}") }
                http.respond(
                    exchange,
                    if (result.isSuccess) 200 else 500,
                    JSONObject()
                        .put("ok", result.isSuccess)
                        .put("message", result.getOrElse { it.message ?: "启动失败" })
                )
            }

            path == STOP && method == "POST" -> {
                if (tool == null) return http.error(exchange, 400, "未配置外部程序").let { true }
                val result = tool.stop()
                result.onSuccess { ctx.log("外部程序已停止：${tool.displayName}") }
                http.respond(
                    exchange,
                    if (result.isSuccess) 200 else 500,
                    JSONObject()
                        .put("ok", result.isSuccess)
                        .put("message", result.getOrElse { it.message ?: "停止失败" })
                )
            }

            path == CAPTURES && method == "GET" -> {
                if (tool == null) return http.error(exchange, 400, "未配置外部程序").let { true }
                val limit = http.queryInt(exchange, "limit", 20, 1, 100)
                tool.read(limit).fold(
                    onSuccess = { raw -> http.respondRaw(exchange, 200, raw) },
                    onFailure = { http.error(exchange, 502, it.message ?: "读取失败") }
                )
            }

            else -> http.error(exchange, 404, "未知接口 $path")
        }
        return true
    }
}
