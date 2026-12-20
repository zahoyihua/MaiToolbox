package com.sdgb.server

import com.sdgb.shared.AccountDto
import com.sdgb.shared.Api
import com.sdgb.shared.CommandDto
import com.sdgb.shared.FavoriteDto
import com.sdgb.shared.ScoreDto
import com.sdgb.shared.ThemeDto
import com.sdgb.shared.UserDto
import com.sdgb.shared.toJsonArray
import com.sun.net.httpserver.HttpExchange
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 手机端同步的业务数据：外观、账号、成绩、收藏品、上传记录、指令。
 */
class DataRoutes(private val ctx: ServerContext) {

    private val http = ctx.http
    private val store = ctx.store

    private val paths = setOf(
        Api.THEME, Api.ACCOUNTS, Api.ACCOUNT_DELETE, Api.SCORES,
        Api.FAVORITES, Api.UPLOADS, Api.COMMANDS
    )

    fun handle(exchange: HttpExchange, path: String, method: String, user: UserDto): Boolean {
        if (path !in paths) return false
        val data = store.dataOf(user.localId)
        when {
            path == Api.THEME && method == "GET" ->
                http.respond(exchange, 200, store.data.theme.toJson())

            path == Api.THEME && method == "PUT" -> {
                val theme = ThemeDto.from(http.readJson(exchange))
                store.update { it.copy(theme = theme) }
                ctx.log("外观已更新：${theme.mode} / ${theme.seed}")
                ctx.onChanged(store.data)
                http.respond(exchange, 200, JSONObject().put("ok", true))
            }

            path == Api.ACCOUNTS && method == "GET" ->
                http.respond(
                    exchange, 200, JSONObject()
                        .put("accounts", data.accounts.toJsonArray { it.toJson() })
                        .put("currentAccountId", data.currentAccountId)
                )

            path == Api.ACCOUNTS && method == "POST" -> {
                val body = http.readJson(exchange)
                val account = AccountDto.from(body.optJSONObject("account") ?: body)
                store.updateUserData(user.localId) { current ->
                    val next = current.accounts.toMutableList()
                    val idx = next.indexOfFirst {
                        it.localId == account.localId ||
                            (account.userId.isNotBlank() && it.userId == account.userId)
                    }
                    if (idx >= 0) next[idx] = account else next.add(0, account)
                    current.copy(
                        accounts = next,
                        currentAccountId = current.currentAccountId.ifBlank { account.localId }
                    )
                }
                ctx.log("账号已保存：${account.name}（${user.nickname}）")
                ctx.onChanged(store.data)
                http.respond(
                    exchange, 200,
                    JSONObject().put("ok", true).put("localId", account.localId)
                )
            }

            path == Api.ACCOUNT_DELETE && method == "POST" -> {
                val id = http.readJson(exchange).optString("localId")
                store.updateUserData(user.localId) { current ->
                    current.copy(accounts = current.accounts.filterNot { it.localId == id })
                }
                ctx.onChanged(store.data)
                http.respond(exchange, 200, JSONObject().put("ok", true))
            }

            path == Api.SCORES && method == "GET" ->
                http.respond(
                    exchange, 200,
                    JSONObject().put("scores", data.scores.toJsonArray { it.toJson() })
                )

            path == Api.SCORES && method == "POST" -> {
                val body = http.readJson(exchange)
                val array = body.optJSONArray("scores") ?: JSONArray()
                val list = (0 until array.length()).mapNotNull {
                    runCatching { ScoreDto.from(array.getJSONObject(it)) }.getOrNull()
                }
                val account = body.optString("account", "未命名账号")
                // 按 musicId+level 合并，避免多台手机整表覆盖互相清空
                var total = 0
                store.updateUserData(user.localId) { current ->
                    val next = current.scores.toMutableList()
                    for (score in list) {
                        val idx = next.indexOfFirst {
                            it.musicId == score.musicId && it.level == score.level
                        }
                        if (idx >= 0) next[idx] = score else next.add(score)
                    }
                    total = next.size
                    current.copy(scores = next)
                }
                store.recordTransfer(user.localId, "scores", account, list.size, "接收手机上传的成绩")
                ctx.log("收到成绩 ${list.size} 条（${user.nickname}）")
                ctx.events.emit(
                    MaiEvent(
                        type = "scores_uploaded",
                        userId = user.localId,
                        data = mapOf("count" to list.size, "account" to account)
                    )
                )
                ctx.onChanged(store.data)
                http.respond(
                    exchange, 200,
                    JSONObject().put("ok", true).put("count", list.size).put("total", total)
                )
            }

            path == Api.FAVORITES && method == "GET" ->
                http.respond(
                    exchange, 200,
                    JSONObject().put("favorites", data.favorites.toJsonArray { it.toJson() })
                )

            path == Api.FAVORITES && method == "POST" -> {
                val body = http.readJson(exchange)
                val array = body.optJSONArray("favorites") ?: JSONArray()
                val list = (0 until array.length()).mapNotNull {
                    runCatching { FavoriteDto.from(array.getJSONObject(it)) }.getOrNull()
                }
                val account = body.optString("account", "未命名账号")
                store.updateUserData(user.localId) { it.copy(favorites = list) }
                store.recordTransfer(user.localId, "favorites", account, list.size, "接收手机上传的收藏品")
                ctx.log("收到收藏品 ${list.size} 件（${user.nickname}）")
                ctx.events.emit(
                    MaiEvent(
                        type = "favorites_uploaded",
                        userId = user.localId,
                        data = mapOf("count" to list.size, "account" to account)
                    )
                )
                ctx.onChanged(store.data)
                http.respond(exchange, 200, JSONObject().put("ok", true).put("count", list.size))
            }

            path == Api.UPLOADS && method == "GET" ->
                http.respond(
                    exchange, 200,
                    JSONObject().put("transfers", data.transfers.toJsonArray { it.toJson() })
                )

            path == Api.COMMANDS && method == "GET" -> {
                val since = http.query(exchange, "since").toLongOrNull() ?: 0L
                val pending = data.commands.filter { it.id > since && !it.done }.take(20)
                http.respond(
                    exchange, 200, JSONObject()
                        .put("commands", pending.toJsonArray { it.toJson() })
                        .put("lastId", data.nextCommandId - 1)
                )
            }

            path == Api.COMMANDS && method == "POST" -> {
                val body = http.readJson(exchange)
                if (body.has("id") && body.has("ack")) {
                    val id = body.optLong("id")
                    store.updateUserData(user.localId) { current ->
                        current.copy(
                            commands = current.commands.map {
                                if (it.id == id) it.copy(done = true) else it
                            }
                        )
                    }
                    http.respond(exchange, 200, JSONObject().put("ok", true))
                } else {
                    val type = body.optString("type")
                    val payload = body.optString("payload")
                    val created = store.addCommand(user.localId, type, payload)
                    ctx.log("下发指令 #${created.id} $type → ${user.nickname}")
                    ctx.events.emit(
                        MaiEvent(
                            type = "command_created",
                            userId = user.localId,
                            data = mapOf("id" to created.id, "command" to type)
                        )
                    )
                    ctx.onChanged(store.data)
                    forwardToSim(created)
                    http.respond(exchange, 200, created.toJson())
                }
            }

            else -> http.error(exchange, 404, "未知接口 $path")
        }
        return true
    }

