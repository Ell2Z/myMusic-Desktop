package com.github.mytv.music.update

import com.github.mytv.music.data.native.NativeHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ReleaseUpdate(
    val version: String,
    val url: String,
    val notes: String,
)

object UpdateManager {
    const val CURRENT_VERSION = "0.1.2"
    private const val RELEASE_API = "https://api.github.com/repos/Ell2Z/myMusic-Desktop/releases/latest"

    suspend fun checkLatest(): ReleaseUpdate? {
        val raw = NativeHttp.get(
            RELEASE_API,
            headers = mapOf("Accept" to "application/vnd.github+json"),
            userAgent = "myMusic/$CURRENT_VERSION"
        )
        val root = Json.parseToJsonElement(raw).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.content.orEmpty().removePrefix("v")
        val url = root["html_url"]?.jsonPrimitive?.content.orEmpty()
        val notes = root["body"]?.jsonPrimitive?.content.orEmpty()
        if (tag.isBlank() || url.isBlank()) return null
        return if (compareVersions(tag, CURRENT_VERSION) > 0) ReleaseUpdate(tag, url, notes) else null
    }

    private fun compareVersions(left: String, right: String): Int {
        fun parts(value: String) = value.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(left)
        val b = parts(right)
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
            if (diff != 0) return diff
        }
        return 0
    }
}
