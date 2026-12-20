package com.sdgb.server

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

/**
 * 带界面的本地管理台。
 *
 * 和 ServerMain 共用同一套配置与网关生命周期：
 * 启动时按 server.ini 决定监听地址、端口、TLS，并按需拉起 mai-gateway；
 * 窗口关闭 / 进程退出时一并关掉。
 */
fun main() = application {
    val config = ServerConfig.load()
    val store = DesktopStore(JsonFileStorage(config.dataDir))

    val gateway = GatewaySetup.client(config)
    val gatewayProcess = GatewaySetup.process(gateway, config) { line -> Hub.pushLog(line) }
    val tool: ExternalTool? = GatewaySetup.tool(gateway, gatewayProcess)
    Hub.tool = tool

    val server = ApiServer(
        store = store,
        log = { line -> Hub.pushLog(line) },
        onChanged = { data -> Hub.data = data },
        events = LoggingEventSink { line -> Hub.pushLog(line) },
        tool = tool,
        gateway = gateway,
        config = config
    )

    Hub.data = store.data
    Hub.port = if (config.explicitPort) config.port else store.data.port

    val started = server.start(Hub.port)
    Hub.running = started.isSuccess
    if (started.isFailure) {
        Hub.pushLog("启动失败：${started.exceptionOrNull()?.message}")
    }

    // 拉起网关可能要等几秒（要装证书、绑 443），别卡住窗口
    if (config.gatewayAutoStart && gatewayProcess != null) {
        Thread {
            gatewayProcess.startIfNeeded().fold(
                onSuccess = { Hub.pushLog(it) },
                onFailure = { Hub.pushLog("网关未启动：${it.message}") }
            )
        }.apply { isDaemon = true }.start()
    } else if (gateway == null) {
        Hub.pushLog("没找到 mai-gateway：扫码登号不可用")
    }

    Runtime.getRuntime().addShutdownHook(Thread {
        runCatching { server.close() }
        gatewayProcess?.stopSilently()
    })

    Window(
        onCloseRequest = {
            runCatching { server.stop() }
            gatewayProcess?.stopSilently()
            runCatching { store.save() }
            exitApplication()
        },
        title = "MaiDesktop · 手机服务端",
        state = rememberWindowState(width = 1080.dp, height = 820.dp)
    ) {
        DesktopRoot(store, server)
    }
}
