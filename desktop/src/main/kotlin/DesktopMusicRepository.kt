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
import kotlinx.coroutines.withTimeout
data class DesktopProviderSearchResult(val provider:ProviderInfo,val songs:List<Song>,val error:String?=null)
class DesktopMusicRepository {
 private val providers=listOf(NetEaseSearchProvider(),QQSearchProvider(),KuwoSearchProvider(),FivesingSearchProvider(),JamendoProvider())
 suspend fun providers():List<ProviderInfo> = providers.map{it.info}
 suspend fun playUrl(song:Song):String {
  val provider=providers.firstOrNull{it.info.id==song.source}?:error("找不到歌曲所属音源："+song.source)
  return provider.downloadUrl(cookie="",song=song,quality=com.github.mytv.music.data.native.AudioQuality.Auto)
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