package com.github.mytv.music.data.native

import com.github.mytv.music.data.AlbumSummary
import com.github.mytv.music.data.Playlist
import com.github.mytv.music.data.normalizePublishTime
import com.github.mytv.music.data.toAlbumSummary

/** Convert album-like Playlist records while accepting the varied metadata keys used by providers. */
internal fun Playlist.toLooseAlbumSummary(): AlbumSummary {
    val summary = toAlbumSummary()
    fun firstExtra(vararg keys: String): String =
        keys.firstNotNullOfOrNull { key -> extra[key]?.trim()?.takeIf { it.isNotEmpty() } }.orEmpty()
    return summary.copy(
        publishTime = summary.publishTime.ifBlank {
            normalizePublishTime(firstExtra("release_date", "publish_date"))
        },
        company = summary.company.ifBlank {
            firstExtra("record_label", "publish_company", "publish_corp")
        },
    )
}
