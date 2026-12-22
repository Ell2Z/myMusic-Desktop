package com.github.mytv.music.data.native

import com.github.mytv.music.data.Playlist
import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.builtins.serializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.Function
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Desktop source-script runtime.
 *
 * A script exports an object:
 * {
 *   id: "example", name: "Example",
 *   searchSongs(keyword) { return [ {id,name,artist,source} ] },
 *   downloadUrl(song, quality) { return "https://..." }
 * }
 *
 * Scripts receive only the small api.request bridge. Rhino's safe standard scope
 * intentionally does not expose Java packages, reflection, filesystem or process APIs.
 */
class ScriptSourceManager(
    private val directory: File = File(System.getProperty("user.home"), ".mymusic/sources"),
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun scriptDirectory(): File = directory.also { it.mkdirs() }

    fun importScript(file: File): File {
        require(file.isFile && file.extension.equals("js", true)) { "请选择 .js 音源脚本" }
        require(file.length() <= 2L * 1024 * 1024) { "音源脚本不能超过 2 MB" }
        val text = file.readText(Charsets.UTF_8)
        validate(text)
        val id = readMetadata(text).first
        require(id.matches(Regex("[a-zA-Z0-9._-]{1,64}"))) { "音源 ID 只能包含字母、数字、点、下划线和连字符" }
        val target = File(scriptDirectory(), "$id.js")
        file.copyTo(target, overwrite = true)
        return target
    }

    fun saveScript(id: String, source: String): File {
        require(id.matches(Regex("[a-zA-Z0-9._-]{1,64}"))) { "无效的音源 ID" }
        validate(source)
        val (declaredId, _) = readMetadata(source)
        require(declaredId == id) { "脚本 ID 不允许在编辑时改变，请另存为新音源" }
        return File(scriptDirectory(), "$id.js").also { it.writeText(source, Charsets.UTF_8) }
    }

    fun readScript(id: String): String {
        require(id.matches(Regex("[a-zA-Z0-9._-]{1,64}")))
        return File(scriptDirectory(), "$id.js").takeIf { it.isFile }?.readText(Charsets.UTF_8)
            ?: throw IllegalArgumentException("找不到音源脚本：$id")
    }

    fun exportScript(id: String, destination: File): File {
        require(id.matches(Regex("[a-zA-Z0-9._-]{1,64}")))
        val source = File(scriptDirectory(), "$id.js")
        require(source.isFile) { "找不到音源脚本：$id" }
        destination.parentFile?.mkdirs()
        source.copyTo(destination, overwrite = true)
        return destination
    }

    fun removeScript(id: String): Boolean {
        require(id.matches(Regex("[a-zA-Z0-9._-]{1,64}")))
        return File(scriptDirectory(), "$id.js").delete()
    }

    fun listScripts(): List<File> =
        scriptDirectory().listFiles { file -> file.isFile && file.extension.equals("js", true) }
            ?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun loadProviders(): List<NativeProvider> = listScripts().mapNotNull { file ->
        runCatching { ScriptNativeProvider(file, json) }.getOrNull()
    }

    fun validate(source: String) {
        require(source.isNotBlank()) { "音源脚本为空" }
        require(source.length <= 2 * 1024 * 1024) { "音源脚本不能超过 2 MB" }
        readMetadata(source)
    }

    private fun readMetadata(source: String): Pair<String, String> {
        val runtime = RhinoScriptRuntime(json)
        val meta = runtime.evaluate(source, "metadata")
        val id = meta["id"]?.toString().orEmpty()
        val name = meta["name"]?.toString().orEmpty()
        require(id.isNotBlank() && name.isNotBlank()) { "脚本必须导出 id 和 name" }
        return id to name
    }
}

