import com.github.mytv.music.data.ProviderInfo
import com.github.mytv.music.data.Song
import com.github.mytv.music.data.native.JamendoProvider
import com.github.mytv.music.data.native.NetEaseSearchProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class DesktopProviderSearchResult(
    val provider: ProviderInfo,
    val songs: List<Song>,
    val error: String? = null
)

/**
 * Desktop business facade. Provider implementations are shared with the Android app;
 * platform-specific playback and persistence are intentionally kept outside this layer.
 */
class DesktopMusicRepository {
    private val providers = listOf(
        NetEaseSearchProvider(),
        JamendoProvider(),
    )

    suspend fun providers(): List<ProviderInfo> = providers.map { it.info }

    suspend fun search(keyword: String): List<DesktopProviderSearchResult> = coroutineScope {
        require(keyword.isNotBlank()) { "搜索内容不能为空" }
        providers.filter { it.info.search }.map { provider ->
            async(Dispatchers.IO) {
                try {
                    DesktopProviderSearchResult(
                        provider = provider.info,
                        songs = provider.searchSongs(cookie = "", keyword = keyword.trim())
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    DesktopProviderSearchResult(
                        provider = provider.info,
                        songs = emptyList(),
                        error = error.message ?: error.javaClass.simpleName
                    )
                }
            }
        }.awaitAll()
    }
}
