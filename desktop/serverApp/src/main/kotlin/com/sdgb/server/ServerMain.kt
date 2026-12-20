package com.sdgb.server

import com.sdgb.shared.SenderConfig
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 无界面服务端入口（部署用）。
 *
 * 启动：`java -jar maitoolbox-server.jar [--port 8737]`
 *
 * 配置优先级：命令行 > 环境变量 > `%APPDATA%/MaiDesktop/server.ini` > 默认值。
 * 网关默认跟随本服务启停；不想这样就用 `--no-gateway` 或 `[gateway] AutoStart=0`。
 */
fun main(args: Array<String>) {
    val config = ServerConfig.load(args)
    config.dataDir.mkdirs()

    val store = DesktopStore(JsonFileStorage(config.dataDir))

    // 服务器上没有界面，投递配置只能走环境变量
    senderFromEnv()?.let {
        store.update { current -> current.copy(sender = it) }
        log("已应用环境变量里的投递配置（devMode=${it.devMode}）")
    }

    val port = if (config.explicitPort) config.port else store.data.port

    val gateway = GatewaySetup.client(config)
    val gatewayProcess = GatewaySetup.process(gateway, config) { line -> log(line) }
    val tool = GatewaySetup.tool(gateway, gatewayProcess)

    if (gateway == null) {
        log("没找到 mai-gateway：扫码登号和抓包不可用（可用 MAI_GATEWAY_PATH 指定）")
    } else if (config.gatewayAutoStart) {
        gatewayProcess?.startIfNeeded()?.fold(
            onSuccess = { log(it) },
            onFailure = { log("网关没有随服务端启动：${it.message}") }
        )
    } else {
        log("已关闭网关自动启动（[gateway] AutoStart=0）")
    }

    val server = ApiServer(
        store = store,
        log = { log(it) },
        onChanged = { },
        events = NoopEventSink,
        tool = tool,
        gateway = gateway,
        config = config
    )

    val started = server.start(port)
    if (started.isFailure) {
        log("启动失败：${started.exceptionOrNull()?.message}")
        gatewayProcess?.stopSilently()
        kotlin.system.exitProcess(1)
    }

    log("MaiToolbox 服务端已启动")
    log("监听：${server.scheme}://${config.bindHost}:${server.actualPort}")
    log("数据：${config.dataDir.absolutePath}")
    log("用户数：${store.data.users.size}")
    if (config.tls.enabled) {
        log("TLS：${config.tls.describe()}")
    } else {
        log("TLS：未启用（公网请放在 Nginx / Cloudflare 后面，或配置 [tls] Pfx）")
    }
    if (config.publicBaseUrl.isNotBlank()) {
        log("手机端填：${config.publicBaseUrl}")
    } else {
        lanIpv4Addresses().forEach { log("手机端可填：${server.scheme}://$it:${server.actualPort}") }
    }
    gateway?.let { log("网关：${it.script.path}（管理口 ${it.adminBase}）") }

    Runtime.getRuntime().addShutdownHook(Thread {
        runCatching { server.close() }
        gatewayProcess?.stopSilently()
        log("已退出")
    })

    // 阻塞主线程，直到进程被信号结束
    Thread.currentThread().join()
}

/** 本机 IPv4，给局域网直连用。 */
private fun lanIpv4Addresses(): List<String> = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>()
        .filterNot { it.isLoopbackAddress }
        .map { it.hostAddress ?: "" }
        .filter { it.isNotBlank() }
}.getOrDefault(emptyList())

private fun senderFromEnv(): SenderConfig? {
    fun env(key: String): String? = System.getenv(key)?.takeIf { it.isNotBlank() }
    val dev = env("MAI_DEV_MODE")?.let { it != "0" && !it.equals("false", true) }
    if (dev == null && env("MAI_SMTP_HOST") == null && env("MAI_SMS_KEY_ID") == null) return null
    return SenderConfig(
        devMode = dev ?: false,
        smtpHost = env("MAI_SMTP_HOST").orEmpty(),
        smtpPort = env("MAI_SMTP_PORT")?.toIntOrNull() ?: 465,
        smtpUser = env("MAI_SMTP_USER").orEmpty(),
        smtpPassword = env("MAI_SMTP_PASSWORD").orEmpty(),
        smtpFrom = env("MAI_SMTP_FROM").orEmpty(),
        smsProvider = env("MAI_SMS_PROVIDER") ?: "aliyun",
        smsKeyId = env("MAI_SMS_KEY_ID").orEmpty(),
        smsKeySecret = env("MAI_SMS_KEY_SECRET").orEmpty(),
        smsSignName = env("MAI_SMS_SIGN").orEmpty(),
        smsTemplateCode = env("MAI_SMS_TEMPLATE").orEmpty()
    )
}

private val timeFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())

private fun log(line: String) {
    println("[${timeFormat.format(java.util.Date())}] $line")
}
