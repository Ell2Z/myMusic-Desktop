import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import com.github.mytv.music.data.Playlist
import com.github.mytv.music.data.native.BilibiliProvider
import com.github.mytv.music.data.native.FivesingSearchProvider
import com.github.mytv.music.data.native.KuwoSearchProvider
import com.github.mytv.music.data.native.KugouSearchProvider
import com.github.mytv.music.data.native.MiguSearchProvider
import com.github.mytv.music.data.native.NetEaseSearchProvider
import com.github.mytv.music.data.native.QQSearchProvider
import com.github.mytv.music.data.native.ScriptSourceManager
import com.github.mytv.music.data.native.SodaSearchProvider
import com.github.mytv.music.settings.DesktopSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class DesktopProviderSearchResult(val provider:ProviderInfo,val songs:List<Song>,val error:String?=null)
data class DesktopProviderPlaylistSearchResult(val provider: ProviderInfo, val playlists: List<Playlist>, val error: String? = null)
data class ResolvedDesktopPlayback(val song: Song, val url: String, val fallback: Boolean)

class DesktopMusicRepository {
 private val settingsStore = DesktopSettingsStore()
 private fun cookieFor(source: String): String = if (source == "soda") settingsStore.load().sodaCookie else ""
 private val fivesingFallback = FivesingSearchProvider()
 private val scriptSources = ScriptSourceManager()
 private var allProviders: List<com.github.mytv.music.data.native.NativeProvider> = emptyList()
 private var providers: List<com.github.mytv.music.data.native.NativeProvider> = emptyList()
 init { reloadScriptProviders() }
 @Synchronized
 fun reloadScriptProviders() {
  allProviders = listOf(NetEaseSearchProvider(), QQSearchProvider(), KuwoSearchProvider(), KugouSearchProvider(), MiguSearchProvider(), SodaSearchProvider(settingsStore), fivesingFallback, BilibiliProvider()) + scriptSources.loadProviders()
  val disabled = settingsStore.load().disabledProviderIds.toSet()
  providers = allProviders.filter { it.info.id !in disabled }
 }
 suspend fun providers():List<ProviderInfo> = providers.map{it.info}
 suspend fun allProviders():List<ProviderInfo> = allProviders.map{it.info}
 fun setProviderEnabled(id: String, enabled: Boolean) {
  require(allProviders.any { it.info.id == id }) { "找不到音源：$id" }
  val current = settingsStore.load()
  val disabled = current.disabledProviderIds.toMutableSet()
  if (enabled) disabled.remove(id) else disabled.add(id)
  settingsStore.save(current.copy(disabledProviderIds = disabled.toList().sorted()))
  reloadScriptProviders()
 }
 suspend fun playUrl(song:Song):String {
  val provider=providers.firstOrNull{it.info.id==song.source}?:error("找不到歌曲所属音源："+song.source)
  return provider.downloadUrl(cookie=cookieFor(provider.info.id),song=song,quality=com.github.mytv.music.data.native.AudioQuality.Auto)
 }

 suspend fun resolvePlayableSong(
  song: Song,
  candidates: List<Song>,
  excludedSources: Set<String> = emptySet()
 ): ResolvedDesktopPlayback = withContext(Dispatchers.IO) {
  val titleKey = normalize(song.name)
  val artistKey = normalize(song.artist)
  require(titleKey.isNotBlank()) { "歌曲标题为空，无法搜索替代音源" }
  fun matches(candidate: Song): Boolean {
   if (normalize(candidate.name) != titleKey) return false
   val otherArtist = normalize(candidate.artist)
   return artistKey.isBlank() || otherArtist.isBlank() || artistKey == otherArtist ||
    artistKey.contains(otherArtist) || otherArtist.contains(artistKey)
  }
  val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
  val tried = linkedSetOf<String>()
  val localMatches = candidates.asSequence()
   .filter { it.source !in excludedSources && it.key != song.key && matches(it) }
   .distinctBy { it.key }.toList()
  val attempts = (if (song.source !in excludedSources) listOf(song) else emptyList()) + localMatches
  for ((index, candidate) in attempts.withIndex()) {
   if (!tried.add(candidate.key)) continue
   try {
    val provider = providers.firstOrNull { it.info.id == candidate.source } ?: error("找不到音源：" + candidate.source)
    val url = provider.downloadUrl(cookie = cookieFor(candidate.source), song = candidate, quality = com.github.mytv.music.data.native.AudioQuality.Auto)
    if (url.isNotBlank()) return@withContext ResolvedDesktopPlayback(candidate, url, candidate.key != song.key)
    error("音源返回空播放地址")
   } catch (cancelled: CancellationException) { throw cancelled }
   catch (error: Exception) { errors += candidate.source + ": " + (error.message ?: error.javaClass.simpleName) }
  }

  // 歌单通常只包含单一音源；原曲无法播放时，跨所有可搜索音源检索同名、同歌手版本。
  val searched = coroutineScope {
   providers.filter { it.info.search && it.info.id !in excludedSources }
    .map { provider -> async(Dispatchers.IO) {
     try { withTimeout(12_000) { provider.searchSongs(cookie = cookieFor(provider.info.id), keyword = song.name).filter(::matches) } }
     catch (cancelled: CancellationException) { throw cancelled }
     catch (error: Exception) { errors += provider.info.id + " 搜索失败：" + (error.message ?: error.javaClass.simpleName); emptyList() }
    } }.awaitAll().flatten()
  }
  for (candidate in searched.distinctBy { it.key }) {
   if (!tried.add(candidate.key)) continue
   try {
    val provider = providers.firstOrNull { it.info.id == candidate.source } ?: continue
    val url = provider.downloadUrl(cookie = cookieFor(candidate.source), song = candidate, quality = com.github.mytv.music.data.native.AudioQuality.Auto)
    if (url.isNotBlank()) return@withContext ResolvedDesktopPlayback(candidate, url, true)
    errors += candidate.source + ": 返回空播放地址"
   } catch (cancelled: CancellationException) { throw cancelled }
   catch (error: Exception) { errors += candidate.source + ": " + (error.message ?: error.javaClass.simpleName) }
  }

  // 5sing 保留为最终兜底源。
  if ("fivesing" !in excludedSources && song.source != "fivesing") {
   try {
    val fivesingMatches = fivesingFallback.searchSongs(cookie = "", keyword = song.name).filter(::matches)
    for (candidate in fivesingMatches) {
     try {
      val url = fivesingFallback.downloadUrl(cookie = "", song = candidate, quality = com.github.mytv.music.data.native.AudioQuality.Auto)
      if (url.isNotBlank()) return@withContext ResolvedDesktopPlayback(candidate, url, true)
     } catch (error: Exception) { errors += "fivesing: " + (error.message ?: error.javaClass.simpleName) }
    }
    if (fivesingMatches.isEmpty()) errors += "fivesing: 未找到匹配歌曲"
   } catch (cancelled: CancellationException) { throw cancelled }
   catch (error: Exception) { errors += "fivesing: " + (error.message ?: error.javaClass.simpleName) }
  }
  throw IllegalStateException("原曲及跨音源替代均无法播放：" + errors.joinToString("；"))
 }

