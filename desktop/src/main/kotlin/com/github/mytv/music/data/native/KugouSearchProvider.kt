package com.github.mytv.music.data.native

import com.github.mytv.music.data.Playlist
import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.json.*
import java.net.URLEncoder

private const val KG_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0 Safari/537.36"
private const val KG_MOBILE_UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"

class KugouSearchProvider : BaseNativeProvider(
    ProviderInfo(
        id = "kugou", name = "酷狗音乐", search = true, download = true,
        searchPlaylist = true, recommendedPlaylists = true, playlistSongs = true,
        loginRequired = false
    )
) {
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.int(key: String): Int = str(key).toIntOrNull() ?: 0
    private fun JsonObject.long(key: String): Long = str(key).toLongOrNull() ?: 0L

    override suspend fun searchSongs(cookie: String, keyword: String): List<Song> {
        val url = "https://songsearch.kugou.com/song_search_v2?keyword=${enc(keyword)}&platform=WebFilter&format=json&page=1&pagesize=30&userid=-1&clientver=&tag=em&filter=2&iscorrection=1&privilege_filter=0"
        val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(url, cookie = cookie, randomIp = true, userAgent = KG_UA)).jsonObject
        return root["data"]?.jsonObject?.get("lists")?.jsonArray.orEmpty().mapNotNull { element ->
            val x = element.jsonObject
            val hash = listOf(x.str("FileHash"), x.str("HQFileHash"), x.str("SQFileHash"), x.str("ResFileHash")).firstOrNull { it.isNotBlank() }.orEmpty()
            val name = x.str("SongName")
            if (hash.isBlank() || name.isBlank()) return@mapNotNull null
            Song(
                id = hash, name = name, artist = x.str("SingerName"), album = x.str("AlbumName"),
                albumId = x.str("AlbumID"), duration = x.int("Duration"), source = "kugou",
                cover = x.str("Image").replace("{size}", "240"),
                link = "https://www.kugou.com/song/#hash=$hash",
                extra = mapOf("hash" to hash, "album_id" to x.str("AlbumID"), "file_hash" to x.str("FileHash"), "hq_hash" to x.str("HQFileHash"), "sq_hash" to x.str("SQFileHash"), "res_hash" to x.str("ResFileHash"))
            )
        }
    }

    override suspend fun searchPlaylists(cookie: String, keyword: String): List<Playlist> {
        val url = "http://mobilecdn.kugou.com/api/v3/search/special?keyword=${enc(keyword)}&platform=WebFilter&format=json&page=1&pagesize=30&filter=0"
        val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(url, cookie = cookie, randomIp = true, userAgent = KG_MOBILE_UA)).jsonObject
        return root["data"]?.jsonObject?.get("info")?.jsonArray.orEmpty().mapNotNull { element ->
            val x = element.jsonObject
            val id = x.str("specialid")
            if (id.isBlank() || id == "0") return@mapNotNull null
            Playlist(
                id = id, name = x.str("specialname"), cover = x.str("imgurl").replace("{size}", "240"),
                trackCount = x.int("songcount"), playCount = x.long("playcount"), creator = x.str("nickname"),
                description = x.str("intro"), source = "kugou",
                link = "https://www.kugou.com/yy/special/single/$id.html"
            )
        }
    }

    override suspend fun recommendedPlaylists(cookie: String): List<Playlist> {
        val url = "http://m.kugou.com/plist/index&json=true"
        val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(
            url, headers = mapOf("Referer" to "http://m.kugou.com/"), cookie = cookie,
            randomIp = true, userAgent = KG_MOBILE_UA
        )).jsonObject
        val items = root["plist"]?.jsonObject?.get("list")?.jsonObject?.get("info")?.jsonArray.orEmpty()
        val playlists = items.mapNotNull { element ->
            val x = element.jsonObject
            val id = x.str("specialid")
            if (id.isBlank() || id == "0") return@mapNotNull null
            Playlist(
                id = id, name = x.str("specialname"), cover = x.str("imgurl").replace("{size}", "240"),
                trackCount = x.int("songcount"), playCount = x.long("playcount"), creator = x.str("username"),
                description = x.str("intro"), source = "kugou",
                link = "https://www.kugou.com/yy/special/single/$id.html"
            )
        }
        if (playlists.isEmpty()) error("酷狗暂未返回推荐歌单")
        return playlists
    }

    override suspend fun playlistSongs(cookie: String, id: String): List<Song> {
        val playlistId = id.trim()
        require(playlistId.isNotBlank()) { "酷狗歌单 ID 为空" }
        val songs = mutableListOf<Song>()
        val seen = mutableSetOf<String>()
        var page = 1
        while (page <= 20) {
            val url = "http://mobilecdn.kugou.com/api/v3/special/song?specialid=${enc(playlistId)}&page=$page&pagesize=500&version=9108&area_code=1"
            val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(url, cookie = cookie, randomIp = true, userAgent = KG_MOBILE_UA)).jsonObject
            val data = root["data"]?.jsonObject ?: break
            val items = data["info"]?.jsonArray.orEmpty()
            if (items.isEmpty()) break
            items.forEach { element ->
                val x = element.jsonObject
                val trans = x["trans_param"] as? JsonObject
                val hash = listOf(x.str("hash"), x.str("SQFileHash"), x.str("HQFileHash"), x.str("ResFileHash"), trans?.str("ogg_320_hash").orEmpty(), x.str("FileHash")).firstOrNull { it.isNotBlank() }.orEmpty()
                if (hash.isBlank() || !seen.add(hash)) return@forEach
                val filename = x.str("filename")
                val parts = filename.split(" - ", limit = 2)
                val artist = x.str("singername").ifBlank { parts.firstOrNull().orEmpty() }
                val name = x.str("songname").ifBlank { parts.getOrNull(1).orEmpty().ifBlank { filename } }
                val cover = trans?.str("union_cover").orEmpty().replace("{size}", "240")
                val album = x.str("album_name").ifBlank { x.str("remark") }
                songs += Song(
                    id = hash, name = name, artist = artist, album = album, albumId = x.str("AlbumID"),
                    duration = x.int("duration"), size = x.long("filesize"), source = "kugou", cover = cover,
                    link = "https://www.kugou.com/song/#hash=$hash",
                    extra = mapOf("hash" to hash, "album_id" to x.str("AlbumID"), "file_hash" to x.str("FileHash"), "hq_hash" to x.str("HQFileHash"), "sq_hash" to x.str("SQFileHash"), "res_hash" to x.str("ResFileHash"))
                )
            }
            if (items.size < 500 || (data["total"]?.jsonPrimitive?.intOrNull ?: 0) in 1..songs.size) break
            page++
        }
        if (songs.isEmpty()) error("酷狗歌单没有可读取的歌曲")
        return songs
    }

    override suspend fun downloadUrl(cookie: String, song: Song, quality: AudioQuality): String {
        require(song.source == "kugou") { "歌曲来源不是酷狗" }
        val preferredHashes = when (quality) {
            AudioQuality.HiRes, AudioQuality.Lossless, AudioQuality.Master ->
                listOf("res_hash", "sq_hash", "hq_hash", "file_hash", "hash")
            AudioQuality.High, AudioQuality.Higher ->
                listOf("hq_hash", "sq_hash", "file_hash", "res_hash", "hash")
            AudioQuality.Standard, AudioQuality.Low, AudioQuality.Preview ->
                listOf("file_hash", "hq_hash", "sq_hash", "hash")
            else -> listOf("sq_hash", "res_hash", "hq_hash", "file_hash", "hash")
        }
        val hashes = preferredHashes.mapNotNull { song.extra[it]?.takeIf(String::isNotBlank) }
            .plus(song.id).distinct()
        val errors = mutableListOf<String>()
        for (hash in hashes) {
            val mobileUrl = "http://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=${enc(hash)}"
            val mobile = runCatching {
                NativeHttp.json.parseToJsonElement(NativeHttp.get(
                    mobileUrl, headers = mapOf("Referer" to "http://m.kugou.com/"), cookie = cookie,
                    randomIp = true, userAgent = KG_MOBILE_UA
                )).jsonObject
            }.getOrNull()
            val mobileStream = mobile?.get("url")?.jsonPrimitive?.contentOrNull
            if (!mobileStream.isNullOrBlank() && mobileStream.startsWith("http")) return mobileStream
            mobile?.let { errors += "hash $hash errcode=${it.str("errcode")}" }

            val webUrl = "https://wwwapi.kugou.com/yy/index.php?r=play/getdata&hash=${enc(hash)}&mid=1"
            val web = runCatching {
                NativeHttp.json.parseToJsonElement(NativeHttp.get(
                    webUrl, headers = mapOf("Referer" to "https://www.kugou.com/"), cookie = cookie,
                    randomIp = true, userAgent = KG_UA
                )).jsonObject
            }.getOrNull()
            val data = web?.get("data") as? JsonObject
            val stream = listOf("play_url", "play_backup_url").firstNotNullOfOrNull { key ->
                data?.get(key)?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("http") }
            }
            if (!stream.isNullOrBlank()) return stream
            web?.let { errors += "web hash $hash errcode=${it.str("errcode")}" }
        }
        throw IllegalStateException("酷狗暂未提供可播放地址（可能受版权限制）：${errors.joinToString("，")}")
    }
}
