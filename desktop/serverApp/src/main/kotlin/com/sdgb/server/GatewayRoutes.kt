package com.sdgb.server

import com.sdgb.shared.Api
import com.sdgb.shared.UserDto
import com.sun.net.httpserver.HttpExchange
import org.json.JSONObject

/**
 * 网关接入：状态、抓包条目、账号资料、扫码登号。
 *
 * 二维码 15 分钟有效期做三层校验：手机端倒计时、这里比对 scannedAt、网关按 TtlSeconds 再判一次。
 */
class GatewayRoutes(private val ctx: ServerContext) {

    private val http = ctx.http

    private val paths = setOf(
        Api.GATEWAY_STATUS, Api.GATEWAY_ENTRIES, Api.GATEWAY_PROFILE, Api.GATEWAY_LOGIN
    )

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto): Boolean {
        if (path !in paths) return false
        val gateway = ctx.gateway
        when {
            path == Api.GATEWAY_STATUS && method == "GET" -> {
                if (gateway == null) {
                    http.respond(
                        exchange, 200, JSONObject()
                            .put("configured", false)
                            .put("running", false)
                            .put(
                                "detail",
                                "没找到 gateway.js，可用 MAI_GATEWAY_PATH 或 server.ini [gateway] Script 指定"
                            )
                    )
                } else {
                    http.respond(exchange, 200, gateway.status().put("configured", true))
                }
            }

            path == Api.GATEWAY_ENTRIES && method == "GET" -> {
                if (gateway == null) return http.error(exchange, 400, "未配置网关").let { true }
                val limit = http.queryInt(exchange, "limit", 20, 1, 200)
                gateway.entries(limit).fold(
                    onSuccess = { http.respondRaw(exchange, 200, it.toString()) },
                    onFailure = { http.error(exchange, 502, it.message ?: "网关不可达") }
                )
            }

            path == Api.GATEWAY_PROFILE && method == "GET" -> {
                if (gateway == null) return http.error(exchange, 400, "未配置网关").let { true }
                gateway.profile(http.query(exchange, "userId")).fold(
                    onSuccess = { http.respond(exchange, 200, it) },
                    onFailure = { http.error(exchange, 404, it.message ?: "没有抓到账号资料") }
                )
            }

            path == Api.GATEWAY_LOGIN && method == "POST" -> {
                if (gateway == null) return http.error(exchange, 400, "未配置网关").let { true }
                val body = http.readJson(exchange)
                val code = body.optString("code").trim()
                if (code.isBlank()) return http.error(exchange, 400, "缺少二维码内容").let { true }
                val userId = body.optString("userId")
                val scannedAt = body.optLong("scannedAt", System.currentTimeMillis())
                if (System.currentTimeMillis() - scannedAt > 15 * 60_000L) {
                    return http.error(exchange, 410, "二维码已超过 15 分钟，请重新扫码").let { true }
                }
                gateway.login(code, userId).fold(
                    onSuccess = { raw ->
                        val out = JSONObject()
                            .put("ok", true)
                            .put("status", raw.optInt("status"))
                        runCatching { gateway.profile(userId).getOrThrow() }
                            .onSuccess { out.put("profile", it) }
                        ctx.log("扫码登号成功（${if (userId.isBlank()) "未指定账号" else userId}）")
                        http.respond(exchange, 200, out)
                    },
                    onFailure = { e ->
                        val message = e.message ?: "登录失败"
                        val expired = message.contains("过期")
                        http.error(exchange, if (expired) 410 else 502, message)
                    }
                )
            }

            else -> http.error(exchange, 404, "未知接口 $path")
        }
        return true
    }
}
