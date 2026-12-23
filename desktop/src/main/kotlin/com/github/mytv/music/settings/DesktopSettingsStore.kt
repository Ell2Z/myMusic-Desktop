package com.github.mytv.music.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

@Serializable
data class DesktopAppSettings(
    val sodaCookie: String = "",
    val sodaSignerUrl: String = "",
    val sodaSignerToken: String = "",
    val sodaClientDir: String = "",
    val sodaNodePath: String = "",
    val sodaUseLocalSigner: Boolean = false,
    val sodaSignerDeviceId: String = "",
    /** Built-in and script providers disabled by the user. Empty means all enabled. */
    val disabledProviderIds: List<String> = emptyList(),
)

class DesktopSettingsStore(
    private val file: Path = Paths.get(System.getProperty("user.home"), ".mymusic", "settings.json")
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    @Synchronized
    fun load(): DesktopAppSettings = runCatching {
        if (!Files.isRegularFile(file)) DesktopAppSettings()
        else json.decodeFromString<DesktopAppSettings>(Files.readString(file))
    }.getOrDefault(DesktopAppSettings())

    @Synchronized
    fun save(settings: DesktopAppSettings) {
        Files.createDirectories(file.parent)
        val temp = file.resolveSibling(file.fileName.toString() + ".tmp")
        Files.writeString(temp, json.encodeToString(settings))
        try {
            Files.move(
                temp, file,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
