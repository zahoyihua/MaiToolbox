package com.sdgb.server

import java.io.File
import java.util.Locale

/** TLS 配置：PFX（Windows 上最省事）或 PEM 证书 + 私钥。 */
data class TlsConfig(
    val pfx: File? = null,
    val pfxPassword: String = "",
    val certPem: File? = null,
    val keyPem: File? = null
) {
    val enabled: Boolean get() = pfx != null || (certPem != null && keyPem != null)

    fun describe(): String = when {
        pfx != null -> "PFX ${pfx.path}"
        certPem != null && keyPem != null -> "PEM ${certPem.path}"
        else -> "关闭（明文 HTTP，公网请放到 Nginx 后面）"
    }
}

/**
 * 服务端运行配置。
 *
 * 优先级：命令行 > 环境变量 > `%APPDATA%/MaiDesktop/server.ini` > 默认值。
 *
 * server.ini 示例（放在数据目录，和 store.json 同级）：
 * ```
 * [server]
 * Bind=0.0.0.0
 * Port=8737
 * CorsOrigin=*
 * PublicBaseUrl=https://mai.example.com
 *
 * [tls]
 * ; 二选一：PFX，或 PEM 证书 + 私钥
 * Pfx=certs/server.pfx
 * PfxPassword=
 * PfxPasswordFile=certs/server.pass
 * CertPem=certs/fullchain.pem
 * KeyPem=certs/privkey.pem
 *
 * [gateway]
 * ; 服务端启动时顺带拉起 mai-gateway，退出时一并关掉
 * AutoStart=1
 * Node=node
 * Script=C:\Users\me\Desktop\mai-gateway\gateway.js
 *
 * [chime]
 * ; 机台扫码登号：二维码有效期（秒）
 * TtlSeconds=900
 * ; 网关兑换二维码用的共享令牌；留空则只允许本机 127.0.0.1 调用
 * GatewayToken=
 *
 * [songs]
 * ; 曲库数据源：国服 maidata.json（可换成你自己的镜像）
 * Url=
 * CoverBase=
 * ; 缓存有效期（小时）
 * TtlHours=24
 *
 * [lxns]
 * ; 落雪开发者密钥：开发者 API 的 Authorization 头直接放这个值，不加 Bearer
 * DevKey=
 * ; OAuth 应用（落雪开发者后台登记的回调地址）
 * ClientId=
 * ClientSecret=
 * RedirectUri=http://127.0.0.1:8737/oauth/lxns/callback
 *
 * [nearcade]
 * ; 机厅地图 API（手机端地图页的数据来源）
 * BaseUrl=https://nearcade.cn
 * Token=nk_xxx
 * ```
 */
