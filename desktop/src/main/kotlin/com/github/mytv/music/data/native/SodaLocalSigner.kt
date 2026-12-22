package com.github.mytv.music.data.native

import com.github.mytv.music.settings.DesktopAppSettings
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.random.Random

internal data class LocalSodaSignature(
    val deviceId: String,
    val headers: Map<String, String>,
)

internal object SodaLocalSigner {
    fun sign(
        method: String,
        url: String,
        body: String,
        headers: Map<String, String>,
        settings: DesktopAppSettings,
    ): LocalSodaSignature {
        val clientDir = resolveClientDir(settings.sodaClientDir)
            ?: error("未找到汽水音乐 Windows 客户端。可安装官方客户端，或在设置中指定客户端目录。")
        val bdms = resolveBdms(clientDir)
            ?: error("在汽水客户端目录中未找到 bdms.node（resources/app.asar.unpacked）。")
        val runtime = resolveRuntime(settings.sodaNodePath, clientDir)
            ?: error("未找到 Node.js，也未找到汽水客户端自带的 Electron 运行时。")
        val deviceId = loadOrCreateDeviceId()
        val bridge = SodaLocalSigner::class.java.getResourceAsStream("/soda/qishui-bridge.cjs")
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("汽水本地签名脚本资源缺失。")
        val payload = buildJsonObject {
            put("url", url)
            put("method", method)
            put("body", body)
            put("ts_ms", System.currentTimeMillis())
            putJsonObject("headers") { headers.forEach { (key, value) -> put(key, value) } }
        }.toString()

        val process = ProcessBuilder(runtime, "-e", bridge)
            .directory(clientDir.toFile())
            .apply {
                environment()["ELECTRON_RUN_AS_NODE"] = "1"
                environment()["QISHUI_BDMS_PATH"] = bdms.toString()
                environment()["QISHUI_DEVICE_ID"] = deviceId
            }
            .start()
        process.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload) }
        val stdout = CompletableFuture.supplyAsync { process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } }
        val stderr = CompletableFuture.supplyAsync { process.errorStream.bufferedReader(Charsets.UTF_8).use { it.readText() } }
        if (!process.waitFor(25, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            error("汽水本地签名超时（25 秒）。")
        }
        val output = stdout.get(3, TimeUnit.SECONDS).trim()
        val errorOutput = stderr.get(3, TimeUnit.SECONDS).trim()
        if (process.exitValue() != 0) {
            error("汽水本地签名失败：" + errorOutput.ifBlank { "退出码 ${process.exitValue()}" })
        }
        val root = Json.parseToJsonElement(output).jsonObject
        val signedHeaders = root["headers"]?.jsonObject?.mapNotNull { (key, value) ->
            value.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank)?.let { key to it }
        }?.toMap().orEmpty()
        require(signedHeaders.keys.any { it.equals("x-helios", true) } &&
            signedHeaders.keys.any { it.equals("x-medusa", true) }) {
            "汽水本地签名没有返回完整签名头。"
        }
        return LocalSodaSignature(deviceId, signedHeaders)
    }

    private fun resolveClientDir(explicit: String): Path? {
        val candidates = mutableListOf<Path>()
        if (explicit.isNotBlank()) candidates.add(Paths.get(explicit.trim()))
        val local = System.getenv("LOCALAPPDATA").orEmpty()
        if (local.isNotBlank()) {
            candidates.add(Paths.get(local, "Programs", "Soda Music"))
            candidates.add(Paths.get(local, "Programs", "汽水音乐"))
        }
        for (root in candidates.distinct()) {
            if (!Files.isDirectory(root)) continue
            if (hasBdms(root)) return root
            val versionDirs = runCatching {
                Files.list(root).use { stream ->
                    stream.filter { Files.isDirectory(it) }.sorted(Comparator.reverseOrder<Path>()).toList()
                }
            }.getOrDefault(emptyList())
            versionDirs.firstOrNull(::hasBdms)?.let { return it }
        }
        return null
    }

    private fun hasBdms(dir: Path): Boolean = resolveBdms(dir) != null

    private fun resolveBdms(dir: Path): Path? = listOf(
        dir.resolve("resources/app.asar.unpacked/bdms.node"),
        dir.resolve("resources/app.asar.unpacked/mssdk/bdms.node"),
    ).firstOrNull { Files.isRegularFile(it) }

    private fun resolveRuntime(nodePath: String, clientDir: Path): String? {
        if (nodePath.isNotBlank() && Files.isRegularFile(Paths.get(nodePath.trim()))) return nodePath.trim()
        // Prefer the bundled Electron runtime: its ABI matches the bundled bdms.node native module.
        listOf("SodaMusic.exe", "Soda Music.exe").map { clientDir.resolve(it) }
            .firstOrNull { Files.isRegularFile(it) }?.let { return it.toString() }
        val executable = if (System.getProperty("os.name").startsWith("Windows", true)) "node.exe" else "node"
        System.getenv("PATH").orEmpty().split(System.getProperty("path.separator")).forEach { folder ->
            val candidate = Paths.get(folder, executable)
            if (Files.isRegularFile(candidate)) return candidate.toString()
        }
        return null
    }

    private fun loadOrCreateDeviceId(): String {
        val file = Paths.get(System.getProperty("user.home"), ".mymusic", "soda-identity.json")
        runCatching {
            if (Files.isRegularFile(file)) {
                val existing = Json.parseToJsonElement(Files.readString(file)).jsonObject["device_id"]
                    ?.jsonPrimitive?.contentOrNull.orEmpty()
                if (existing.isNotBlank()) return existing
            }
        }
        val id = System.currentTimeMillis().toString() + Random.nextInt(100, 999).toString()
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, buildJsonObject { put("device_id", id) }.toString())
        }
        return id
    }
}
