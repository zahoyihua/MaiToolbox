package com.sdgb.server

import java.io.File
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/**
 * 给手机端直连用的 HTTPS。
 *
 * 公网部署有两种做法：
 *  1. Nginx / Cloudflare 终止 TLS，本服务只监听 127.0.0.1:8737（推荐，证书续期简单）；
 *  2. 本服务自己上 TLS：在 server.ini 里填 PFX 或 PEM，然后把 Bind 改成 0.0.0.0。
 */
object Tls {

    fun sslContext(cfg: TlsConfig): SSLContext {
        val kmf = if (cfg.pfx != null) fromPfx(cfg) else fromPem(cfg)
        return SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, null)
        }
    }

    private fun fromPfx(cfg: TlsConfig): KeyManagerFactory {
        val file = cfg.pfx ?: error("没有配置 PFX")
        require(file.isFile) { "证书不存在：${file.path}" }
        val password = cfg.pfxPassword.toCharArray()
        val store = KeyStore.getInstance("PKCS12").apply {
            file.inputStream().use { load(it, password) }
        }
        return KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(store, password)
        }
    }

    private fun fromPem(cfg: TlsConfig): KeyManagerFactory {
        val certFile = cfg.certPem ?: error("没有配置证书")
        val keyFile = cfg.keyPem ?: error("没有配置私钥")
        require(certFile.isFile) { "证书不存在：${certFile.path}" }
        require(keyFile.isFile) { "私钥不存在：${keyFile.path}" }

        val certs = certFile.inputStream().use {
            CertificateFactory.getInstance("X.509").generateCertificates(it)
        }.map { it as X509Certificate }
        require(certs.isNotEmpty()) { "证书文件里没有有效证书：${certFile.path}" }

        val key = readPrivateKey(keyFile)
        val pass = "maitoolbox".toCharArray()
        val store = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("server", key, pass, certs.toTypedArray())
        }
        return KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(store, pass)
        }
    }

    private fun readPrivateKey(file: File): PrivateKey {
        val text = file.readText(Charsets.UTF_8)
        val match = Regex(
            "-----BEGIN ([A-Z0-9 ]+)-----(.*?)-----END \\1-----",
            RegexOption.DOT_MATCHES_ALL
        ).find(text) ?: error("私钥格式不对（没有 PEM 头）：${file.path}")
        val label = match.groupValues[1].trim()
        val body = Base64.getMimeDecoder().decode(match.groupValues[2].trim())
        val pkcs8 = when (label) {
            "PRIVATE KEY" -> body
            "RSA PRIVATE KEY" -> wrapRsaPkcs1(body)
            else -> error("只支持 PKCS#8（BEGIN PRIVATE KEY）或 RSA（BEGIN RSA PRIVATE KEY）私钥，当前是 $label")
        }
        val spec = PKCS8EncodedKeySpec(pkcs8)
        for (algorithm in listOf("RSA", "EC", "DSA")) {
            try {
                return KeyFactory.getInstance(algorithm).generatePrivate(spec)
            } catch (_: Exception) {
                // 换下一种算法再试
            }
        }
        error("无法解析私钥（算法不匹配）：${file.path}")
    }

    /** 把 PKCS#1 的 RSA 私钥包成 PKCS#8，方便用标准 API 加载。 */
    private fun wrapRsaPkcs1(pkcs1: ByteArray): ByteArray {
        val version = byteArrayOf(0x02, 0x01, 0x00)
        val algorithm = byteArrayOf(
            0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(),
            0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00
        )
        return der(0x30, version + algorithm + der(0x04, pkcs1))
    }

    private fun der(tag: Int, body: ByteArray): ByteArray {
        val len = body.size
        val header = when {
            len < 0x80 -> byteArrayOf(tag.toByte(), len.toByte())
            len <= 0xff -> byteArrayOf(tag.toByte(), 0x81.toByte(), len.toByte())
            len <= 0xffff -> byteArrayOf(tag.toByte(), 0x82.toByte(), (len shr 8).toByte(), len.toByte())
            else -> byteArrayOf(
                tag.toByte(), 0x83.toByte(),
                (len shr 16).toByte(), (len shr 8).toByte(), len.toByte()
            )
        }
        return header + body
    }
}
