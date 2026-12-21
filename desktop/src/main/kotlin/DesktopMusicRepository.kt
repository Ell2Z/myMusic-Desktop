import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import com.github.mytv.music.data.Playlist
import com.github.mytv.music.data.native.BilibiliProvider
import com.github.mytv.music.data.native.JamendoProvider
import com.github.mytv.music.data.native.FivesingSearchProvider
import com.github.mytv.music.data.native.KuwoSearchProvider
import com.github.mytv.music.data.native.NetEaseSearchProvider
import com.github.mytv.music.data.native.QQSearchProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class DesktopProviderSearchResult(val provider:ProviderInfo,val songs:List<Song>,val error:String?=null)
data class ResolvedDesktopPlayback(val song: Song, val url: String, val fallback: Boolean)

class DesktopMusicRepository {
 private val fivesingFallback = FivesingSearchProvider()
 private val providers=listOf(NetEaseSearchProvider(),QQSearchProvider(),KuwoSearchProvider(),fivesingFallback,JamendoProvider(),BilibiliProvider())
 suspend fun providers():List<ProviderInfo> = providers.map{it.info}
 suspend fun playUrl(song:Song):String {
  val provider=providers.firstOrNull{it.info.id==song.source}?:error("找不到歌曲所属音源："+song.source)
  return provider.downloadUrl(cookie="",song=song,quality=com.github.mytv.music.data.native.AudioQuality.Auto)
 }

 suspend fun resolvePlayableSong(
  song: Song,
  candidates: List<Song>,
  excludedSources: Set<String> = emptySet()
 ): ResolvedDesktopPlayback = withContext(Dispatchers.IO) {
  val titleKey = normalize(song.name)
  val artistKey = normalize(song.artist)
  val matching = candidates.asSequence()
   .filter { it.source != song.source && it.source !in excludedSources && normalize(it.name) == titleKey && titleKey.isNotBlank() }
   .filter { candidate ->
    val otherArtist = normalize(candidate.artist)
    artistKey.isBlank() || otherArtist.isBlank() || artistKey == otherArtist || artistKey.contains(otherArtist) || otherArtist.contains(artistKey)
   }
   .distinctBy { it.source + ":" + it.id }
   .toList()
  val attempts = (if (song.source in excludedSources) emptyList() else listOf(song)) + matching
  val errors = mutableListOf<String>()
  for ((index, candidate) in attempts.withIndex()) {
   try {
    val provider = providers.firstOrNull { it.info.id == candidate.source } ?: error("找不到歌曲所属音源：" + candidate.source)
    val url = provider.downloadUrl(cookie = "", song = candidate, quality = com.github.mytv.music.data.native.AudioQuality.Auto)
    if (url.isBlank()) error("音源返回了空播放地址")
    return@withContext ResolvedDesktopPlayback(candidate, url, index > 0)
   } catch (cancelled: CancellationException) {
    throw cancelled
   } catch (error: Exception) {
    errors += candidate.source + ": " + (error.message ?: error.javaClass.simpleName)
   }
  }
  // 只有其他候选全部失败后才查询 5sing，避免常规播放增加额外网络请求。
  if ("fivesing" !in excludedSources && song.source != "fivesing") {
   try {
    val fallbackMatches = fivesingFallback.searchSongs(cookie = "", keyword = song.name)
    val fallbackSong = fallbackMatches.asSequence()
     .filter { normalize(it.name) == titleKey && titleKey.isNotBlank() }
     .filter { candidate ->
      val otherArtist = normalize(candidate.artist)
      artistKey.isBlank() || otherArtist.isBlank() || artistKey == otherArtist || artistKey.contains(otherArtist) || otherArtist.contains(artistKey)
     }
     .firstOrNull()
    if (fallbackSong != null) {
     val url = fivesingFallback.downloadUrl(cookie = "", song = fallbackSong, quality = com.github.mytv.music.data.native.AudioQuality.Auto)
     if (url.isNotBlank()) return@withContext ResolvedDesktopPlayback(fallbackSong, url, true)
    } else {
     errors += "fivesing: 未找到匹配歌曲"
    }
   } catch (cancelled: CancellationException) {
    throw cancelled
   } catch (error: Exception) {
    errors += "fivesing: " + (error.message ?: error.javaClass.simpleName)
   }
  }
  throw IllegalStateException("所有匹配音源均无法取得播放地址：" + errors.joinToString("；"))
 }

 private fun normalize(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

 data class DesktopProviderPlaylists(val provider: ProviderInfo, val playlists: List<Playlist>, val error: String? = null)
 data class DesktopPlaylistSongs(val playlist: Playlist, val songs: List<Song>)

 suspend fun recommendedPlaylists(): List<DesktopProviderPlaylists> = coroutineScope {
  providers.filter { it.info.recommendedPlaylists }.map { provider -> async(Dispatchers.IO) {
   try { withTimeout(25_000) { DesktopProviderPlaylists(provider.info, provider.recommendedPlaylists(cookie = "")) } }
   catch (cancelled: CancellationException) { throw cancelled }
   catch (error: Exception) { DesktopProviderPlaylists(provider.info, emptyList(), error.message ?: error.javaClass.simpleName) }
  } }.awaitAll()
 }

 suspend fun playlistSongs(playlist: Playlist): List<Song> = withContext(Dispatchers.IO) {
  val provider = providers.firstOrNull { it.info.id == playlist.source }
   ?: error("找不到歌单所属音源：" + playlist.source)
  provider.playlistSongs(cookie = "", id = playlist.id)
 }

 suspend fun search(keyword:String):List<DesktopProviderSearchResult> = coroutineScope {
  require(keyword.isNotBlank()){"搜索内容不能为空"}
  providers.filter{it.info.search}.map{provider->async(Dispatchers.IO){
   try { withTimeout(12_000){DesktopProviderSearchResult(provider.info,provider.searchSongs(cookie="",keyword=keyword.trim()))} }
   catch(cancelled:CancellationException){throw cancelled}
   catch(error:Exception){DesktopProviderSearchResult(provider.info,emptyList(),error.message?:error.javaClass.simpleName)}
  }}.awaitAll()
 }
}