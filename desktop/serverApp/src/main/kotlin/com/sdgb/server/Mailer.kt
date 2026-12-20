package com.sdgb.server

import com.sdgb.shared.SenderConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.Properties
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 验证码投递。
 * - 开发模式：不发出去，直接把验证码回显在电脑端界面，方便联调。
 * - 邮件：走配置里的 SMTP。
 * - 短信：阿里云 SendSms。
 */
object CodeSender {

    fun send(
        config: SenderConfig,
        target: String,
        channel: String,
        code: String
    ): Result<String> {
        if (config.devMode) {
            return Result.success("开发模式：验证码 $code 已显示在电脑端")
        }
        return if (channel == "sms") sendSms(config, target, code) else sendMail(config, target, code)
    }

    private fun sendMail(config: SenderConfig, target: String, code: String): Result<String> {
        if (config.smtpHost.isBlank() || config.smtpUser.isBlank()) {
            return Result.failure(IllegalStateException("SMTP 未配置"))
        }
        return runCatching {
            val props = Properties().apply {
                put("mail.smtp.host", config.smtpHost)
                put("mail.smtp.port", config.smtpPort.toString())
                put("mail.smtp.auth", "true")
                put("mail.smtp.ssl.enable", "true")
                put("mail.smtp.connectiontimeout", "8000")
                put("mail.smtp.timeout", "8000")
            }
            val session = jakarta.mail.Session.getInstance(props, object : jakarta.mail.Authenticator() {
                override fun getPasswordAuthentication() =
                    jakarta.mail.PasswordAuthentication(config.smtpUser, config.smtpPassword)
            })
            val message = jakarta.mail.internet.MimeMessage(session).apply {
                setFrom(jakarta.mail.internet.InternetAddress(config.smtpFrom.ifBlank { config.smtpUser }))
                setRecipients(
                    jakarta.mail.Message.RecipientType.TO,
                    jakarta.mail.internet.InternetAddress.parse(target)
                )
                subject = "MaiToolbox 验证码"
                setText(
                    "你的验证码是 $code，5 分钟内有效。\n\n如果不是你本人操作，请忽略这封邮件。",
                    "UTF-8"
                )
            }
            jakarta.mail.Transport.send(message)
            "邮件已发送到 $target"
        }
    }

    private fun percentEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
        .replace("+", "%20")
        .replace("*", "%2A")
        .replace("%7E", "~")

    private fun sendSms(config: SenderConfig, target: String, code: String): Result<String> {
        if (config.smsKeyId.isBlank() || config.smsKeySecret.isBlank()) {
            return Result.failure(IllegalStateException("短信 AccessKey 未配置"))
        }
        return runCatching {
            val params = sortedMapOf(
                "AccessKeyId" to config.smsKeyId,
                "Action" to "SendSms",
                "Format" to "JSON",
                "PhoneNumbers" to target,
                "RegionId" to "cn-hangzhou",
                "SignName" to config.smsSignName,
                "SignatureMethod" to "HMAC-SHA1",
                "SignatureNonce" to UUID.randomUUID().toString(),
                "SignatureVersion" to "1.0",
                "TemplateCode" to config.smsTemplateCode,
                "TemplateParam" to JSONObject().put("code", code).toString(),
                "Timestamp" to SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                    .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
                    .format(Date()),
                "Version" to "2017-05-25"
            )
            val canonical = params.entries.joinToString("&") { "${percentEncode(it.key)}=${percentEncode(it.value)}" }
            val stringToSign = "GET&%2F&${percentEncode(canonical)}"
            val mac = Mac.getInstance("HmacSHA1").apply {
                init(SecretKeySpec((config.smsKeySecret + "&").toByteArray(), "HmacSHA1"))
            }
            val signature = Base64.getEncoder().encodeToString(mac.doFinal(stringToSign.toByteArray()))
            val query = params.entries.joinToString("&") {
                "${percentEncode(it.key)}=${percentEncode(it.value)}"
            } + "&Signature=${percentEncode(signature)}"

            val connection = (URL("https://dysmsapi.aliyuncs.com/?$query").openConnection()
                as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            connection.disconnect()
            val json = JSONObject(text)
            if (json.optString("Code") == "OK") "短信已发送到 $target"
            else throw IllegalStateException(json.optString("Message", "短信发送失败"))
        }
    }
}
