package com.sdgb.server

import com.sdgb.shared.Api
import com.sdgb.shared.CodeDto
import com.sdgb.shared.SessionDto
import com.sdgb.shared.UserDto
import com.sdgb.shared.isEmail
import com.sdgb.shared.isPhone
import com.sun.net.httpserver.HttpExchange
import org.json.JSONObject
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * 注册 / 登录 / 会话。
 *
 * 验证码在开发模式下直接返回，正式模式下走 SMTP 或短信，
 * 投递放独立线程，避免把 HTTP 工作线程占十几秒。
 */
class AuthRoutes(private val ctx: ServerContext) {

    private val http = ctx.http
    private val store = ctx.store
    private val otpSender = Executors.newSingleThreadExecutor { r ->
        Thread(r, "otp-sender").apply { isDaemon = true }
    }

    fun shutdown() {
        otpSender.shutdownNow()
    }

    /** @return true 表示这个请求已被本路由处理。 */
    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto?): Boolean {
        if (user == null) {
            when {
                path == Api.AUTH_CODE && method == "POST" -> requestCode(exchange)
                path == Api.AUTH_REGISTER && method == "POST" -> register(exchange)
                path == Api.AUTH_LOGIN && method == "POST" -> login(exchange)
                path in publicPaths -> http.error(exchange, 404, "未知接口 $path")
                else -> return false
            }
            return true
        }
        when {
            path == Api.AUTH_ME && method == "GET" -> me(exchange, user)
            path == Api.AUTH_LOGOUT && method == "POST" -> logout(exchange)
            path in privatePaths -> http.error(exchange, 404, "未知接口 $path")
            else -> return false
        }
        return true
    }

    private val publicPaths = setOf(Api.AUTH_CODE, Api.AUTH_REGISTER, Api.AUTH_LOGIN)
    private val privatePaths = setOf(Api.AUTH_ME, Api.AUTH_LOGOUT)

    private fun me(exchange: HttpExchange, user: UserDto) {
        http.respond(
            exchange, 200, JSONObject()
                .put("user", user.toPublicJson())
                .put("data", ctx.dataScopeJson(user.localId))
        )
    }

    private fun logout(exchange: HttpExchange) {
        val token = http.bearer(exchange)
        store.update { it.copy(sessions = it.sessions.filterNot { s -> s.token == token }) }
        http.respond(exchange, 200, JSONObject().put("ok", true))
    }

    /* ─────────────────────────── 验证码 ─────────────────────────── */

    private fun requestCode(exchange: HttpExchange) {
        val body = http.readJson(exchange)
        val target = body.optString("target").trim()
        val channel = if (body.optString("channel") == "sms" || isPhone(target)) "sms" else "email"
        if (!isPhone(target) && !isEmail(target)) {
            return http.error(exchange, 400, "请填写正确的手机号或邮箱")
        }
        if (channel == "sms" && !isPhone(target)) {
            return http.error(exchange, 400, "短信验证码需要手机号")
        }
        val purpose = body.optString("purpose", "register")
        if (purpose == "register" && store.data.users.any { it.phone == target || it.email == target }) {
            return http.error(exchange, 409, "该账号已注册，请直接登录")
        }
        val code = (100000..999999).random().toString()
        val record = CodeDto(
            target = target,
            code = code,
            channel = channel,
            purpose = purpose,
            expiresAt = System.currentTimeMillis() + 5 * 60_000
        )
        store.update { it.copy(codes = (listOf(record) + it.codes).take(80)) }
        ctx.onChanged(store.data)

        val sender = store.data.sender
        if (sender.devMode) {
            val result = CodeSender.send(sender, target, channel, code)
            ctx.log(result.fold(
                onSuccess = { "验证码已投递：$target（$channel）" },
                onFailure = { "验证码投递失败：${it.message}" }
            ))
            http.respond(
                exchange, 200, JSONObject().apply {
                    put("ok", result.isSuccess)
                    put("devMode", true)
                    put("code", code)
                    if (result.isFailure) put("error", result.exceptionOrNull()?.message ?: "发送失败")
                }
            )
        } else {
            otpSender.execute {
                val result = CodeSender.send(sender, target, channel, code)
                ctx.log(result.fold(
                    onSuccess = { "验证码已投递：$target（$channel）" },
                    onFailure = { "验证码投递失败：${it.message}" }
                ))
            }
            http.respond(
                exchange, 200, JSONObject().apply {
                    put("ok", true)
                    put("devMode", false)
                    put("pending", true)
                }
            )
        }
    }

    /* ─────────────────────────── 注册 ─────────────────────────── */

    private fun register(exchange: HttpExchange) {
        val body = http.readJson(exchange)
        val phone = body.optString("phone").trim()
        val email = body.optString("email").trim()
        val password = body.optString("password")
        val code = body.optString("code").trim()
        val nickname = body.optString("nickname").trim()

        if (phone.isBlank() && email.isBlank()) {
            return http.error(exchange, 400, "请填写手机号或邮箱")
        }
        if (phone.isNotBlank() && !isPhone(phone)) {
            return http.error(exchange, 400, "手机号格式不正确")
        }
        if (email.isNotBlank() && !isEmail(email)) {
            return http.error(exchange, 400, "邮箱格式不正确")
        }
        if (password.length < 6) {
            return http.error(exchange, 400, "密码至少 6 位")
        }

        // 查重、验码、写入放在同一次 update 里，避免并发重复注册
        val target = if (phone.isNotBlank()) phone else email
        val salt = UUID.randomUUID().toString().replace("-", "")
        val passwordHash = hashPassword(password, salt)
        var conflict = false
        var codeBad = false
        var created: UserDto? = null
        var session: SessionDto? = null

        store.update { current ->
            val dup = current.users.any {
                (phone.isNotBlank() && it.phone == phone) || (email.isNotBlank() && it.email == email)
            }
            if (dup) {
                conflict = true
                return@update current
            }
            val matched = current.codes.firstOrNull {
                it.target == target && it.code == code && !it.used &&
                    it.expiresAt > System.currentTimeMillis()
            }
            if (matched == null) {
                codeBad = true
                return@update current
            }
            val user = UserDto(
                phone = phone,
                email = email,
                nickname = nickname.ifBlank {
                    if (phone.isNotBlank()) "用户${phone.takeLast(4)}" else email.substringBefore("@")
                },
                salt = salt,
                passwordHash = passwordHash
            )
            val createdSession = newSession(user.localId)
            created = user
            session = createdSession
            current.copy(
                users = current.users + user,
                sessions = current.sessions + createdSession,
                codes = current.codes.map { if (it === matched) it.copy(used = true) else it },
                userData = current.userData + (user.localId to UserData())
            )
        }

        if (conflict) return http.error(exchange, 409, "该账号已注册")
        val user = created
        if (codeBad || user == null) return http.error(exchange, 403, "验证码不正确或已过期")

        store.recordTransfer(user.localId, "register", target, 1, "新用户注册")
        ctx.log("新用户注册：${user.nickname}（$target）")
        ctx.events.emit(
            MaiEvent(
                type = "user_registered",
                userId = user.localId,
                data = mapOf("phone" to phone, "email" to email, "nickname" to user.nickname)
            )
        )
        ctx.onChanged(store.data)
        http.respond(
            exchange, 200, JSONObject()
                .put("token", session!!.token)
                .put("user", user.toPublicJson())
        )
    }

    /* ─────────────────────────── 登录 ─────────────────────────── */

    private fun login(exchange: HttpExchange) {
        val body = http.readJson(exchange)
        val account = body.optString("account").trim()
        val password = body.optString("password")
        val user = store.data.users.firstOrNull { it.phone == account || it.email == account }
        if (user == null || hashPassword(password, user.salt) != user.passwordHash) {
            return http.error(exchange, 401, "账号或密码不正确")
        }
        val session = newSession(user.localId)
        store.update { it.copy(sessions = (it.sessions + session).take(200)) }
        ctx.log("用户登录：${user.nickname}")
        ctx.events.emit(MaiEvent(type = "user_login", userId = user.localId))
        ctx.onChanged(store.data)
        http.respond(
            exchange, 200, JSONObject()
                .put("token", session.token)
                .put("user", user.toPublicJson())
        )
    }
}

/** 新会话令牌。 */
internal fun newSession(userId: String): SessionDto =
    SessionDto(token = UUID.randomUUID().toString().replace("-", ""), userId = userId)

/** PBKDF2 口令摘要，salt 每个用户独立。 */
internal fun hashPassword(password: String, salt: String): String {
    val spec = PBEKeySpec(password.toCharArray(), salt.toByteArray(), 60_000, 256)
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    return Base64.getEncoder().encodeToString(factory.generateSecret(spec).encoded)
}