 private fun normalize(value: String): String = value.lowercase().filter { it.isLetterOrDigit() }

 data class DesktopProviderPlaylists(val provider: ProviderInfo, val playlists: List<Playlist>, val error: String? = null)
 data class DesktopPlaylistSongs(val playlist: Playlist, val songs: List<Song>)

 suspend fun recommendedPlaylists(): List<DesktopProviderPlaylists> = coroutineScope {
  providers.filter { it.info.recommendedPlaylists }.map { provider -> async(Dispatchers.IO) {
   try { withTimeout(25_000) { DesktopProviderPlaylists(provider.info, provider.recommendedPlaylists(cookie = cookieFor(provider.info.id))) } }
   catch (cancelled: CancellationException) { throw cancelled }
   catch (error: Exception) { DesktopProviderPlaylists(provider.info, emptyList(), error.message ?: error.javaClass.simpleName) }
  } }.awaitAll()
 }

 suspend fun playlistSongs(playlist: Playlist): List<Song> = withContext(Dispatchers.IO) {
  val provider = providers.firstOrNull { it.info.id == playlist.source }
   ?: error("找不到歌单所属音源：" + playlist.source)
  provider.playlistSongs(cookie = cookieFor(provider.info.id), id = playlist.id)
 }

 suspend fun searchPlaylists(keyword: String): List<DesktopProviderPlaylistSearchResult> = coroutineScope {
  require(keyword.isNotBlank()) { "搜索内容不能为空" }
  providers.filter { it.info.searchPlaylist }.map { provider -> async(Dispatchers.IO) {
   try {
    withTimeout(15_000) {
     DesktopProviderPlaylistSearchResult(provider.info, provider.searchPlaylists(cookie = cookieFor(provider.info.id), keyword = keyword.trim()))
    }
   } catch (cancelled: CancellationException) { throw cancelled }
   catch (error: Exception) {
    DesktopProviderPlaylistSearchResult(provider.info, emptyList(), error.message ?: error.javaClass.simpleName)
   }
  } }.awaitAll()
 }

 suspend fun sodaSearchSongsPage(keyword: String, cursor: String = "0"): SodaSearchProvider.SodaSongPage =
  (providers.firstOrNull { it.info.id == "soda" } as? SodaSearchProvider
   ?: error("汽水音源未启用")).searchSongsPage(keyword, cursor)

 suspend fun sodaSearchPlaylistPage(keyword: String, cursor: String = "0"): SodaSearchProvider.SodaPlaylistPage =
  (providers.firstOrNull { it.info.id == "soda" } as? SodaSearchProvider
   ?: error("汽水音源未启用")).searchPlaylistPage(keyword, cursor)

 suspend fun search(keyword:String):List<DesktopProviderSearchResult> = coroutineScope {
  require(keyword.isNotBlank()){"搜索内容不能为空"}
  providers.filter{it.info.search}.map{provider->async(Dispatchers.IO){
   try { withTimeout(12_000){DesktopProviderSearchResult(provider.info,provider.searchSongs(cookie=cookieFor(provider.info.id),keyword=keyword.trim()))} }
   catch(cancelled:CancellationException){throw cancelled}
   catch(error:Exception){DesktopProviderSearchResult(provider.info,emptyList(),error.message?:error.javaClass.simpleName)}
  }}.awaitAll()
 }
 suspend fun createSodaQrLogin() = (providers.firstOrNull { it.info.id == "soda" } as? SodaSearchProvider
  ?: error("汽水音源未启用")).createQrLogin()
 suspend fun checkSodaQrLogin(sessionId: String) = (providers.firstOrNull { it.info.id == "soda" } as? SodaSearchProvider
  ?: error("汽水音源未启用")).checkQrLogin(sessionId)
 fun cancelSodaQrLogin(sessionId: String) { (providers.firstOrNull { it.info.id == "soda" } as? SodaSearchProvider)?.cancelQrLogin(sessionId) }

}