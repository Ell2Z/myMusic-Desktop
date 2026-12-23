package com.github.mytv.music.data.native

import com.github.mytv.music.data.Playlist
import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.json.*
import java.net.URLEncoder
import java.util.UUID
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.File
import com.github.mytv.music.settings.DesktopSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest

private const val SODA_WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/136.0.0.0 Safari/537.36"
private const val SODA_ANDROID_UA = "com.luna.music/100198030 (Linux; U; Android 15; zh_CN_#Hans; ABR-AL80; Build/V417IR;tt-ok/3.12.13.19)"
private const val SODA_IMAGE_BASE = "https://p3-luna.douyinpic.com/img/"
private const val SODA_DEFAULT_SIGNER_URL = "https://signer.lingchuanbio.com/sign"
private const val SODA_DEFAULT_SIGNER_TOKEN = "b356ad402bc31ee9" + "e5a99cfdbf41eaa" + "39961a562251c3359"

class SodaSearchProvider(private val settingsStore: DesktopSettingsStore = DesktopSettingsStore()) : BaseNativeProvider(
    ProviderInfo(
        id = "soda", name = "汽水音乐", search = true, download = true,
        searchPlaylist = true, recommendedPlaylists = true, playlistSongs = true, loginRequired = false,
        note = "支持歌曲搜索、歌单浏览、SodaM 请求签名与 CENC 解密；免登录可播放范围以汽水接口实际授权为准。"
    )
) {
    private val qrLoginManager = SodaQrLoginManager()
    @Volatile private var signerDeviceId: String = settingsStore.load().sodaSignerDeviceId

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun JsonObject.str(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())

    private fun webSearchUrl(type: String, keyword: String, cursor: String = "0"): String {
        val params = linkedMapOf(
            "q" to keyword, "cursor" to cursor, "count" to "30",
            "search_id" to UUID.randomUUID().toString(), "search_method" to "input",
            "debug_params" to "", "from_search_id" to "", "search_scene" to "",
            "aid" to "386088", "device_platform" to "web", "channel" to "pc_web"
        )
        return "https://api.qishui.com/luna/pc/search/$type?" +
            params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
    }

    private suspend fun signedPcSearchBody(keyword: String, cursor: String = "0"): JsonObject? {
        val settings = settingsStore.load()
        val signerUrl = settings.sodaSignerUrl.trim()
        val signerToken = settings.sodaSignerToken.trim()
        val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/136.0.0.0 Safari/537.36 SodaMusic/3.2.1 Electron/36.4.0"
        val probeUrl = "https://api.qishui.com/luna/pc/track_v2?aid=386088&app_name=luna_pc&device_platform=windows"
        val probeHeaders = mapOf(
            "User-Agent" to ua, "Content-Type" to "application/json; charset=utf-8",
            "Accept" to "application/json", "x-luna-background-type" to "foreground",
            "x-luna-is-background-req" to "0", "x-luna-is-local-user" to "0"
        )
        val identity = signSodaRequest("POST", probeUrl, "", probeHeaders, signerUrl, signerToken)
        require(identity.deviceId.isNotBlank()) { "汽水签名服务没有返回设备标识" }
        val params = linkedMapOf(
            "aid" to "386088", "app_name" to "luna_pc", "region" to "cn",
            "geo_region" to "cn", "os_region" to "cn", "sim_region" to "",
            "device_id" to identity.deviceId, "cdid" to "", "iid" to identity.deviceId,
            "version_name" to "3.7.0", "version_code" to "30070000",
            "channel" to "official", "build_mode" to "master", "network_carrier" to "",
            "ac" to "wifi", "tz_name" to "Asia/Shanghai", "resolution" to "",
            "device_platform" to "windows", "device_type" to "Windows",
            "os_version" to "Windows 11", "fp" to identity.deviceId,
            "q" to keyword, "cursor" to cursor, "count" to "30",
            "search_id" to UUID.randomUUID().toString(), "search_method" to "input",
            "debug_params" to "", "from_search_id" to "", "search_scene" to "",
            "_rticket" to System.currentTimeMillis().toString()
        )
        val requestUrl = "https://api.qishui.com/luna/pc/search/all?" +
            params.toSortedMap().entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val headers = linkedMapOf(
            "User-Agent" to ua, "Accept" to "application/json",
            "Accept-Encoding" to "identity", "x-luna-background-type" to "foreground",
            "x-luna-is-background-req" to "0", "x-luna-is-local-user" to "0"
        )
        val signed = signSodaRequest("GET", requestUrl, "", headers, signerUrl, signerToken)
        headers.putAll(signed.headers)
        val response = NativeHttp.getResponse(signed.url, headers, cookie = "", userAgent = ua)
        if (response.body.isBlank() || response.body.contains("empty_search")) return null
        return NativeHttp.json.parseToJsonElement(response.body).jsonObject
    }

    private suspend fun searchBody(type: String, keyword: String, cookie: String, cursor: String = "0"): JsonObject {
        try {
            signedPcSearchBody(keyword, cursor)?.let { return it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the public web / Android search fallbacks if the signed PC endpoint is unavailable.
        }
        val webError = runCatching {
            NativeHttp.get(
                webSearchUrl(type, keyword, cursor),
                headers = mapOf("Accept" to "application/json"),
                cookie = "",
                userAgent = SODA_WEB_UA
            )
        }.mapCatching { NativeHttp.json.parseToJsonElement(it).jsonObject }
            .mapCatching { root ->
                val status = root["status_code"]?.jsonPrimitive?.intOrNull ?: 0
                if (status != 0) error("汽水 Web 搜索接口错误：$status")
                root
            }
        if (webError.isSuccess) return webError.getOrThrow()

        val params = linkedMapOf(
            "device_platform" to "android", "os" to "android", "ssmix" to "a",
            "cdid" to "46556f98-1720-4248-83da-62b74b60b46a",
            "channel" to "xiaomi_8478_64", "aid" to "8478", "app_name" to "luna",
            "version_code" to "100198030", "version_name" to "19.8.0",
            "manifest_version_code" to "100198030", "update_version_code" to "100198030",
            "resolution" to "1080*1920", "dpi" to "480", "device_type" to "ABR-AL80",
            "device_brand" to "HUAWEI", "language" to "zh", "os_api" to "35",
            "os_version" to "15", "ac" to "wifi", "device_model" to "ABR-AL80",
            "save_power" to "0", "font_size" to "1.00", "luna_first_launch_apk_type" to "normal_apk",
            "diversion_channel_name" to "xiaomi_8478_64", "is_car_play" to "0",
            "battery" to "0.99", "network_speed" to "10156", "hybrid_version_code" to "100198030",
            "tz_name" to "Asia/Shanghai", "tz_offset" to "28800",
            "luna_register_time" to "1784311292", "package" to "com.luna.music",
            "charge" to "0", "luna_apk_type" to "normal_apk", "output_device_type" to "Phone",
            "volume" to "1.00", "brightness" to "0.08", "need_personal_recommend" to "1",
            "is_teen_mode" to "0", "sim_region" to "cn", "android_device_type" to "default",
            "iid" to "2204957404569386", "device_id" to "2204957404565290",
            "_rticket" to System.currentTimeMillis().toString(),
            "q" to keyword, "cursor" to cursor, "count" to "30", "aid" to "386088"
        )
        val androidUrl = "https://api.qishui.com/luna/search/$type?" +
            params.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val androidBody = NativeHttp.get(
            androidUrl,
            headers = mapOf("content-type" to "application/json; charset=UTF-8"),
            cookie = "",
            userAgent = SODA_ANDROID_UA
        )
        val root = NativeHttp.json.parseToJsonElement(androidBody).jsonObject
        val status = root["status_code"]?.jsonPrimitive?.intOrNull ?: 0
        if (status != 0) error("汽水 Android 搜索接口错误：$status（Web 回退原因：${webError.exceptionOrNull()?.message}）")
        return root
    }

    private fun searchEntities(root: JsonObject): List<JsonObject> =
        root.array("result_groups").flatMap { group ->
            group.jsonObject.array("data").mapNotNull { it.jsonObject.obj("entity") }
        }

    data class SodaSongPage(val songs: List<Song>, val nextCursor: String?, val hasMore: Boolean)
    data class SodaPlaylistPage(val playlists: List<Playlist>, val nextCursor: String?, val hasMore: Boolean)

    suspend fun searchSongsPage(keyword: String, cursor: String = "0"): SodaSongPage {
        val root = searchBody("track", keyword, "", cursor)
        val seen = mutableSetOf<String>()
        val songs = searchEntities(root).mapNotNull { entity ->
            val track = entity.obj("track") ?: return@mapNotNull null
            val song = trackToSong(track)
            if (song.id.isBlank() || !seen.add(song.id)) null else song
        }
        val next = root.str("next_cursor").ifBlank { root.str("nextCursor") }
        val more = root["has_more"]?.jsonPrimitive?.booleanOrNull
            ?: root["hasMore"]?.jsonPrimitive?.booleanOrNull ?: (next.isNotBlank() && next != cursor)
        return SodaSongPage(songs, next.takeIf { more && it.isNotBlank() && it != cursor }, more)
    }

    suspend fun searchPlaylistPage(keyword: String, cursor: String = "0"): SodaPlaylistPage {
        val root = searchBody("playlist", keyword, "", cursor)
        val playlists = searchEntities(root).mapNotNull { entity ->
            val item = entity.obj("playlist") ?: return@mapNotNull null
            val id = item.str("id")
            val name = item.str("title").ifBlank { item.str("public_title") }
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            val owner = item.obj("owner")
            val image = imageUrl(item.obj("url_cover"))
            Playlist(
                id = id, name = name, cover = image,
                trackCount = item.obj("resource_cnt")?.let { it["track_cnt"]?.jsonPrimitive?.intOrNull } ?: item["count_tracks"]?.jsonPrimitive?.intOrNull ?: 0,
                playCount = item["play_count"]?.jsonPrimitive?.longOrNull ?: 0L,
                creator = owner?.str("public_name").orEmpty().ifBlank { owner?.str("nickname").orEmpty() },
                description = item.str("desc"), source = "soda",
                link = "https://www.qishui.com/playlist/$id"
            )
        }
        val next = root.str("next_cursor").ifBlank { root.str("nextCursor") }
        val more = root["has_more"]?.jsonPrimitive?.booleanOrNull
            ?: root["hasMore"]?.jsonPrimitive?.booleanOrNull ?: (next.isNotBlank() && next != cursor)
        return SodaPlaylistPage(playlists, next.takeIf { more && it.isNotBlank() && it != cursor }, more)
    }

    override suspend fun searchSongs(cookie: String, keyword: String): List<Song> =
        searchSongsPage(keyword).songs

    override suspend fun searchPlaylists(cookie: String, keyword: String): List<Playlist> =
        searchPlaylistPage(keyword).playlists

    override suspend fun recommendedPlaylists(cookie: String): List<Playlist> {
        val settings = settingsStore.load()
        val signerUrl = settings.sodaSignerUrl.trim()
        val signerToken = settings.sodaSignerToken.trim()
        val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/136.0.0.0 Safari/537.36 SodaMusic/3.2.1 Electron/36.4.0"
        val probeUrl = "https://api.qishui.com/luna/pc/track_v2?aid=386088&app_name=luna_pc&device_platform=windows"
        val probe = signSodaRequest("POST", probeUrl, "", mapOf(
            "User-Agent" to ua, "Content-Type" to "application/json; charset=utf-8",
            "Accept" to "application/json", "x-luna-background-type" to "foreground",
            "x-luna-is-background-req" to "0", "x-luna-is-local-user" to "0"
        ), signerUrl, signerToken)
        require(probe.deviceId.isNotBlank()) { "汽水签名器未返回设备标识" }
        val params = linkedMapOf(
            "aid" to "386088", "app_name" to "luna_pc", "region" to "cn",
            "geo_region" to "cn", "os_region" to "cn", "sim_region" to "",
            "device_id" to probe.deviceId, "cdid" to "", "iid" to probe.deviceId,
            "version_name" to "3.3.0", "version_code" to "30030000",
            "channel" to "official", "build_mode" to "master", "network_carrier" to "",
            "ac" to "wifi", "tz_name" to "Asia/Shanghai", "resolution" to "",
            "device_platform" to "windows", "device_type" to "Windows",
            "os_version" to "Windows 11", "fp" to probe.deviceId
        )
        val requestUrl = "https://api.qishui.com/luna/me/playlist/recommend?" +
            params.toSortedMap().entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val headers = linkedMapOf(
            "User-Agent" to ua, "Accept" to "application/json",
            "x-luna-background-type" to "foreground", "x-luna-is-background-req" to "0",
            "x-luna-is-local-user" to "1"
        )
        if (cookie.isNotBlank()) headers["Cookie"] = cookie
        val signed = signSodaRequest("GET", requestUrl, "", headers, signerUrl, signerToken)
        headers.putAll(signed.headers)
        val response = NativeHttp.getResponse(signed.url, headers, cookie = cookie, userAgent = ua)
        val root = NativeHttp.json.parseToJsonElement(response.body).jsonObject
        val status = root["status_code"]?.jsonPrimitive?.intOrNull ?: 0
        if (status != 0) error("汽水推荐歌单接口错误：$status " + root.obj("status_info")?.str("status_msg").orEmpty())
        return (root["playlists"] as? JsonArray ?: root["items"] as? JsonArray ?: JsonArray(emptyList()))
            .mapNotNull { element ->
                val item = element.jsonObject
                val id = item.str("id")
                if (id.isBlank()) return@mapNotNull null
                val owner = item.obj("owner")
                Playlist(
                    id = id,
                    name = item.str("public_title").ifBlank { item.str("title").ifBlank { item.str("name") } },
                    cover = imageUrl(item.obj("url_cover")),
                    trackCount = item["count_tracks"]?.jsonPrimitive?.intOrNull ?: 0,
                    creator = owner?.str("nickname").orEmpty(),
                    description = item.str("desc"),
                    source = "soda",
                    link = "https://www.qishui.com/playlist/$id"
                )
            }
    }

    override suspend fun playlistSongs(cookie: String, id: String): List<Song> {
        require(id.isNotBlank()) { "汽水歌单 ID 为空" }
        // Match Android: use the PC app parameter set first, then the public web fallback.
        val settings = settingsStore.load()
        val deviceId = settings.sodaSignerDeviceId.ifBlank {
            val generated = (1000000000000000L..8999999999999999L).random().toString()
            settingsStore.save(settings.copy(sodaSignerDeviceId = generated))
            generated
        }
        val baseParams = linkedMapOf(
            "aid" to "386088", "app_name" to "luna_pc", "region" to "cn",
            "geo_region" to "cn", "os_region" to "cn", "sim_region" to "",
            "device_id" to deviceId, "cdid" to "", "iid" to deviceId,
            "version_name" to "3.3.0", "version_code" to "30030000",
            "channel" to "official", "build_mode" to "master", "network_carrier" to "",
            "ac" to "wifi", "tz_name" to "Asia/Shanghai", "resolution" to "",
            "device_platform" to "windows", "device_type" to "Windows",
            "os_version" to "Windows 11", "fp" to deviceId,
            "playlist_id" to id.trim()
        )
        val pcHeaders = mapOf(
            "x-luna-background-type" to "foreground",
            "x-luna-is-background-req" to "0",
            "x-luna-is-local-user" to "1"
        )
        val songs = mutableListOf<Song>()
        val seen = mutableSetOf<String>()
        var cursor = ""
        var webFallback = false
        for (page in 0 until 20) {
            val root = if (!webFallback) {
                val params = baseParams + mapOf("cursor" to cursor, "count" to "100")
                val url = "https://api.qishui.com/luna/pc/playlist/detail?" +
                    params.toSortedMap().entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
                try {
                    val response = NativeHttp.getResponse(url, pcHeaders, cookie = cookie, userAgent = "LunaPC/3.3.0(359450208)")
                    val parsed = NativeHttp.json.parseToJsonElement(response.body).jsonObject
                    val code = parsed["status_code"]?.jsonPrimitive?.intOrNull ?: 0
                    if (code != 0) error("汽水歌单接口错误：$code " + parsed.obj("status_info")?.str("status_msg").orEmpty())
                    parsed
                } catch (firstError: Exception) {
                    if (page > 0) throw firstError
                    webFallback = true
                    val fallbackParams = mapOf(
                        "playlist_id" to id.trim(), "cursor" to "0", "cnt" to "20",
                        "aid" to "386088", "device_platform" to "web", "channel" to "pc_web"
                    )
                    val fallbackUrl = "https://api.qishui.com/luna/pc/playlist/detail?" +
                        fallbackParams.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
                    try {
                        val response = NativeHttp.getResponse(fallbackUrl, cookie = "", userAgent = SODA_WEB_UA)
                        NativeHttp.json.parseToJsonElement(response.body).jsonObject
                    } catch (anonymousError: Exception) {
                        if (cookie.isBlank()) throw IllegalStateException(
                            "${firstError.message}；匿名回退失败：${anonymousError.message}", firstError
                        )
                        val response = NativeHttp.getResponse(fallbackUrl, cookie = cookie, userAgent = SODA_WEB_UA)
                        NativeHttp.json.parseToJsonElement(response.body).jsonObject
                    }
                }
            } else {
                val fallbackParams = mapOf(
                    "playlist_id" to id.trim(), "cursor" to cursor, "cnt" to "20",
                    "aid" to "386088", "device_platform" to "web", "channel" to "pc_web"
                )
                val fallbackUrl = "https://api.qishui.com/luna/pc/playlist/detail?" +
                    fallbackParams.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
                val response = NativeHttp.getResponse(fallbackUrl, cookie = "", userAgent = SODA_WEB_UA)
                NativeHttp.json.parseToJsonElement(response.body).jsonObject
            }
            val code = root["status_code"]?.jsonPrimitive?.intOrNull ?: 0
            if (code != 0) error("汽水歌单接口错误：$code " + root.obj("status_info")?.str("status_msg").orEmpty())
            val resources = root["media_resources"] as? JsonArray ?: JsonArray(emptyList())
            resources.forEach { element ->
                val item = element.jsonObject
                if (item.str("type") != "track") return@forEach
                val track = item.obj("entity")?.obj("track_wrapper")?.obj("track") ?: return@forEach
                val song = trackToSong(track)
                if (song.id.isNotBlank() && seen.add(song.id)) songs += song
            }
            val next = root.str("next_cursor").ifBlank { root.str("nextCursor") }
            val hasMore = root["has_more"]?.jsonPrimitive?.booleanOrNull
                ?: root["hasMore"]?.jsonPrimitive?.booleanOrNull ?: false
            if (resources.isEmpty() || next.isBlank() || next == cursor || !hasMore) break
            cursor = next
        }
        if (songs.isEmpty()) error("汽水歌单没有返回歌曲（歌单可能为空或当前接口不可用）")
        return songs
    }

    private fun trackToSong(track: JsonObject): Song {
        val id = track.str("id")
        val artists = track.array("artists").mapNotNull { it.jsonObject.str("name").takeIf(String::isNotBlank) }
        val album = track.obj("album")
        val bitRates = track.array("bit_rates")
        val best = bitRates.maxByOrNull { it.jsonObject["br"]?.jsonPrimitive?.intOrNull ?: 0 }?.jsonObject
        val duration = track["duration"]?.jsonPrimitive?.intOrNull ?: 0
        val size = best?.get("size")?.jsonPrimitive?.longOrNull ?: 0L
        val bitrate = if (duration > 0 && size > 0) (size * 8 / 1000 / duration).toInt() else 0
        val label = track.obj("label_info")
        return Song(
            id = id, name = track.str("name"), artist = artists.joinToString(" / "),
            album = album?.str("name").orEmpty(), albumId = album?.str("id").orEmpty(),
            duration = duration, size = size, bitrate = bitrate, source = "soda",
            cover = imageUrl(album?.obj("url_cover")),
            link = "https://www.qishui.com/track/$id",
            extra = mapOf("track_id" to id, "is_vip" to (label?.str("is_vip").orEmpty())),
            isVip = label?.get("is_vip")?.jsonPrimitive?.booleanOrNull ?: false
        )
    }

    private fun imageUrl(image: JsonObject?): String {
        if (image == null) return ""
        val urls = image.array("urls")
        val uri = image.str("uri")
        val prefix = image.str("template_prefix")
        if (uri.isNotBlank() && prefix.isNotBlank()) return "$SODA_IMAGE_BASE$uri~$prefix-resize:960:960.png"
        var cover = urls.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        if (uri.isNotBlank() && !cover.contains(uri)) cover += uri
        if (cover.isNotBlank() && !cover.contains("~")) cover += "~c5_375x375.jpg"
        return cover
    }

    private data class SignedSodaRequest(val url: String, val headers: Map<String, String>, val deviceId: String)

    private suspend fun signSodaRequest(
        method: String,
        requestUrl: String,
        body: String,
        headers: Map<String, String>,
        signerUrl: String,
        signerToken: String,
    ): SignedSodaRequest {
        val settings = settingsStore.load()
        if (settings.sodaUseLocalSigner) {
            val local = SodaLocalSigner.sign(method, requestUrl, body, headers, settings)
            return SignedSodaRequest(requestUrl, local.headers, local.deviceId)
        }

        // Match Android myMusic: SodaM's authorized public /sign instance is the default.
        // A custom URL never receives the built-in service token unless the user supplies one.
        val endpoint = signerUrl.trim().ifBlank { SODA_DEFAULT_SIGNER_URL }
        val token = signerToken.trim().ifBlank {
            if (signerUrl.isBlank()) SODA_DEFAULT_SIGNER_TOKEN else ""
        }
        val payload = buildJsonObject {
            put("url", requestUrl)
            put("method", method)
            put("body", body)
            put("ts_ms", System.currentTimeMillis())
            putJsonObject("headers") { headers.forEach { (key, value) -> put(key, value) } }
        }.toString()
        val authHeaders = buildMap {
            put("Content-Type", "application/json; charset=utf-8")
            put("Accept", "application/json")
            if (token.isNotBlank()) put("Authorization", "Bearer $token")
        }
        val raw = NativeHttp.postJson(endpoint, payload, headers = authHeaders, userAgent = SODA_WEB_UA).body
        val root = NativeHttp.json.parseToJsonElement(raw).jsonObject
        if (root["ok"]?.jsonPrimitive?.booleanOrNull == false) {
            error("汽水 SodaM 签名服务拒绝请求：" + root.str("error").ifBlank { root.str("code") })
        }
        val signedHeaders = linkedMapOf<String, String>()
        (root["headers"] as? JsonObject)?.forEach { (key, value) ->
            value.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank)?.let { signedHeaders[key] = it }
        }
        listOf("X-Helios", "x-helios", "X_Helios").forEach { alias ->
            root.str(alias).takeIf(String::isNotBlank)?.let { signedHeaders["x-helios"] = it }
        }
        listOf("X-Medusa", "x-medusa", "X_Medusa").forEach { alias ->
            root.str(alias).takeIf(String::isNotBlank)?.let { signedHeaders["x-medusa"] = it }
        }
        require(signedHeaders.keys.any { it.equals("x-helios", true) } &&
            signedHeaders.keys.any { it.equals("x-medusa", true) }) {
            "汽水 SodaM 签名服务未返回完整的 x-helios / x-medusa"
        }
        var signedUrl = requestUrl
        val additions = buildList {
            root.str("ms_token").takeIf(String::isNotBlank)?.let { add("msToken=${enc(it)}") }
            root.str("a_bogus").takeIf(String::isNotBlank)?.let { add("a_bogus=${enc(it)}") }
        }
        if (additions.isNotEmpty()) {
            signedUrl += (if (signedUrl.contains("?")) "&" else "?") + additions.joinToString("&")
        }
        val returnedDeviceId = root.str("device_id").ifBlank { signerDeviceId }
        if (returnedDeviceId.isNotBlank() && returnedDeviceId != signerDeviceId) {
            signerDeviceId = returnedDeviceId
            settingsStore.save(settings.copy(sodaSignerDeviceId = returnedDeviceId))
        }
        return SignedSodaRequest(signedUrl, signedHeaders, returnedDeviceId)
    }

    private suspend fun signedPcPlayerInfo(trackId: String, cookie: String): String {
        val settings = settingsStore.load()
        val signerUrl = settings.sodaSignerUrl.trim()
        val signerToken = settings.sodaSignerToken.trim()
        val baseHeaders = linkedMapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/136.0.0.0 Safari/537.36 SodaMusic/3.2.1 Electron/36.4.0",
            "Content-Type" to "application/json; charset=utf-8",
            "Accept" to "application/json",
            "x-luna-background-type" to "foreground",
            "x-luna-is-background-req" to "0",
            "x-luna-is-local-user" to "0",
        )
        val probeUrl = "https://api.qishui.com/luna/pc/track_v2?aid=386088&app_name=luna_pc&device_platform=windows"
        val probe = signSodaRequest("POST", probeUrl, "", baseHeaders, signerUrl, signerToken)
        val deviceId = probe.deviceId
        require(deviceId.isNotBlank()) { "签名器没有返回 device_id，无法对齐汽水设备指纹" }

        val params = linkedMapOf(
            "aid" to "386088", "app_name" to "luna_pc", "region" to "cn",
            "geo_region" to "cn", "os_region" to "cn", "sim_region" to "",
            "device_id" to deviceId, "cdid" to "", "iid" to deviceId,
            "version_name" to "3.3.0", "version_code" to "30030000",
            "channel" to "official", "build_mode" to "master", "network_carrier" to "",
            "ac" to "wifi", "tz_name" to "Asia/Shanghai", "resolution" to "",
            "device_platform" to "windows", "device_type" to "Windows",
            "os_version" to "Windows 11", "fp" to deviceId
        )
        val requestUrl = "https://api.qishui.com/luna/pc/track_v2?" +
            params.toSortedMap().entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val body = """{"track_id":${JsonPrimitive(trackId).toString()},"media_type":"track","queue_type":"favorite_track_playlist","scene_name":"library"}"""
        val headers = linkedMapOf(
            "User-Agent" to baseHeaders.getValue("User-Agent"),
            "Content-Type" to "application/json; charset=utf-8",
            "Accept" to "application/json",
            "X-SS-STUB" to MessageDigest.getInstance("MD5").digest(body.toByteArray()).joinToString("") { "%02X".format(it) },
            "x-luna-background-type" to "foreground",
            "x-luna-is-background-req" to "0",
            "x-luna-is-local-user" to "0",
            "Cookie" to cookie
        )
        val signed = signSodaRequest("POST", requestUrl, body, headers, signerUrl, signerToken)
        headers.putAll(signed.headers)
        val response = NativeHttp.postJson(signed.url, body, headers, cookie = cookie, userAgent = headers.getValue("User-Agent"))
        val root = NativeHttp.json.parseToJsonElement(response.body).jsonObject
        val status = root["status_code"]?.jsonPrimitive?.intOrNull ?: 0
        if (status != 0) error("汽水会员取流接口错误：$status " + root.obj("status_info")?.str("status_msg").orEmpty())
        val playerInfoUrl = root.obj("track_player")?.str("url_player_info").orEmpty()
        require(playerInfoUrl.isNotBlank()) { "汽水会员取流没有返回 player_info 地址" }
        return playerInfoUrl
    }

    private suspend fun playbackFromPlayerInfo(trackId: String, playerInfoUrl: String, cookie: String): String {
        val root = NativeHttp.json.parseToJsonElement(
            NativeHttp.get(playerInfoUrl, cookie = cookie, userAgent = SODA_ANDROID_UA)
        ).jsonObject
        val infos = root.obj("result")?.obj("data")?.array("play_info_list").orEmpty()
        require(infos.isNotEmpty()) { "汽水没有返回播放音质列表" }
        val candidates = infos.mapNotNull { element ->
            val info = element.jsonObject
            val stream = info.str("main_play_url").ifBlank { info.str("backup_play_url") }
            if (stream.startsWith("http")) info to stream else null
        }.sortedByDescending { (info, _) -> info["bitrate"]?.jsonPrimitive?.intOrNull ?: 0 }
        for ((info, stream) in candidates) {
            val auth = info.str("play_auth")
            if (auth.isBlank()) return stream
            return decryptToCache(
                trackId, stream, auth, info.str("format").ifBlank { "m4a" },
                info["bitrate"]?.jsonPrimitive?.intOrNull ?: 0, cookie
            )
        }
        error("汽水播放列表没有有效地址")
    }

    override suspend fun downloadUrl(cookie: String, song: Song, quality: AudioQuality): String {
        require(song.source == "soda") { "歌曲来源不是汽水音乐" }
        val trackId = song.extra["track_id"].orEmpty().ifBlank { song.id }
        try {
            val playerInfo = signedPcPlayerInfo(trackId, cookie)
            return playbackFromPlayerInfo(trackId, playerInfo, cookie)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Some tracks expose only the public SEO/preview route; continue with that fallback.
        }
        require(trackId.isNotBlank()) { "汽水歌曲缺少 track ID" }
        val url = "https://beta-luna.douyin.com/luna/h5/seo_track?track_id=${enc(trackId)}&device_platform=web"
        val root = NativeHttp.json.parseToJsonElement(NativeHttp.get(url, cookie = cookie, userAgent = SODA_WEB_UA)).jsonObject
        val status = root["status_code"]?.jsonPrimitive?.intOrNull ?: 0
        if (status != 0) error("汽水歌曲详情接口错误：$status")
        val player = root.obj("track_player")
        val playerInfoUrl = player?.str("url_player_info").orEmpty()
        if (playerInfoUrl.isNotBlank()) {
            val infoRoot = NativeHttp.json.parseToJsonElement(NativeHttp.get(playerInfoUrl, cookie = cookie, userAgent = SODA_WEB_UA)).jsonObject
            val infoList = infoRoot.obj("result")?.obj("data")?.array("play_info_list").orEmpty()
            val candidates = infoList.mapNotNull { element ->
                val info = element.jsonObject
                val stream = info.str("main_play_url").ifBlank { info.str("backup_play_url") }
                if (!stream.startsWith("http")) null else info to stream
            }.sortedByDescending { (info, _) -> info["bitrate"]?.jsonPrimitive?.intOrNull ?: 0 }
            for ((info, stream) in candidates) {
                val playAuth = info.str("play_auth")
                if (playAuth.isBlank()) return stream
                val format = info.str("format").ifBlank { "m4a" }
                val bitrate = info["bitrate"]?.jsonPrimitive?.intOrNull ?: 0
                return decryptToCache(trackId, stream, playAuth, format, bitrate, cookie)
            }
        }
        val track = root.obj("seo_track")?.obj("track")
        val direct = track?.obj("audio_info")?.array("play_info_list").orEmpty()
            .mapNotNull { element ->
                val info = element.jsonObject
                val stream = info.str("main_play_url").ifBlank { info.str("backup_play_url") }
                if (stream.startsWith("http") && info.str("play_auth").isBlank()) stream else null
            }.firstOrNull()
        if (direct != null) return direct

        val seoInfos = track?.obj("audio_info")?.array("play_info_list").orEmpty()
            .mapNotNull { element ->
                val info = element.jsonObject
                val stream = info.str("main_play_url").ifBlank { info.str("backup_play_url") }
                if (stream.startsWith("http")) info to stream else null
            }.sortedByDescending { (info, _) -> info["bitrate"]?.jsonPrimitive?.intOrNull ?: 0 }
        for ((info, stream) in seoInfos) {
            val playAuth = info.str("play_auth")
            if (playAuth.isBlank()) return stream
            return decryptToCache(
                trackId, stream, playAuth, info.str("format").ifBlank { "m4a" },
                info["bitrate"]?.jsonPrimitive?.intOrNull ?: 0, cookie
            )
        }
        throw IllegalStateException("汽水没有返回可用音频流")
    }

    private suspend fun decryptToCache(
        trackId: String,
        streamUrl: String,
        playAuth: String,
        format: String,
        bitrate: Int,
        cookie: String,
    ): String {
        val home = System.getProperty("user.home")
        val cacheDir = java.nio.file.Paths.get(home, ".mymusic", "cache", "soda")
        Files.createDirectories(cacheDir)
        val safeId = trackId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val extension = format.lowercase().let {
            when {
                it.contains("flac") -> "m4a"
                it.contains("mp4") || it.contains("m4a") || it.contains("aac") -> "m4a"
                else -> "m4a"
            }
        }
        val target = cacheDir.resolve("$safeId-$bitrate.$extension")
        if (Files.isRegularFile(target) && Files.size(target) > 4096L) return target.toUri().toString()
        val encryptedTemp = cacheDir.resolve("$safeId-$bitrate.enc.tmp")
        val decryptedTemp = cacheDir.resolve("$safeId-$bitrate.dec.tmp")
        try {
            val downloaded = NativeHttp.downloadToFile(
                streamUrl,
                encryptedTemp,
                headers = mapOf("Accept" to "*/*", "Referer" to "https://www.qishui.com/"),
                cookie = cookie,
                userAgent = SODA_WEB_UA
            )
            require(downloaded > 4096L) { "汽水音频下载失败：文件过短（$downloaded bytes）" }
            SodaDecrypt.decryptAudioFile(encryptedTemp, playAuth, decryptedTemp)
            require(Files.size(decryptedTemp) > 4096L) { "汽水音频解密结果异常（文件过短）" }
            try {
                Files.move(decryptedTemp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(decryptedTemp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(encryptedTemp)
            Files.deleteIfExists(decryptedTemp)
        }
        return target.toUri().toString()
    }
    suspend fun createQrLogin(): SodaQrCreated = qrLoginManager.create()
    suspend fun checkQrLogin(sessionId: String): SodaQrStatus = qrLoginManager.check(sessionId)
    fun cancelQrLogin(sessionId: String) = qrLoginManager.cancel(sessionId)

}