    /* ─────────────────────────── 街机端转发 ─────────────────────────── */

    /** sim 的端口在 %APPDATA%/MaiSimHDD/config.json 里，不再写死 9100。 */
    private fun simPort(): Int = runCatching {
        val dir = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MaiSimHDD")
        JSONObject(File(dir, "config.json").readText(Charsets.UTF_8)).optInt("port", 9100)
    }.getOrDefault(9100)

    /**
     * 把指令转给本机的街机端网关程序（MaiSimHDD，默认 127.0.0.1:9100）。
     * 没启动就只排队。
     */
    private fun forwardToSim(command: CommandDto) {
        Thread {
            val ok = runCatching {
                val connection = (URL("http://127.0.0.1:${simPort()}/command").openConnection()
                    as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 1200
                    readTimeout = 2500
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                connection.outputStream.use {
                    it.write(command.toJson().toString().toByteArray(Charsets.UTF_8))
                }
                val code = connection.responseCode
                connection.inputStream?.use { it.readBytes() }
                connection.disconnect()
                code in 200..299
            }.getOrDefault(false)
            ctx.log(
                if (ok) "指令 #${command.id} 已转给街机端网关"
                else "街机端网关未运行，指令 #${command.id} 仅排队"
            )
        }.apply { isDaemon = true }.start()
    }
}
