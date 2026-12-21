import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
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
 private val providers=listOf(NetEaseSearchProvider(),QQSearchProvider(),KuwoSearchProvider(),FivesingSearchProvider(),JamendoProvider())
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
  throw IllegalStateException("所有匹配音源均无法取得播放地址：" + errors.joinToString("；"))
 }

 private fun normalize(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

 suspend fun search(keyword:String):List<DesktopProviderSearchResult> = coroutineScope {
  require(keyword.isNotBlank()){"搜索内容不能为空"}
  providers.filter{it.info.search}.map{provider->async(Dispatchers.IO){
   try { withTimeout(12_000){DesktopProviderSearchResult(provider.info,provider.searchSongs(cookie="",keyword=keyword.trim()))} }
   catch(cancelled:CancellationException){throw cancelled}
   catch(error:Exception){DesktopProviderSearchResult(provider.info,emptyList(),error.message?:error.javaClass.simpleName)}
  }}.awaitAll()
 }
}