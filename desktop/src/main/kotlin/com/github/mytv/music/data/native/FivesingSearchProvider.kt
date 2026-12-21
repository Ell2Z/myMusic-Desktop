package com.github.mytv.music.data.native

import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import java.net.URLEncoder

private val FIVESING_SEARCH_INFO = ProviderInfo(
    id = "fivesing",
    name = "5sing",
    search = false,
    download = true,
    loginRequired = false,
    note = "仅作为其他音源播放失败时的自动兜底，不参与发现页和常规搜索。",
)

/**
 * 5sing 兜底适配器：只由播放故障恢复流程调用，不参与常规搜索或发现页。
 */
class FivesingSearchProvider : BaseNativeProvider(FIVESING_SEARCH_INFO) {

    override suspend fun downloadUrl(cookie: String, song: Song, quality: AudioQuality): String {
        require(song.source == "fivesing") { "歌曲来源不是 5sing" }
        val songId = song.extra["songid"]?.takeIf { it.isNotBlank() } ?: song.id.substringBefore("|")
        val songType = song.extra["songtype"]?.takeIf { it.isNotBlank() } ?: song.id.substringAfter("|", "")
        require(songId.isNotBlank() && songType.isNotBlank()) { "5sing 歌曲 ID 无效" }
        val params = "songid=$songId&songtype=$songType"
        val body = NativeHttp.get(
            "http://mobileapi.5sing.kugou.com/song/getSongUrl?$params",
            headers = mapOf("Referer" to "http://5sing.kugou.com/"),
            userAgent = USER_AGENT,
        )
        val response = NativeHttp.json.decodeFromString<FivesingUrlResponse>(body)
        if (response.code != 1000) error("5sing 取流接口返回错误：${response.code}")
        val selected = when (quality) {
            AudioQuality.High -> listOf(response.data.sq, response.data.sqBackup).firstOrNull { it.isNotBlank() }.orEmpty()
            AudioQuality.Higher -> listOf(response.data.hq, response.data.hqBackup).firstOrNull { it.isNotBlank() }.orEmpty()
            AudioQuality.Standard, AudioQuality.Preview -> listOf(response.data.lq, response.data.lqBackup).firstOrNull { it.isNotBlank() }.orEmpty()
            else -> response.data.best()
        }
        return selected.ifBlank { error("5sing 没有可用的播放地址") }
    }

    override suspend fun searchSongs(cookie: String, keyword: String): List<Song> {
        val params = linkedMapOf(
            "keyword" to keyword.trim(),
            "sort" to "1",
            "page" to "1",
            "filter" to "0",
            "type" to "0",
        )
        val query = params.entries.joinToString("&") { (key, value) ->
            "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
        }
        val body = NativeHttp.get(
            "http://search.5sing.kugou.com/home/json?$query",
            headers = mapOf("Referer" to "http://5sing.kugou.com/"),
            userAgent = USER_AGENT,
        )
        val response = NativeHttp.json.decodeFromString<FivesingSearchResponse>(body)
        return response.list.mapNotNull { item ->
            if (item.songId <= 0 || item.typeEname.isBlank() || item.songName.isBlank()) {
                return@mapNotNull null
            }
            val name = cleanText(item.songName)
            val artist = cleanText(item.singer)
            Song(
                id = "${item.songId}|${item.typeEname}",
                name = name,
                artist = artist,
                duration = if (item.songSize > 0) (item.songSize * 8 / 320_000).toInt() else 0,
                size = item.songSize,
                source = "fivesing",
                link = "http://5sing.kugou.com/${item.typeEname}/${item.songId}.html",
                extra = mapOf(
                    "songid" to item.songId.toString(),
                    "songtype" to item.typeEname,
                ),
            )
        }
    }

    private fun cleanText(value: String): String = value
        .replace(Regex("<[^>]*>"), "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .trim()

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    }
}

@Serializable
private data class FivesingSearchResponse(
    val list: List<FivesingSearchItem> = emptyList(),
)

@Serializable
private data class FivesingSearchItem(
    val songId: Long = 0,
    val songName: String = "",
    val singer: String = "",
    val songSize: Long = 0,
    val typeEname: String = "",
)

@Serializable
private data class FivesingUrlResponse(
    val code: Int = 0,
    val data: FivesingUrlData = FivesingUrlData(),
)

@Serializable
private data class FivesingUrlData(
    @kotlinx.serialization.SerialName("squrl") val sq: String = "",
    @kotlinx.serialization.SerialName("squrl_backup") val sqBackup: String = "",
    @kotlinx.serialization.SerialName("hqurl") val hq: String = "",
    @kotlinx.serialization.SerialName("hqurl_backup") val hqBackup: String = "",
    @kotlinx.serialization.SerialName("lqurl") val lq: String = "",
    @kotlinx.serialization.SerialName("lqurl_backup") val lqBackup: String = "",
) {
    fun best(): String = listOf(sq, sqBackup, hq, hqBackup, lq, lqBackup).firstOrNull { it.isNotBlank() }.orEmpty()
}
