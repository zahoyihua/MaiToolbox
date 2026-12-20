package com.sdgb.server

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import kotlin.math.roundToInt

/** 华立官方接口拉回来的一次成绩。 */
data class HualiScore(
    val name: String,
    val level: Int,
    val achievement: Double,
    val dxScore: Int,
    val fc: String,
    val fs: String
)

data class HualiData(
    val name: String,
    val rating: Int,
    val iconId: Int,
    val plateId: Int,
    val friendCode: Long,
    val scores: List<HualiScore>
)

/**
 * 华立（wahlap）官方成绩拉取。
 *
 * 机台扫码得到的 `SGWC…` 本身就是华立 NET 的登录凭据：拿它访问
 * `wc_auth/oauth/callback/maimai-dx?r=<凭据>` 换到 cookie，
 * 之后就能按难度抓 `maimai-mobile/record/musicGenre/search` 页面。
 *
 * 页面是服务端渲染的 HTML，这里用正则抽取；字段缺失时宁可跳过，不要乱写。
 */
class HualiClient(private val ctx: ServerContext) {

    private companion object {
        const val CALLBACK = "https://tgk-wcaime.wahlap.com/wc_auth/oauth/callback/maimai-dx"
        const val HOME = "https://maimai.wahlap.com/maimai-mobile/home/"
        const val GENRE = "https://maimai.wahlap.com/maimai-mobile/record/musicGenre/search/?genre=99&diff="
        const val UA =
            "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0.0.0 Mobile Safari/537.36"
        const val SONG_LIST = "https://maimai.lxns.net/api/v0/maimai/song/list"
    }

    private val songFile = File(ctx.config.dataDir, "huali-songs.json")
    private val lock = Any()
    private var songIndex: Map<String, Int> = emptyMap()
    private var songStamp = -1L

    fun fetch(code: String): Result<HualiData> = runCatching {
        val jar = CookieJar()
        // ① 用扫码凭据换 cookie
        val cb = get("$CALLBACK?r=${enc(code)}", jar)
        if (jar.isEmpty()) throw IllegalStateException("华立没有下发登录 cookie（扫码内容可能已失效）")

        // ② 首页确认登录并读资料
        val home = get(HOME, jar)
        if (home.contains("错误") || !home.contains("name_block")) {
            throw IllegalStateException("华立登录状态无效，请重新扫机台上的二维码")
        }
        val name = firstMatch(home, """class="name_block"[^>]*>\s*([^<]+?)\s*<""").orEmpty()
        val rating = firstMatch(home, """class="rating_block"[^>]*>\s*(\d+)\s*<""")?.toIntOrNull() ?: 0
        val iconId = firstMatch(home, """img/[^"']*?icon/(\d+)\.png""")?.toIntOrNull() ?: 0
        val plateId = firstMatch(home, """img/[^"']*?plate/(\d+)\.png""")?.toIntOrNull() ?: 0
        val friendCode = firstMatch(home, """(\d{12,15})""")?.toLongOrNull() ?: 0L
        ctx.log("华立登录成功：$name rating=$rating")

        // ③ 五个难度逐个抓
        val scores = mutableListOf<HualiScore>()
        for (level in 0..4) {
            val page = try {
                get(GENRE + level, jar)
            } catch (e: Throwable) {
                ctx.log("华立难度 $level 抓取失败：${e.message}")
                null
            } ?: continue
            scores += parseRecords(page, level)
            ctx.log("华立难度 $level：${scores.size} 条累计")
            Thread.sleep(220)
        }
        if (scores.isEmpty()) throw IllegalStateException("华立返回的成绩是空的")
        HualiData(name, rating, iconId, plateId, friendCode, scores)
    }

    /** 把华立成绩转成手机端用的 Score JSON；认不出曲目的跳过。 */
    fun toScoreJson(data: HualiData): Pair<JSONArray, Int> {
        val index = songIdIndex()
        val out = JSONArray()
        var skipped = 0
        for (s in data.scores) {
            val id = index[normalize(s.name)] ?: 0
            if (id <= 0) {
                skipped++
                continue
            }
            out.put(
                JSONObject().apply {
                    put("musicId", id)
                    put("name", s.name)
                    put("level", s.level)
                    put("achievement", (s.achievement * 10000).roundToInt())
                    put("dxScore", s.dxScore)
                    put("comboStatus", comboCode(s.fc))
                    put("syncStatus", syncCode(s.fs))
                    put("playedAt", "")
                }
            )
        }
        return out to skipped
    }

    /* ─────────────────────────── 页面解析 ─────────────────────────── */

