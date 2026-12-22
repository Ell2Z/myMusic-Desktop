package com.github.mytv.music.data.native

import com.github.mytv.music.data.Playlist
import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.json.*
import java.net.URLEncoder

private const val MG_UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 9_1 like Mac OS X) AppleWebKit/601.1.46 (KHTML, like Gecko) Version/9.0 Mobile/13B143 Safari/601.1"
private const val MG_ANDROID_UA = "Android_migu/7.41.13 okhttp/3.12.13"
private const val MG_SEARCH_URL = "http://pd.musicapp.migu.cn/MIGUM2.0/v1.0/content/search_all.do"
private const val MG_PLAYLIST_SONGS_URL = "https://app.c.nf.migu.cn/MIGUM3.0/resource/playlist/song/v2.0"

class MiguSearchProvider : BaseNativeProvider(
    ProviderInfo(
        id = "migu", name = "咪咕音乐", search = true, download = true,
        searchPlaylist = true, playlistSongs = true, loginRequired = false
    )
) {
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.int(key: String): Int = str(key).toIntOrNull() ?: 0

    private fun searchUrl(keyword: String, page: Int, size: Int, type: String): String {
        val switches = when (type) {
            "playlist" -> """{"song":0,"album":0,"singer":0,"tagSong":0,"mvSong":0,"songlist":1,"bestShow":1}"""
            else -> """{"song":1,"album":0,"singer":0,"tagSong":0,"mvSong":0,"songlist":0,"bestShow":1}"""
        }
        return "$MG_SEARCH_URL?ua=Android_migu&version=5.0.1&text=${enc(keyword)}&pageNo=$page&pageSize=$size&searchSwitch=${enc(switches)}"
    }

    override suspend fun searchSongs(cookie: String, keyword: String): List<Song> {
        val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(searchUrl(keyword, 1, 30, "song"), userAgent = MG_UA)).jsonObject
        return root["songResultData"]?.jsonObject?.get("result")?.jsonArray.orEmpty().mapNotNull(::songFromJson)
    }

    override suspend fun searchPlaylists(cookie: String, keyword: String): List<Playlist> {
        val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(searchUrl(keyword, 1, 30, "playlist"), userAgent = MG_UA)).jsonObject
        return root["songListResultData"]?.jsonObject?.get("result")?.jsonArray.orEmpty().mapNotNull { element ->
            val x = element.jsonObject
            val id = x.str("id")
            val name = x.str("name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            val images = x["imgItems"] as? JsonArray
            val image = images?.firstOrNull()?.jsonObject?.str("img").orEmpty().ifBlank { x.str("musicListPicUrl") }
            Playlist(
                id = id, name = name, cover = image, trackCount = x.str("musicNum").toIntOrNull() ?: 0,
                playCount = x.str("playNum").toLongOrNull() ?: 0L,
                creator = x.str("userName").ifBlank { x.str("ownerName") },
                source = "migu", link = "https://music.migu.cn/v3/music/playlist/$id",
                extra = mapOf("type" to "playlist", "resource_type" to x.str("resourceType").ifBlank { "2021" })
            )
        }
    }

    override suspend fun playlistSongs(cookie: String, id: String): List<Song> {
        require(id.isNotBlank()) { "咪咕歌单 ID 为空" }
        val songs = mutableListOf<Song>()
        val seen = mutableSetOf<String>()
        for (page in 1..20) {
            val url = "$MG_PLAYLIST_SONGS_URL?pageNo=$page&pageSize=50&playlistId=${enc(id)}"
            val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(
                url, headers = mapOf("Referer" to "http://music.migu.cn/"), userAgent = MG_ANDROID_UA
            )).jsonObject
            val code = root.str("code")
            if (code.isNotBlank() && code != "000000") error("咪咕歌单接口错误：${root.str("info")}（$code）")
            val items = root["data"]?.jsonObject?.get("songList")?.jsonArray.orEmpty()
            if (items.isEmpty()) break
            val before = songs.size
            items.mapNotNull(::songFromJson).forEach { song ->
                val key = song.extra["content_id"].orEmpty().ifBlank { song.id }
                if (seen.add(key)) songs += song
            }
            if (items.size < 50 || songs.size == before) break
            val total = root["data"]?.jsonObject?.get("totalCount")?.jsonPrimitive?.intOrNull ?: 0
            if (total > 0 && songs.size >= total) break
        }
        if (songs.isEmpty()) error("咪咕歌单没有可播放歌曲")
        return songs
    }

    private fun songFromJson(element: JsonElement): Song? {
        val x = element.jsonObject
        fun str(k: String) = x.str(k)
        val formats = (x["newRateFormats"] ?: x["rateFormats"] ?: x["audioFormats"]) as? JsonArray ?: JsonArray(emptyList())
        val ranked = formats.mapNotNull { item ->
            val f = item.jsonObject
            val tone = f.str("formatType").uppercase()
            val rank = when (tone) { "ZQ" -> 5; "SQ" -> 4; "HQ" -> 3; "PQ" -> 2; "LQ" -> 1; else -> 0 }
            if (rank == 0) null else f to rank
        }.maxByOrNull { it.second }?.first ?: return null
        val contentId = str("contentId").ifBlank { str("id") }
        val name = str("name").ifBlank { str("songName") }
        if (contentId.isBlank() || name.isBlank()) return null
        val resourceType = ranked.str("resourceType").ifBlank { "2" }
        val artists = (x["singers"] ?: x["artists"] ?: x["singerList"]) as? JsonArray
        val artist = artists?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }?.joinToString(" / ").orEmpty().ifBlank { str("singer") }
        val album = (x["albums"] as? JsonArray)?.firstOrNull()?.jsonObject?.str("name").orEmpty().ifBlank { str("album") }
        val images = x["imgItems"] as? JsonArray
        val cover = images?.firstOrNull()?.jsonObject?.str("img").orEmpty().ifBlank { str("img1") }
        return Song(
            id = "$contentId|$resourceType", name = name, artist = artist, album = album,
            duration = str("duration").toIntOrNull() ?: 0, source = "migu",
            cover = if (cover.startsWith("//")) "https:$cover" else cover,
            link = "https://music.migu.cn/v3/music/song/$contentId",
            extra = mapOf(
                "content_id" to contentId, "resource_type" to resourceType,
                "copyright_id" to str("copyrightId"), "song_id" to str("songId"), "album_id" to str("albumId")
            )
        )
    }

    override suspend fun downloadUrl(cookie: String, song: Song, quality: AudioQuality): String {
        require(song.source == "migu") { "歌曲来源不是咪咕" }
        val contentId = song.extra["content_id"].orEmpty().ifBlank { song.id.substringBefore("|") }
        val resourceType = song.extra["resource_type"].orEmpty().ifBlank { "2" }
        val tones = when (quality) {
            AudioQuality.High -> listOf("HQ")
            AudioQuality.Higher -> listOf("SQ", "HQ")
            AudioQuality.Standard, AudioQuality.Preview -> listOf("PQ", "LQ")
            else -> listOf("ZQ", "SQ", "HQ", "PQ", "LQ")
        }
        for (tone in tones) {
            val url = "https://c.musicapp.migu.cn/MIGUM2.0/v2.1/content/listen-url?netType=01&resourceType=${enc(resourceType)}&contentId=${enc(contentId)}&toneFlag=$tone"
            val root = runCatching {
                NativeHttp.json.parseToJsonElement(NativeHttp.get(
                    url, headers = mapOf("Referer" to "https://music.migu.cn/"), cookie = cookie, userAgent = MG_ANDROID_UA
                )).jsonObject
            }.getOrNull() ?: continue
            val stream = root["data"]?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
            if (stream.startsWith("http")) return stream
        }
        throw IllegalStateException("咪咕未返回完整播放地址，歌曲可能仅试听或无版权")
    }
}