data class ServerConfig(
    val bindHost: String = "0.0.0.0",
    val port: Int = 8737,
    /** 端口是否被显式指定；没指定时用 store.json 里存的值。 */
    val explicitPort: Boolean = false,
    val dataDir: File = defaultDataDir(),
    val corsOrigin: String = "*",
    val publicBaseUrl: String = "",
    val tls: TlsConfig = TlsConfig(),
    val gatewayAutoStart: Boolean = true,
    val nodeExe: String = "node",
    val gatewayScript: File? = null,
    /** 扫码登号二维码的有效期（秒），与网关 TtlSeconds 保持一致。 */
    val chimeTtlSec: Int = 900,
    /** 网关兑换二维码时用的共享令牌；为空则只接受本机调用。 */
    val chimeGatewayToken: String = "",
    /** 国服曲库 JSON 地址。 */
    val songsUrl: String = "https://raw.githubusercontent.com/CrazyKidCN/maimaiDX-CN-songs-database/main/maidata.json",
    /** 曲库封面目录（GitHub raw 或你自己的镜像）。 */
    val songsCoverBase: String = "https://raw.githubusercontent.com/CrazyKidCN/maimaiDX-CN-songs-database/main/cover",
    /** 曲库缓存有效期（小时）。 */
    val songsTtlHours: Int = 24,
    /** 落雪开发者密钥（开发者 API 的 Authorization 值）。 */
    val lxnsDevKey: String = "",
    /** 落雪 OAuth 应用 ID。 */
    val lxnsClientId: String = "",
    /** 落雪 OAuth 应用密钥。 */
    val lxnsClientSecret: String = "",
    /** 落雪 OAuth 回调地址（要和开发者后台登记的一致）。 */
    val lxnsRedirectUri: String = "http://127.0.0.1:8737/oauth/lxns/callback",
    /** Nearcade 地图 API 地址。 */
    val nearcadeBaseUrl: String = "https://nearcade.cn",
    /** Nearcade 令牌（nk_ 开头）；为空时地图页提示去配置。 */
    val nearcadeToken: String = ""
) {
    val scheme: String get() = if (tls.enabled) "https" else "http"

    companion object {
        fun defaultDataDir(): File = if (System.getProperty("os.name").startsWith("Windows", true)) {
            File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MaiDesktop")
        } else {
            File(System.getProperty("user.home"), ".maitoolbox")
        }

        fun load(args: Array<String> = emptyArray()): ServerConfig {
            val opts = parseArgs(args)
            val dataDir = (opts["data-dir"] ?: env("MAI_DATA_DIR"))?.let { File(it) } ?: defaultDataDir()
            val ini = IniFile(File(dataDir, "server.ini"))
            val cwd = File(System.getProperty("user.dir"))

            val portRaw = opts["port"] ?: env("MAI_PORT") ?: ini.str("server", "port", "")
            val explicitPort = portRaw.isNotBlank()
            val port = portRaw.toIntOrNull() ?: 8737

            val bind = opts["bind"] ?: env("MAI_BIND") ?: ini.str("server", "bind", "0.0.0.0")
            val cors = opts["cors"] ?: env("MAI_CORS") ?: ini.str("server", "corsorigin", "*")
            val publicUrl = opts["public-url"] ?: env("MAI_PUBLIC_URL")
            ?: ini.str("server", "publicurl", "")

            val pfxRaw = opts["tls-pfx"] ?: env("MAI_TLS_PFX") ?: ini.str("tls", "pfx", "")
            val pfx = pfxRaw.takeIf { it.isNotBlank() }?.let {
                if (opts.containsKey("tls-pfx") || env("MAI_TLS_PFX") != null) File(it) else resolve(dataDir, it)
            }
            val pfxPassword = opts["tls-pfx-password"]
                ?: env("MAI_TLS_PFX_PASSWORD")
                ?: ini.str("tls", "pfxpassword", "").ifBlank {
                    ini.str("tls", "pfxpasswordfile", "").takeIf { it.isNotBlank() }
                        ?.let { runCatching { resolve(dataDir, it).readText(Charsets.UTF_8).trim() }.getOrDefault("") }
                        .orEmpty()
                }

            val certRaw = opts["tls-cert"] ?: env("MAI_TLS_CERT") ?: ini.str("tls", "certpem", "")
            val keyRaw = opts["tls-key"] ?: env("MAI_TLS_KEY") ?: ini.str("tls", "keypem", "")
            fun pemPath(raw: String, fromIni: Boolean): File? =
                raw.takeIf { it.isNotBlank() }?.let { if (fromIni) resolve(dataDir, it) else File(it) }

            val certIni = opts["tls-cert"] == null && env("MAI_TLS_CERT") == null
            val keyIni = opts["tls-key"] == null && env("MAI_TLS_KEY") == null

            var autoStart = ini.bool("gateway", "autostart", true)
            env("MAI_GATEWAY_AUTOSTART")?.let { autoStart = truthy(it) }
            opts["gateway-autostart"]?.let { autoStart = truthy(it) }
            if (opts.containsKey("no-gateway")) autoStart = false

            val node = opts["node"] ?: env("MAI_NODE") ?: ini.str("gateway", "node", "node")

            val scriptRaw = opts["gateway-path"] ?: env("MAI_GATEWAY_PATH")
            ?: ini.str("gateway", "script", "")
            val scriptFromIni = opts["gateway-path"] == null && env("MAI_GATEWAY_PATH") == null
            val gatewayScript = scriptRaw.takeIf { it.isNotBlank() }?.let {
                val base = if (scriptFromIni) resolve(dataDir, it) else File(it).let { f ->
                    if (f.isAbsolute) f else File(cwd, it)
                }
                if (base.isDirectory) File(base, "gateway.js") else base
            }

            return ServerConfig(
                bindHost = bind,
                port = port,
                explicitPort = explicitPort,
                dataDir = dataDir,
                corsOrigin = cors,
                publicBaseUrl = publicUrl,
                tls = TlsConfig(
                    pfx = pfx,
                    pfxPassword = pfxPassword.orEmpty(),
                    certPem = pemPath(certRaw, certIni),
                    keyPem = pemPath(keyRaw, keyIni)
                ),
                gatewayAutoStart = autoStart,
                nodeExe = node,
                gatewayScript = gatewayScript,
                chimeTtlSec = (opts["chime-ttl"] ?: env("MAI_CHIME_TTL")
                ?: ini.str("chime", "ttlseconds", "")).toIntOrNull()?.coerceIn(60, 3600) ?: 900,
                chimeGatewayToken = opts["chime-token"] ?: env("MAI_CHIME_TOKEN")
                ?: ini.str("chime", "gatewaytoken", ""),
                songsUrl = opts["songs-url"] ?: env("MAI_SONGS_URL")
                ?: ini.str(
                    "songs", "url",
                    "https://raw.githubusercontent.com/CrazyKidCN/maimaiDX-CN-songs-database/main/maidata.json"
                ),
                songsCoverBase = opts["songs-cover"] ?: env("MAI_SONGS_COVER")
                ?: ini.str(
                    "songs", "coverbase",
                    "https://raw.githubusercontent.com/CrazyKidCN/maimaiDX-CN-songs-database/main/cover"
                ),
                songsTtlHours = (opts["songs-ttl"] ?: env("MAI_SONGS_TTL")
                ?: ini.str("songs", "ttlhours", "")).toIntOrNull()?.coerceIn(1, 24 * 30) ?: 24,
                lxnsDevKey = opts["lxns-dev-key"] ?: env("MAI_LXNS_DEV_KEY")
                ?: ini.str("lxns", "devkey", ""),
                lxnsClientId = opts["lxns-client-id"] ?: env("MAI_LXNS_CLIENT_ID")
                ?: ini.str("lxns", "clientid", ""),
                lxnsClientSecret = opts["lxns-client-secret"] ?: env("MAI_LXNS_CLIENT_SECRET")
                ?: ini.str("lxns", "clientsecret", ""),
                lxnsRedirectUri = opts["lxns-redirect"] ?: env("MAI_LXNS_REDIRECT")
                ?: ini.str("lxns", "redirecturi", "http://127.0.0.1:8737/oauth/lxns/callback"),
                nearcadeBaseUrl = opts["nearcade-url"] ?: env("MAI_NEARCADE_URL")
                ?: ini.str("nearcade", "baseurl", "https://nearcade.cn"),
                nearcadeToken = opts["nearcade-token"] ?: env("MAI_NEARCADE_TOKEN")
                ?: ini.str("nearcade", "token", "")
            )
        }

        private fun parseArgs(args: Array<String>): Map<String, String> {
            val out = mutableMapOf<String, String>()
            var i = 0
            while (i < args.size) {
                val raw = args[i]
                if (!raw.startsWith("--")) {
                    i++
                    continue
                }
                val key = raw.removePrefix("--")
                val next = args.getOrNull(i + 1)
                if (next != null && !next.startsWith("--")) {
                    out[key] = next
                    i += 2
                } else {
                    out[key] = "1"
                    i++
                }
            }
            return out
        }

        private fun env(key: String): String? =
            System.getenv(key)?.takeIf { it.isNotBlank() }

        private fun resolve(base: File, path: String): File {
            val file = File(path)
            return if (file.isAbsolute) file else File(base, path)
        }

        internal fun truthy(raw: String): Boolean = when (raw.trim().lowercase(Locale.ROOT)) {
            "1", "true", "yes", "on", "开" -> true
            else -> false
        }
    }
}

