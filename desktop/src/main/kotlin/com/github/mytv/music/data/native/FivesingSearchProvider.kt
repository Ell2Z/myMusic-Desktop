package com.github.mytv.music.data.native

import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import java.net.URLEncoder

private val FIVESING_SEARCH_INFO = ProviderInfo(
    id = "fivesing",
    name = "5sing",
    search = true,
    loginRequired = false,
    note = "仅接入公开歌曲搜索；播放地址解析暂未接入。",
)

/**
 * 5sing 公开搜索适配器。这里只实现歌曲搜索，不引入 Android 端登录、
 * 下载或播放器相关代码。
 */
class FivesingSearchProvider : BaseNativeProvider(FIVESING_SEARCH_INFO) {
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
