package com.github.mytv.music.data.native

import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.json.*
import java.util.UUID

private const val QQ_API = "https://u.y.qq.com/cgi-bin/musicu.fcg"
private const val QQ_MODULE = "music.search.SearchCgiService"
private const val QQ_METHOD = "DoSearchForQQMusicDesktop"
private const val QQ_COVER = "https://y.gtimg.cn/music/photo_new/T002R300x300M000"
private const val QQ_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"

private data class QqStreamTier(val prefix: String, val ext: String, val quality: AudioQuality)

private val QQ_STREAM_TIERS = listOf(
    QqStreamTier("AI00", "flac", AudioQuality.Master),
    QqStreamTier("Q001", "flac", AudioQuality.Atmos51),
    QqStreamTier("Q000", "flac", AudioQuality.Atmos),
    QqStreamTier("F000", "flac", AudioQuality.Lossless),
    QqStreamTier("O801", "ogg", AudioQuality.Ultra),
    QqStreamTier("M800", "mp3", AudioQuality.High),
    QqStreamTier("M500", "mp3", AudioQuality.Standard),
)

class QQSearchProvider : BaseNativeProvider(
    ProviderInfo(id = "qq", name = "QQ音乐", search = true, loginRequired = false)
) {
    override val supportsSearchPagination = true

    override suspend fun downloadUrl(cookie: String, song: Song, quality: AudioQuality): String {
        require(song.source == "qq") { "歌曲来源不是 QQ 音乐" }
        val mid = song.extra["songmid"]?.takeIf { it.isNotBlank() } ?: song.id
        require(mid.isNotBlank()) { "QQ 音乐歌曲 ID 为空" }

        val tiers = if (quality == AudioQuality.Auto) {
            QQ_STREAM_TIERS
        } else {
            QQ_STREAM_TIERS.filter { it.quality == quality }
        }
        require(tiers.isNotEmpty()) { "QQ 音乐不支持音质：${quality.id}" }

        val filenames = tiers.associateBy { "${it.prefix}$mid$mid.${it.ext}" }
        val uin = cookieValue(cookie, "qm_str_musicid")
            .ifBlank { cookieValue(cookie, "uin") }
            .ifBlank { cookieValue(cookie, "wxuin") }
            .removePrefix("o")
            .ifBlank { "0" }
        val musicKey = cookieValue(cookie, "qm_keyst")
            .ifBlank { cookieValue(cookie, "qqmusic_key") }
            .ifBlank { cookieValue(cookie, "musickey") }
        val gtk = if (musicKey.isBlank()) 5381 else gtk33(musicKey)
        val body = buildJsonObject {
            putJsonObject("comm") {
                put("cv", 4747474)
                put("ct", 24)
                put("format", "json")
                put("inCharset", "utf-8")
                put("outCharset", "utf-8")
                put("platform", "yqq.json")
                put("needNewCode", 1)
                put("uin", uin)
                put("g_tk", gtk)
                put("g_tk_new_20200303", gtk)
            }
            putJsonObject("req_1") {
                put("module", "music.vkey.GetVkey")
                put("method", "UrlGetVkey")
                putJsonObject("param") {
                    put("guid", UUID.randomUUID().toString().replace("-", ""))
                    putJsonArray("songmid") { tiers.forEach { add(JsonPrimitive(mid)) } }
                    putJsonArray("songtype") { tiers.forEach { add(JsonPrimitive(0)) } }
                    put("uin", uin)
                    put("ctx", 0)
                    putJsonArray("filename") { filenames.keys.forEach { add(JsonPrimitive(it)) } }
                }
            }
        }
        val response = NativeHttp.postJson(
            QQ_API,
            body.toString(),
            headers = mapOf("Referer" to "https://y.qq.com/", "Origin" to "https://y.qq.com"),
            cookie = cookie,
            randomIp = true,
            userAgent = QQ_UA,
        )
        val root = NativeHttp.json.parseToJsonElement(response.body).jsonObject
        val node = root["req_1"]?.jsonObject ?: error("QQ 音乐取流响应缺少 req_1")
        val code = node["code"]?.jsonPrimitive?.intOrNull ?: -1
        if (code != 0) error("QQ 音乐取流接口错误：$code")
        val entries = node["data"]?.jsonObject?.get("midurlinfo")?.jsonArray.orEmpty()
        val urls = entries.mapNotNull { element ->
            val item = element.jsonObject
            val filename = item["filename"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val purl = item["purl"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (purl.isBlank()) null else filenames[filename]?.let { tier ->
                tier to if (purl.startsWith("http")) purl else "https://isure.stream.qqmusic.qq.com/$purl"
            }
        }
        val selected = tiers.firstNotNullOfOrNull { wanted ->
            urls.firstOrNull { it.first == wanted }?.second
        }
        return selected ?: error("QQ 音乐没有返回可播放地址，可能需要会员或受版权/地区限制")
    }

    private fun cookieValue(cookie: String, key: String): String =
        cookie.split(';').firstNotNullOfOrNull { part ->
            val index = part.indexOf('=')
            if (index > 0 && part.substring(0, index).trim() == key) part.substring(index + 1).trim() else null
        }.orEmpty()

    private fun gtk33(value: String): Int {
        var hash = 5381
        for (char in value) hash += (hash shl 5) + char.code
        return hash and 0x7fffffff
    }

    override suspend fun searchSongs(cookie: String, keyword: String): List<Song> =
        searchSongsPage(cookie, keyword, 1, 20).songs

    override suspend fun searchSongsPage(cookie: String, keyword: String, page: Int, limit: Int): SongSearchPage {
        val p = page.coerceAtLeast(1)
        val n = limit.coerceIn(1, 50)
        val payload = buildJsonObject {
            putJsonObject("comm") {
                put("_channelid", "0")
                put("_os_version", "6.2.9200-2")
                put("ct", "19")
                put("cv", "2151")
                put("guid", "1F70E520B2EAA7D25E11760783C53CA9")
                put("patch", "118")
                put("psrf_access_token_expiresAt", 0)
                put("psrf_qqaccess_token", "")
                put("psrf_qqopenid", "")
                put("psrf_qqunionid", "")
                put("tmeAppID", "qqmusic")
                put("tmeLoginType", 0)
                put("uin", "0")
                put("wid", "7223299733393904640")
                put("inCharset", "utf-8")
                put("outCharset", "utf-8")
            }
            putJsonObject(QQ_MODULE) {
                put("module", QQ_MODULE)
                put("method", QQ_METHOD)
                putJsonObject("param") {
                    put("grp", 1)
                    put("num_per_page", n)
                    put("page_num", p)
                    put("query", keyword)
                    put("search_type", 0)
                    put("remoteplace", "txt.newclient.top")
                    put("searchid", UUID.randomUUID().toString().replace("-", "").uppercase() + "00001")
                }
            }
        }
        val body = NativeHttp.postJson(
            QQ_API, payload.toString(),
            headers = mapOf("Referer" to "https://y.qq.com/", "Accept" to "application/json"),
            randomIp = true, userAgent = QQ_UA,
        ).body
        val root = NativeHttp.json.parseToJsonElement(body).jsonObject
        val node = root[QQ_MODULE]?.jsonObject ?: error("QQ音乐搜索响应缺少节点")
        val code = node["code"]?.jsonPrimitive?.intOrNull ?: 0
        if (code != 0) error("QQ音乐搜索接口错误：$code")
        val items = node["data"]?.jsonObject?.get("body")?.jsonObject
            ?.get("song")?.jsonObject?.get("list")?.jsonArray.orEmpty()
        val songs = items.mapNotNull { element ->
            val item = element.jsonObject
            fun string(obj: JsonObject, key: String) = obj[key]?.jsonPrimitive?.contentOrNull.orEmpty()
            fun long(obj: JsonObject, key: String) = obj[key]?.jsonPrimitive?.longOrNull ?: 0L
            val album = item["album"]?.jsonObject ?: JsonObject(emptyMap())
            val file = item["file"]?.jsonObject ?: JsonObject(emptyMap())
            val mid = string(item, "songmid").ifBlank { string(item, "mid") }
            val name = string(item, "songname").ifBlank { string(item, "title") }.ifBlank { string(item, "name") }
            if (mid.isBlank() || name.isBlank()) return@mapNotNull null
            val artists = item["singer"]?.jsonArray.orEmpty()
                .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
            val seconds = item["interval"]?.jsonPrimitive?.intOrNull ?: 0
            val flac = long(file, "size_flac")
            val mp3 = long(file, "size_320mp3")
            val low = long(file, "size_128mp3")
            val size = if (flac > 0) flac else if (mp3 > 0) mp3 else low
            val bitrate = if (flac > 0 && seconds > 0) (flac * 8 / 1000 / seconds).toInt()
                else if (mp3 > 0) 320 else if (low > 0) 128 else 0
            val albumMid = string(item, "albummid").ifBlank { string(album, "mid") }
            Song(
                id = mid,
                name = name,
                artist = artists.joinToString("、"),
                album = string(item, "albumname").ifBlank { string(album, "name") }.ifBlank { string(album, "title") },
                duration = seconds,
                size = size,
                bitrate = bitrate,
                source = "qq",
                cover = if (albumMid.isBlank()) "" else "$QQ_COVER$albumMid.jpg",
                link = "https://y.qq.com/n/ryqq/songDetail/$mid",
                extra = mapOf("songmid" to mid),
            )
        }
        return SongSearchPage(songs, p, songs.size >= n)
    }
}