/** 极简 INI 读取：只认 `[section]` 和 `key=value`。 */
class IniFile(file: File) {
    private val sections: Map<String, Map<String, String>> = runCatching {
        if (!file.isFile) return@runCatching emptyMap()
        val out = mutableMapOf<String, MutableMap<String, String>>()
        var section = "default"
        file.readLines(Charsets.UTF_8).forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) return@forEach
            val header = Regex("^\\[(.+)]$").find(line)
            if (header != null) {
                section = header.groupValues[1].trim().lowercase(Locale.ROOT)
                out.getOrPut(section) { mutableMapOf() }
            } else {
                val idx = line.indexOf('=')
                if (idx > 0) {
                    out.getOrPut(section) { mutableMapOf() }[line.substring(0, idx).trim().lowercase(Locale.ROOT)] =
                        line.substring(idx + 1).trim()
                }
            }
        }
        out
    }.getOrDefault(emptyMap())

    fun str(section: String, key: String, def: String = ""): String =
        sections[section.lowercase(Locale.ROOT)]?.get(key.lowercase(Locale.ROOT))
            ?.takeIf { it.isNotBlank() } ?: def

    fun bool(section: String, key: String, def: Boolean): Boolean {
        val raw = sections[section.lowercase(Locale.ROOT)]?.get(key.lowercase(Locale.ROOT))
            ?.takeIf { it.isNotBlank() } ?: return def
        return ServerConfig.truthy(raw)
    }
}