    private fun parseRecords(html: String, level: Int): List<HualiScore> {
        val chunks = html.split("class=\"music_record\"")
        val out = mutableListOf<HualiScore>()
        for (i in 1 until chunks.size) {
            val block = chunks[i]
            val rawName = firstMatch(block, """class="music_name_block"[^>]*>\s*([^<]+?)\s*<""") ?: continue
            val name = decodeEntities(rawName)
            val achievement = firstMatch(block, """music_score_block[^>]*>\s*([\d.]+)\s*%""")
                ?.toDoubleOrNull() ?: continue
            val dxScore = Regex("""music_score_block[^>]*>\s*(\d+)\s*<""")
                .findAll(block).mapNotNull { it.groupValues[1].toIntOrNull() }.firstOrNull() ?: 0
            val fc = firstMatch(block, """fc_(app|ap|fcp|fc)\.png""") ?: ""
            val fs = firstMatch(block, """fs_(fsdp|fsp|fsd|fd|fs)\.png""") ?: ""
            out += HualiScore(name, level, achievement, dxScore, fc, fs)
        }
        return out
    }

    private fun firstMatch(text: String, pattern: String): String? =
        Regex(pattern).find(text)?.groupValues?.getOrNull(1)

    private fun decodeEntities(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .trim()

    private fun comboCode(fc: String): Int = when (fc.lowercase()) {
        "fc" -> 1
        "fcp" -> 2
        "ap" -> 3
        "app" -> 4
        else -> 0
    }

    private fun syncCode(fs: String): Int = when (fs.lowercase()) {
        "fs" -> 1
        "fsp" -> 2
        "fsd", "fd" -> 3
        "fsdp" -> 4
        else -> 0
    }

    /* ─────────────────────────── 曲名映射 ─────────────────────────── */

    private fun songIdIndex(): Map<String, Int> = synchronized(lock) {
        val ttlMs = 24 * 3600_000L
        val fresh = songFile.isFile && System.currentTimeMillis() - songFile.lastModified() < ttlMs
        if (!fresh) {
            runCatching {
                val text = get(SONG_LIST, CookieJar())
                val songs = JSONObject(text).optJSONArray("songs")
                    ?: throw IllegalStateException("曲目列表为空")
                songFile.writeText(text, Charsets.UTF_8)
                ctx.log("华立映射用的曲目列表已更新：${songs.length()} 首")
                songStamp = -1L
            }.onFailure { ctx.log("曲目列表更新失败：${it.message}") }
        }
        val stamp = songFile.lastModified()
        if (stamp == songStamp) return@synchronized songIndex
        val built = runCatching {
            val arr = JSONObject(songFile.readText(Charsets.UTF_8)).optJSONArray("songs") ?: JSONArray()
            val map = HashMap<String, Int>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optInt("id")
                val title = o.optString("title")
                if (id > 0 && title.isNotBlank()) map.putIfAbsent(normalize(title), id)
            }
            map
        }.getOrDefault(emptyMap())
        songIndex = built
        songStamp = stamp
        built
    }

    private fun normalize(raw: String): String {
        val folded = runCatching { Normalizer.normalize(raw, Normalizer.Form.NFKC) }.getOrDefault(raw)
        return folded.lowercase().filterNot { it.isWhitespace() || it == '\u3000' }
    }

    /* ─────────────────────────── HTTP + cookie ─────────────────────────── */

    private class CookieJar {
        private val map = LinkedHashMap<String, String>()

        fun isEmpty(): Boolean = map.isEmpty()

        fun header(): String = map.entries.joinToString("; ") { "${it.key}=${it.value}" }

        fun absorb(conn: HttpURLConnection) {
            conn.headerFields.forEach { (key, values) ->
                if (!key.equals("Set-Cookie", true)) return@forEach
                for (raw in values) {
                    val pair = raw.substringBefore(";")
                    val eq = pair.indexOf('=')
                    if (eq > 0) map[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
                }
            }
        }
    }

    /** 手动跟随 302，这样每一跳的 Set-Cookie 都能收进 jar。 */
    private fun get(url: String, jar: CookieJar): String {
        var current = url
        repeat(5) {
            val conn = URL(current).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 25_000
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
            if (!jar.isEmpty()) conn.setRequestProperty("Cookie", jar.header())
            try {
                val code = conn.responseCode
                jar.absorb(conn)
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: return ""
                    current = if (location.startsWith("http")) location else URL(URL(current), location).toString()
                    return@repeat
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                return text
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException("重定向次数过多")
    }

    private fun enc(raw: String): String =
        java.net.URLEncoder.encode(raw, "UTF-8").replace("+", "%20")
}