private class ScriptNativeProvider(
    private val file: File,
    private val json: Json,
) : NativeProvider {
    private val sourceText = file.readText(Charsets.UTF_8)
    private val runtime = RhinoScriptRuntime(json)
    private val metadata = runtime.evaluate(sourceText, "metadata")
    override val info = ProviderInfo(
        id = metadata["id"].toString(),
        name = metadata["name"].toString(),
        search = metadata["search"]?.toString() != "false",
        download = metadata["download"]?.toString() != "false",
        searchPlaylist = metadata["searchPlaylist"]?.toString() == "true",
        recommendedPlaylists = metadata["recommendedPlaylists"]?.toString() == "true",
        playlistSongs = metadata["playlistSongs"]?.toString() == "true",
        lyrics = metadata["lyrics"]?.toString() == "true",
    )

    override suspend fun searchSongs(cookie: String, keyword: String): List<Song> {
        val result = runtime.invoke(sourceText, "searchSongs", listOf(keyword, cookie))
        return json.decodeFromString(ListSerializer(Song.serializer()), result)
            .map { if (it.source.isBlank()) it.copy(source = info.id) else it }
    }

    override suspend fun downloadUrl(cookie: String, song: Song, quality: AudioQuality): String {
        val songJson = json.encodeToString(Song.serializer(), song)
        val result = runtime.invoke(sourceText, "downloadUrl", listOf(songJson, quality.id, cookie))
        return result.trim().takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("${info.name} 返回了空播放地址")
    }

    override suspend fun searchPlaylists(cookie: String, keyword: String): List<Playlist> {
        val result = runtime.invoke(sourceText, "searchPlaylists", listOf(keyword, cookie))
        return json.decodeFromString(ListSerializer(Playlist.serializer()), result)
            .map { if (it.source.isBlank()) it.copy(source = info.id) else it }
    }

    override suspend fun recommendedPlaylists(cookie: String): List<Playlist> {
        val result = runtime.invoke(sourceText, "recommendedPlaylists", listOf(cookie))
        return json.decodeFromString(ListSerializer(Playlist.serializer()), result)
            .map { if (it.source.isBlank()) it.copy(source = info.id) else it }
    }

    override suspend fun playlistSongs(cookie: String, id: String): List<Song> {
        val result = runtime.invoke(sourceText, "playlistSongs", listOf(id, cookie))
        return json.decodeFromString(ListSerializer(Song.serializer()), result)
            .map { if (it.source.isBlank()) it.copy(source = info.id) else it }
    }
}

private class RhinoScriptRuntime(private val json: Json) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    data class Metadata(val values: Map<String, String>)

    fun evaluate(source: String, mode: String): Map<String, String> {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initSafeStandardObjects()
            installApi(scope)
            context.evaluateString(scope, modulePrelude + source, "source.js", 1, null)
            val exported = ScriptableObject.getProperty(scope, "module") as Scriptable
            val value = ScriptableObject.getProperty(exported, "exports") as? Scriptable
                ?: error("脚本必须通过 module.exports 导出对象")
            return listOf("id", "name", "search", "download", "searchPlaylist", "recommendedPlaylists", "playlistSongs", "lyrics")
                .associateWith { key ->
                    val property = ScriptableObject.getProperty(value, key)
                    if (property == Scriptable.NOT_FOUND || property == null) "" else Context.toString(property)
                }
        } finally {
            Context.exit()
        }
    }

    fun invoke(source: String, method: String, args: List<String>): String {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initSafeStandardObjects()
            installApi(scope)
            context.evaluateString(scope, modulePrelude + source, "source.js", 1, null)
            val module = ScriptableObject.getProperty(scope, "module") as Scriptable
            val exported = ScriptableObject.getProperty(module, "exports") as Scriptable
            val function = ScriptableObject.getProperty(exported, method) as? Function
                ?: throw UnsupportedOperationException("音源脚本未实现 $method")
            val jsArgs = args.mapIndexed { index, value ->
                if (method == "downloadUrl" && index == 0) {
                    context.evaluateString(
                        scope,
                        "JSON.parse(" + json.encodeToString(String.serializer(), value) + ")",
                        "song.json",
                        1,
                        null,
                    )
                } else Context.javaToJS(value, scope)
            }.toTypedArray()
            val result = function.call(context, scope, exported, jsArgs)
            ScriptableObject.putProperty(scope, "resultValue", result)
            return if (result == null || result == org.mozilla.javascript.Undefined.instance) { if (method == "downloadUrl") "" else "[]" } else
                Context.toString(context.evaluateString(scope, "JSON.stringify(resultValue)", "serialize.js", 1, null))
        } finally {
            Context.exit()
        }
    }

    private fun installApi(scope: Scriptable) {
        val api = contextObject(scope)
        val request = object : BaseFunction() {
            override fun call(cx: Context, callScope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any {
                val method = args.getOrNull(0)?.toString()?.uppercase() ?: "GET"
                val url = args.getOrNull(1)?.toString() ?: error("api.request 缺少 URL")
                val headersJson = args.getOrNull(2)?.toString().orEmpty()
                val body = args.getOrNull(3)?.toString().orEmpty()
                val request = Request.Builder().url(url).apply {
                    runCatching { json.parseToJsonElement(headersJson).jsonObject }.getOrNull()?.forEach { (key, value) ->
                        header(key, value.toString().trim('"'))
                    }
                    when (method) {
                        "POST" -> post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        "PUT" -> put(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                        "DELETE" -> delete(body.takeIf { it.isNotEmpty() }?.toRequestBody())
                        else -> get()
                    }
                }.build()
                return client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}: ${response.message}")
                    response.body?.string().orEmpty()
                }
            }
        }
        ScriptableObject.putProperty(api, "request", request)
        ScriptableObject.putProperty(scope, "api", api)
    }

    private fun contextObject(scope: Scriptable): Scriptable =
        Context.getCurrentContext().newObject(scope)

    private val modulePrelude = """
        var module = { exports: {} };
        var exports = module.exports;
    """.trimIndent()
}
