package com.github.mytv.music.data.native

import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import com.github.mytv.music.data.Playlist
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * 网易云公开歌曲搜索。桌面第一阶段只迁移匿名搜索，不携带 Android 登录、
 * 播放、缓存或账号管理逻辑。
 */
class NetEaseSearchProvider : BaseNativeProvider(
    ProviderInfo(
        id = "netease",
        name = "网易云音乐",
        search = true,
        recommendedPlaylists = true,
        playlistSongs = true,
    )
) {

    override suspend fun downloadUrl(cookie: String, song: Song, quality: AudioQuality): String {
        require(song.source == "netease") { "歌曲来源不是网易云音乐" }
        val songId = song.extra["song_id"]?.takeIf { it.isNotBlank() } ?: song.id
        require(songId.isNotBlank()) { "网易云歌曲 ID 为空" }

        val rates = when (quality) {
            AudioQuality.Auto -> listOf(320000, 128000)
            AudioQuality.High -> listOf(320000)
            AudioQuality.Higher -> listOf(192000)
            AudioQuality.Standard, AudioQuality.Preview -> listOf(128000)
            else -> error("当前桌面版暂不支持网易云音质：${quality.id}")
        }
        for (rate in rates) {
            val payload = """{"ids":"[$songId]","br":$rate}"""
            val (params, encSecKey) = NativeCrypto.encryptWeApi(payload)
            val response = NativeHttp.postForm(
                DOWNLOAD_API,
                form = mapOf("params" to params, "encSecKey" to encSecKey),
                headers = mapOf("Referer" to "http://music.163.com/"),
                cookie = cookie,
                randomIp = true,
            )
            val root = NativeHttp.json.parseToJsonElement(response.body).jsonObject
            val item = root["data"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
            val url = item["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (url.startsWith("http://") || url.startsWith("https://")) return url
        }
        error("网易云音乐没有返回可播放地址，可能受会员、版权或地区限制")
    }

    override suspend fun recommendedPlaylists(cookie: String): List<Playlist> {
        val payload = """{"limit":30,"total":true,"n":1000}"""
        val (params, encSecKey) = NativeCrypto.encryptWeApi(payload)
        val body = NativeHttp.postForm("https://music.163.com/weapi/personalized/playlist", mapOf("params" to params, "encSecKey" to encSecKey), headers = mapOf("Referer" to REFERER), cookie = cookie, randomIp = true).body
        val root = NativeHttp.json.parseToJsonElement(body).jsonObject
        val items = root["result"]?.jsonArray.orEmpty()
        return items.mapNotNull { e ->
            val x=e.jsonObject
            fun s(k:String)=x[k]?.jsonPrimitive?.contentOrNull.orEmpty()
            val id=s("id"); val name=s("name"); if(id.isBlank()||name.isBlank()) return@mapNotNull null
            Playlist(id=id,name=name,cover=s("picUrl"),trackCount=s("trackCount").toIntOrNull()?:0,playCount=s("playCount").toLongOrNull()?:0,creator=s("copywriter").ifBlank{"网易云推荐"},description=s("copywriter"),source="netease",link="https://music.163.com/#/playlist?id=$id")
        }
    }

    override suspend fun playlistSongs(cookie: String, id: String): List<Song> {
        val payload = """{"id":$id,"n":1000,"s":0}"""
        val (params, encSecKey) = NativeCrypto.encryptWeApi(payload)
        val body = NativeHttp.postForm("https://music.163.com/weapi/v6/playlist/detail", mapOf("params" to params, "encSecKey" to encSecKey), headers = mapOf("Referer" to REFERER), cookie = cookie, randomIp = true).body
        val root = NativeHttp.json.parseToJsonElement(body).jsonObject
        val tracks = root["playlist"]?.jsonObject?.get("tracks")?.jsonArray.orEmpty()
        return tracks.mapNotNull { e ->
            val x=e.jsonObject
            fun s(k:String)=x[k]?.jsonPrimitive?.contentOrNull.orEmpty()
            val songId=s("id"); val name=s("name"); if(songId.isBlank()||name.isBlank()) return@mapNotNull null
            val artists=x["ar"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
            val album=x["al"]?.jsonObject
            Song(id=songId,name=name,artist=artists.joinToString("、"),album=album?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty(),duration=(x["dt"]?.jsonPrimitive?.intOrNull?:0)/1000,cover=album?.get("picUrl")?.jsonPrimitive?.contentOrNull.orEmpty(),source="netease",link="https://music.163.com/#/song?id=$songId",extra=mapOf("song_id" to songId))
        }
    }

    override val supportsSearchPagination: Boolean = true

    override suspend fun searchSongs(cookie: String, keyword: String): List<Song> =
        searchSongsPage(cookie, keyword, page = 1, limit = 10).songs

    override suspend fun searchSongsPage(
        cookie: String,
        keyword: String,
        page: Int,
        limit: Int,
    ): SongSearchPage {
        require(keyword.isNotBlank()) { "搜索内容不能为空" }
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, 50)
        val payload = NativeHttp.json.encodeToString(
            SearchPayload.serializer(),
            SearchPayload(
                s = keyword.trim(),
                type = 1,
                offset = (safePage - 1) * safeLimit,
                limit = safeLimit,
                header = """{"os":"pc","appver":"","osver":"","deviceId":"pyncm!","requestId":"${NativeCrypto.randomString(16)}"}""",
            )
        )
        val response = NativeHttp.postForm(
            SEARCH_EAPI,
            form = mapOf("params" to NativeCrypto.encryptEApi(SEARCH_EAPI, payload)),
            headers = mapOf("Referer" to REFERER),
            cookie = "",
            randomIp = true,
        )
        val root = NativeHttp.json.decodeFromString<SearchResponse>(response.body)
        val songs = root.result?.songs.orEmpty().map(::toSong)
        return SongSearchPage(songs, safePage, songs.size >= safeLimit)
    }

    private fun toSong(item: SearchSong): Song {
        val size = when {
            item.privilege.fl >= 320000 && item.h.size > 0 -> item.h.size
            item.privilege.fl >= 192000 && item.m.size > 0 -> item.m.size
            else -> item.l.size
        }
        val duration = item.dt / 1000
        val bitrate = if (duration > 0 && size > 0L) {
            (size * 8 / 1000 / duration).toInt()
        } else {
            128
        }
        val level = item.privilege.maxBrLevel.ifBlank { item.privilege.plLevel }
            .trim().lowercase()
        return Song(
            id = item.id.toString(),
            name = item.name,
            artist = item.ar.joinToString("、") { it.name },
            album = item.al.name,
            duration = duration,
            size = size,
            bitrate = bitrate,
            source = info.id,
            cover = item.al.picUrl,
            link = "https://music.163.com/#/song?id=${item.id}",
            extra = buildMap {
                put("song_id", item.id.toString())
                if (level.isNotBlank()) put("netease_level", level)
            },
            isVip = item.fee != 0 || item.privilege.fee != 0,
        )
    }

    @Serializable
    private data class SearchPayload(
        val s: String,
        val type: Int,
        val offset: Int,
        val limit: Int,
        val header: String,
    )

    @Serializable
    private data class SearchResponse(val result: SearchResult? = null)

    @Serializable
    private data class SearchResult(val songs: List<SearchSong> = emptyList())

    @Serializable
    private data class SearchSong(
        val id: Long = 0,
        val name: String = "",
        val ar: List<SearchArtist> = emptyList(),
        val al: SearchAlbum = SearchAlbum(),
        val dt: Int = 0,
        val fee: Int = 0,
        val privilege: SearchPrivilege = SearchPrivilege(),
        val h: SearchSize = SearchSize(),
        val m: SearchSize = SearchSize(),
        val l: SearchSize = SearchSize(),
    )

    @Serializable
    private data class SearchArtist(val name: String = "", val id: Long = 0)

    @Serializable
    private data class SearchAlbum(
        val id: Long = 0,
        val name: String = "",
        val picUrl: String = "",
    )

    @Serializable
    private data class SearchPrivilege(
        val fl: Int = 0,
        val fee: Int = 0,
        @SerialName("maxBrLevel") val maxBrLevel: String = "",
        @SerialName("plLevel") val plLevel: String = "",
    )

    @Serializable
    private data class SearchSize(val size: Long = 0)

    private companion object {
        const val REFERER = "http://music.163.com/"
        const val DOWNLOAD_API = "http://music.163.com/weapi/song/enhance/player/url"
        const val SEARCH_EAPI = "https://music.163.com/eapi/cloudsearch/pc"
    }
}
