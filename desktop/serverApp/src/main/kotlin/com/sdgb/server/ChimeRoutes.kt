package com.sdgb.server

import com.sdgb.shared.Api
import com.sdgb.shared.UserDto
import com.sun.net.httpserver.HttpExchange
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 机台扫码登号（chime）。
 *
 * 流程：手机端 `POST /api/chime/qr` 拿到二维码（SGWC + SDGB + 12 位时间戳 + 随机 hex），
 * 机台摄像头扫码后由 mai-gateway 调 `GET /api/chime/resolve?code=<hex>` 换成 userID + token。
 *
 * 二维码 15 分钟有效：手机端倒计时、这里按 [ServerConfig.chimeTtlSec] 判过期、网关再判一次。
 */
class ChimeRoutes(private val ctx: ServerContext) {

    private data class Session(
        val hash: String,
        val userId: Long,
        val token: String,
        val ownerId: String,
        val accountName: String,
        val createdAt: Long,
        val expiresAt: Long
    )

    private val http = ctx.http
    private val sessions = ConcurrentHashMap<String, Session>()
    private val random = SecureRandom()

    private val paths = setOf(Api.CHIME_QR, Api.CHIME_RESOLVE)

    /** @return true 表示这个请求已被本路由处理。 */
    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto?): Boolean {
        if (path !in paths) return false
        if (path == Api.CHIME_RESOLVE) {
            if (method != "GET" && method != "POST") return false
            resolve(exchange)
            return true
        }
        if (user == null) {
            http.error(exchange, 401, "请先登录")
            return true
        }
        if (method != "POST") {
            http.error(exchange, 405, "只支持 POST")
            return true
        }
        createQr(exchange, user)
        return true
    }

    /* ─────────────────────────── 手机端取二维码 ─────────────────────────── */

    private fun createQr(exchange: HttpExchange, user: UserDto) {
        val body = http.readJson(exchange)
        val data = ctx.store.dataOf(user.localId)
        val localId = body.optString("accountLocalId").ifBlank { data.currentAccountId }
        val account = data.accounts.firstOrNull { it.localId == localId } ?: data.accounts.firstOrNull()
        if (account == null) {
            return http.error(exchange, 409, "还没有舞萌账号，先在首页扫码添加")
        }
        val aimeId = account.userId.trim().toLongOrNull()
        if (aimeId == null || aimeId <= 0L) {
            return http.error(exchange, 409, "账号「${account.name}」没有可用的 userID，先从网关读一次详情")
        }

        val now = System.currentTimeMillis()
        sessions.entries.removeIf { it.value.expiresAt <= now }

        val ttl = ctx.config.chimeTtlSec
        val hash = hex(12)
        val token = alnum(20)
        val ts = SimpleDateFormat("yyMMddHHmmss", Locale.ROOT).format(Date(now))
        sessions[hash] = Session(
            hash = hash,
            userId = aimeId,
            token = token,
            ownerId = user.localId,
            accountName = account.name,
            createdAt = now,
            expiresAt = now + ttl * 1000L
        )
        ctx.log("生成登号二维码：${account.name}（userID=$aimeId，${ttl / 60} 分钟有效）")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("code", QR_PREFIX + "SDGB" + ts + hash)
                .put("expiresAt", now + ttl * 1000L)
                .put("ttlSeconds", ttl)
                .put("userId", aimeId)
                .put("name", account.name)
        )
    }

    /* ─────────────────────────── 网关兑换 ─────────────────────────── */

    private fun resolve(exchange: HttpExchange) {
        if (!authorized(exchange)) {
            return http.error(exchange, 403, "网关令牌不正确")
        }
        val raw = if (exchange.requestMethod == "GET") {
            http.query(exchange, "code")
        } else {
            http.readJson(exchange).optString("code")
        }.trim()
        if (raw.isBlank()) return http.error(exchange, 400, "缺少二维码内容 code")
        // 机台发来的 qrCode 已经去掉前 20 位；手机端也可能贴整串，这里都兼容
        val hash = if (raw.length > 20 && raw.startsWith(QR_PREFIX, ignoreCase = true)) raw.substring(20) else raw

        val session = sessions[hash]
        if (session == null) {
            ctx.log("二维码兑换失败：未找到（${hash.take(6)}…）")
            return http.error(exchange, 404, "二维码无效，请在手机端重新生成")
        }
        if (session.expiresAt <= System.currentTimeMillis()) {
            sessions.remove(hash)
            ctx.log("二维码兑换失败：已过期（${session.accountName}）")
            return http.error(exchange, 410, "二维码已过期，请在手机端重新生成")
        }
        ctx.log("二维码兑换成功：${session.accountName} → userID=${session.userId}")
        http.respond(
            exchange, 200, JSONObject()
                .put("ok", true)
                .put("userID", session.userId)
                .put("token", session.token)
                .put("expiresAt", session.expiresAt)
        )
    }

    /** 配了 GatewayToken 就必须带对；没配则只允许本机网关调用。 */
    private fun authorized(exchange: HttpExchange): Boolean {
        val expected = ctx.config.chimeGatewayToken
        if (expected.isNotBlank()) return http.bearer(exchange) == expected
        return exchange.remoteAddress?.address?.isLoopbackAddress == true
    }

    private fun hex(bytes: Int): String {
        val buf = ByteArray(bytes)
        random.nextBytes(buf)
        return buf.joinToString("") { "%02x".format(it) }
    }

    private fun alnum(length: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val sb = StringBuilder(length)
        repeat(length) { sb.append(chars[random.nextInt(chars.length)]) }
        return sb.toString()
    }

    private companion object {
        /** 二维码前 4 位；后面依次是 4 位 gameId 和 12 位 yyMMddHHmmss。 */
        const val QR_PREFIX = "SGWC"
    }
}
