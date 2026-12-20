package com.sdgb.server

import com.sdgb.shared.Api
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import org.json.JSONObject
import java.net.InetSocketAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 手机服务端的 HTTP 入口。
 *
 * 这一层只做三件事：生命周期（启动/停止/重启）、鉴权分流、把请求交给对应路由。
 * 具体接口在 [AuthRoutes] / [DataRoutes] / [ToolRoutes] / [GatewayRoutes]。
 *
 * 除 ping 与 auth 外，全部要求 `Authorization: Bearer <会话令牌>`。
 */
class ApiServer(
    private val store: DesktopStore,
    private val log: (String) -> Unit,
    private val onChanged: (StoreData) -> Unit,
    private val events: EventSink = NoopEventSink,
    private val tool: ExternalTool? = null,
    private val gateway: GatewayClient? = null,
    private val config: ServerConfig = ServerConfig.load()
) {
    private val http = HttpResponder(config.corsOrigin, log)
    private val ctx = ServerContext(store, config, log, onChanged, events, tool, gateway, http)
    private val authRoutes = AuthRoutes(ctx)
    private val dataRoutes = DataRoutes(ctx)
    private val toolRoutes = ToolRoutes(ctx)
    private val gatewayRoutes = GatewayRoutes(ctx)
    private val chimeRoutes = ChimeRoutes(ctx)
    private val songRoutes = SongCatalogRoutes(ctx)
    private val songInfoRoutes = SongInfoRoutes(ctx)
    private val nearcadeRoutes = NearcadeRoutes(ctx)
    private val importRoutes = ImportRoutes(ctx)

    private val lock = Any()
    private var server: HttpServer? = null
    private var executor: ExecutorService? = null

    /** 会话 lastSeen 只在内存里改，每 20 秒批量落盘一次。 */
    private val flusher = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "store-flusher").apply { isDaemon = true }
    }

    init {
        flusher.scheduleWithFixedDelay(
            { runCatching { store.flushIfDirty() } }, 20, 20, TimeUnit.SECONDS
        )
    }

    val running: Boolean get() = server != null

    /** 实际监听端口（传 0 时由系统分配）。 */
    var actualPort: Int = 0
        private set

    val tlsEnabled: Boolean get() = config.tls.enabled
    val scheme: String get() = if (tlsEnabled) "https" else "http"

    fun start(port: Int = config.port): Result<Int> = synchronized(lock) {
        runCatching {
            server?.let { return@runCatching actualPort }
            val address = InetSocketAddress(config.bindHost, port)
            val httpServer: HttpServer = if (tlsEnabled) {
                HttpsServer.create(address, 0).apply {
                    httpsConfigurator = HttpsConfigurator(Tls.sslContext(config.tls))
                }
            } else {
                HttpServer.create(address, 0)
            }
            val pool = Executors.newFixedThreadPool(8) { r ->
                Thread(r, "http").apply { isDaemon = true }
            }
            httpServer.executor = pool
            httpServer.createContext("/") { exchange -> handle(exchange) }
            httpServer.start()
            server = httpServer
            executor = pool
            actualPort = httpServer.address.port
            log("服务已启动：$scheme://${config.bindHost}:$actualPort · TLS ${config.tls.describe()}")
            actualPort
        }
    }

    fun stop() = synchronized(lock) {
        server?.stop(0)
        server = null
        executor?.shutdownNow()
        executor = null
        log("服务已停止")
    }

    /** 进程退出时调用：停 HTTP、关线程池、落盘。 */
    fun close() {
        stop()
        authRoutes.shutdown()
        flusher.shutdownNow()
        runCatching { store.save() }
    }

    /* ─────────────────────────── 分流 ─────────────────────────── */

    private fun handle(exchange: HttpExchange) {
        try {
            route(exchange)
        } catch (e: Throwable) {
            val code = if (e is BodyTooLarge) 413 else 500
            log("! ${exchange.requestURI.path} ${e.message}")
            runCatching {
                http.error(
                    exchange, code,
                    if (e is BodyTooLarge) "请求体过大" else (e.message ?: "内部错误")
                )
            }
        }
    }

    private fun route(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val method = exchange.requestMethod

        if (method == "OPTIONS") {
            http.respondRaw(exchange, 204, "")
            return
        }
        if (path == Api.PING) {
            http.respond(
                exchange, 200, JSONObject()
                    .put("ok", true)
                    .put("name", "MaiDesktop")
                    .put("version", Api.VERSION)
                    .put("users", store.data.users.size)
                    .put("tls", tlsEnabled)
                    .put("time", System.currentTimeMillis())
            )
            return
        }

        val token = http.bearer(exchange)
        val user = store.userOfToken(token)
        // 二维码兑换是给 mai-gateway 用的，自己校验共享令牌/本机来源，不走登录会话
        if (chimeRoutes.handle(exchange, path, method, user)) return
        // 封面是公开的（手机上直接用图片控件加载），曲库 JSON 仍然要登录
        if (songRoutes.handle(exchange, path, method, user)) return
        if (songInfoRoutes.handle(exchange, path, method, user)) return
        if (user == null) {
            if (!authRoutes.handle(exchange, path, method, null)) {
                http.error(exchange, 401, "请先登录")
            }
            return
        }

        store.touchSession(token)
        if (authRoutes.handle(exchange, path, method, user)) return
        if (dataRoutes.handle(exchange, path, method, user)) return
        if (importRoutes.handle(exchange, path, method, user)) return
        if (toolRoutes.handle(exchange, path, method, user)) return
        if (gatewayRoutes.handle(exchange, path, method, user)) return
        if (nearcadeRoutes.handle(exchange, path, method, user)) return
        http.error(exchange, 404, "未知接口 $path")
    }
}
