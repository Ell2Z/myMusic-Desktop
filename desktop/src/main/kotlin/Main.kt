import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image as SkiaImage
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay


private val coverHttpClient = OkHttpClient.Builder().callTimeout(java.time.Duration.ofSeconds(8)).build()
private val coverCache = ConcurrentHashMap<String, ImageBitmap>()

@Composable
private fun RemoteCover(url: String, modifier: Modifier = Modifier) {
    var bitmap by remember(url) { mutableStateOf(coverCache[url]) }
    LaunchedEffect(url) {
        if (url.isNotBlank() && bitmap == null) {
            bitmap = withContext(Dispatchers.IO) {
                try {
                    coverCache[url] ?: coverHttpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                        if (!response.isSuccessful) null else response.body?.bytes()?.let { SkiaImage.makeFromEncoded(it).toComposeImageBitmap() }
                    }?.also { coverCache[url] = it }
                } catch (_: Exception) { null }
            }
        }
    }
    if (bitmap != null) {
        Image(bitmap = bitmap!!, contentDescription = "专辑封面", modifier = modifier.clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
    } else {
        Box(modifier = modifier.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Color(0xFF7A1F35), Color(0xFF27202B), Color(0xFF161A24)))), contentAlignment = Alignment.Center) {
            Text("♫", style = MaterialTheme.typography.headlineLarge, color = Color(0xFFFFB7C3))
        }
    }
}

@Composable
private fun MusicHome() {
    var activeTab by remember { mutableStateOf("discover") }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<DesktopProviderSearchResult>>(emptyList()) }
    var recommendedGroups by remember { mutableStateOf<List<DesktopMusicRepository.DesktopProviderPlaylists>>(emptyList()) }
    var loadingRecommendations by remember { mutableStateOf(false) }
    var selectedPlaylist by remember { mutableStateOf<com.github.mytv.music.data.Playlist?>(null) }
    var playlistTracks by remember { mutableStateOf<List<com.github.mytv.music.data.Song>>(emptyList()) }
    var loadingPlaylist by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("输入歌曲、歌手或专辑名称开始搜索。") }
    val repository = remember { DesktopMusicRepository() }
    val scope = rememberCoroutineScope()
    val audioPlayer = remember { DesktopAudioPlayer() }
    var currentSong by remember { mutableStateOf<com.github.mytv.music.data.Song?>(null) }
    var queueSongs by remember { mutableStateOf<List<com.github.mytv.music.data.Song>>(emptyList()) }
    var queueIndex by remember { mutableIntStateOf(-1) }
    var activePlaybackSongs by remember { mutableStateOf<List<com.github.mytv.music.data.Song>>(emptyList()) }
    var activePlaybackIndex by remember { mutableIntStateOf(-1) }
    var activePlaybackIsQueue by remember { mutableStateOf(false) }
    var playback by remember { mutableStateOf(DesktopAudioPlayer.Snapshot(false, 0, 0, null)) }
    var seekPosition by remember { mutableFloatStateOf(0f) }
    var shuffleEnabled by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableStateOf("列表循环") }
    var playbackRequestId by remember { mutableIntStateOf(0) }
    DisposableEffect(audioPlayer) { onDispose { audioPlayer.close() } }
    fun enqueueSongs(songs: List<com.github.mytv.music.data.Song>) {
        queueSongs = queueSongs + songs
        if (activePlaybackIsQueue) activePlaybackSongs = queueSongs
        status = if (songs.size == 1) "已加入播放队列：" + songs.first().title else "已将 " + songs.size + " 首歌曲加入播放队列。"
    }
    suspend fun loadRecommendations() {
        loadingRecommendations = true
        try { recommendedGroups = repository.recommendedPlaylists() }
        finally { loadingRecommendations = false }
    }
    LaunchedEffect(repository) { loadRecommendations() }
    LaunchedEffect(audioPlayer) { while (true) { playback = audioPlayer.snapshot(); if (playback.durationMs > 0) seekPosition = playback.positionMs.toFloat(); delay(500) } }
    fun stopPlayback() {
        playbackRequestId++
        audioPlayer.stop()
        currentSong = null
        activePlaybackSongs = emptyList()
        activePlaybackIndex = -1
        activePlaybackIsQueue = false
        queueIndex = -1
        status = "播放已停止"
    }
    suspend fun playSequenceSong(index: Int, songs: List<com.github.mytv.music.data.Song>, queuePlayback: Boolean, resolveCandidates: List<com.github.mytv.music.data.Song> = songs) {
        if (index !in songs.indices) { status = "播放队列已结束"; return }
        playbackRequestId++
        val requestId = playbackRequestId
        audioPlayer.stop()
        val requestedSong = songs[index]
        activePlaybackSongs = songs; activePlaybackIndex = index; activePlaybackIsQueue = queuePlayback
        if (queuePlayback) queueSongs = songs
        queueIndex = if (queuePlayback) index else -1
        currentSong = requestedSong
        try {
            status = "正在解析播放地址：" + requestedSong.title
            val resolved = repository.resolvePlayableSong(requestedSong, resolveCandidates)
            if (requestId != playbackRequestId) return
            currentSong = resolved.song
            val attemptedSources = mutableSetOf(requestedSong.source, resolved.song.source)
            fun attachPlayback(url: String, playingSong: com.github.mytv.music.data.Song) {
                audioPlayer.play(url,
                    onError = { playbackError -> scope.launch {
                        if (requestId != playbackRequestId) return@launch
                        status = "播放失败，正在尝试其他音源：" + playbackError
                        try {
                            val fallback = repository.resolvePlayableSong(playingSong, resolveCandidates, attemptedSources.toSet())
                            if (requestId != playbackRequestId) return@launch
                            attemptedSources += fallback.song.source; currentSong = fallback.song
                            status = "已切换至 " + fallback.song.source + "，正在启动播放"
                            attachPlayback(fallback.url, fallback.song)
                        } catch (fallbackError: Exception) {
                            status = "播放失败，已尝试可用匹配音源：" + (fallbackError.message ?: fallbackError.javaClass.simpleName)
                        }
                    } },
                    onEnded = { scope.launch {
                        if (requestId != playbackRequestId) return@launch
                        val nextSongs = activePlaybackSongs
                        val currentIndex = activePlaybackIndex
                        val nextIndex = when {
                            nextSongs.isEmpty() -> -1
                            repeatMode == "单曲循环" -> currentIndex
                            shuffleEnabled && nextSongs.size > 1 -> (nextSongs.indices.filter { it != currentIndex }).random()
                            currentIndex + 1 < nextSongs.size -> currentIndex + 1
                            repeatMode == "列表循环" -> 0
                            else -> -1
                        }
                        if (nextIndex >= 0) playSequenceSong(nextIndex, nextSongs, activePlaybackIsQueue, nextSongs)
                        else { currentSong = null; status = "播放结束" }
                    } }
                )
            }
            attachPlayback(resolved.url, resolved.song)
            status = if (resolved.fallback) "原音源不可用，已切换至 " + resolved.song.source + "：" + resolved.song.title else "正在播放：" + resolved.song.title
        } catch (error: Exception) { if (requestId == playbackRequestId) status = "无法播放：" + (error.message ?: error.javaClass.simpleName) }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFF375F), onPrimary = Color.White, secondary = Color(0xFFFF8A9D), background = Color(0xFF090A0D), surface = Color(0xFF14161B), surfaceVariant = Color(0xFF1D2027), onSurface = Color(0xFFF5F5F7), onSurfaceVariant = Color(0xFFA6A8B1))) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Card(
                    modifier = Modifier.width(224.dp).fillMaxHeight(),
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111318))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Text("myMusic", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFFF375F))
                        Text("YOUR MUSIC, YOUR WAY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = { activeTab = "discover"; selectedPlaylist = null; playlistTracks = emptyList() }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = if (activeTab == "discover") Color(0xFFB7A4FF) else Color(0xFF20232A), contentColor = if (activeTab == "discover") Color.White else Color(0xFFF1F1F4))) { Text("⌂    发现音乐") }
                        if (selectedPlaylist != null) Button(onClick = { activeTab = "playlist" }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = if (activeTab == "playlist") Color(0xFFB7A4FF) else Color(0xFF252833), contentColor = if (activeTab == "playlist") Color(0xFF21163D) else Color(0xFFE5E3ED))) { Text("♫    当前歌单") }
                        Button(onClick = { activeTab = "search" }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = if (activeTab == "search") Color(0xFFB7A4FF) else Color(0xFF252833), contentColor = if (activeTab == "search") Color(0xFF21163D) else Color(0xFFE5E3ED))) { Text("⌕    搜索音乐") }
                        Button(onClick = { activeTab = "queue" }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = if (activeTab == "queue") Color(0xFFB7A4FF) else Color(0xFF252833), contentColor = if (activeTab == "queue") Color(0xFF21163D) else Color(0xFFE5E3ED))) { Text("≡    播放队列  ·  ${queueSongs.size}") }
                        Spacer(Modifier.weight(1f))
                        Text("WINDOWS DESKTOP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Text(when (activeTab) { "discover" -> "为你发现"; "search" -> "搜索音乐"; "playlist" -> "歌单详情"; else -> "接下来播放" }, style = MaterialTheme.typography.headlineLarge, color = Color(0xFFFFFFFF))
                    if (activeTab != "playlist") Text("网易云、QQ、酷我、Jamendo 与 Bilibili 多音源聚合；5sing 仅在播放失败时自动兜底。", style = MaterialTheme.typography.bodyLarge)

                    if (activeTab == "discover") {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF191B23))) {
                        Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("推荐歌单", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                Button(enabled = !loadingRecommendations, onClick = { scope.launch { loadRecommendations() } }) { Text(if (loadingRecommendations) "刷新中…" else "刷新") }
                            }
                            if (loadingRecommendations) Text("正在加载各音源推荐歌单…")
                            if (!loadingRecommendations && recommendedGroups.isEmpty()) Text("当前音源暂未返回推荐歌单。")
                            recommendedGroups.forEach { group ->
                                Text("${group.provider.name} · ${group.playlists.size} 张歌单", style = MaterialTheme.typography.titleMedium)
                                group.error?.let { Text("加载失败：$it", color = MaterialTheme.colorScheme.error) }
                                group.playlists.forEach { playlist ->
                                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF20232A)).clickable(enabled = !loadingPlaylist) {
                                        scope.launch {
                                            loadingPlaylist = true; selectedPlaylist = playlist; activeTab = "playlist"; playlistTracks = emptyList()
                                            status = "正在加载歌单：${playlist.name}"
                                            try { playlistTracks = repository.playlistSongs(playlist); status = "歌单已加载，共 ${playlistTracks.size} 首。" }
                                            catch (error: Exception) { playlistTracks = emptyList(); status = "歌单加载失败：${error.message ?: error.javaClass.simpleName}" }
                                            finally { loadingPlaylist = false }
                                        }
                                    }.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        RemoteCover(playlist.cover, Modifier.size(64.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(playlist.name, style = MaterialTheme.typography.bodyLarge)
                                            Text(listOf(playlist.creator, if (playlist.trackCount > 0) "${playlist.trackCount} 首" else "", playlist.source).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                                        }
                                        Button(enabled = !loadingPlaylist, onClick = {
                                            scope.launch {
                                                loadingPlaylist = true
                                                selectedPlaylist = playlist
                                                activeTab = "playlist"
                                                playlistTracks = emptyList()
                                                status = "正在加载歌单：${playlist.name}"
                                                try { playlistTracks = repository.playlistSongs(playlist); status = "歌单已加载，共 ${playlistTracks.size} 首。" }
                                                catch (error: Exception) { playlistTracks = emptyList(); status = "歌单加载失败：${error.message ?: error.javaClass.simpleName}" }
                                                finally { loadingPlaylist = false }
                                            }
                                        }) { Text("打开") }
                                    }
                                }
                            }
                        }
                    }

                    }

                    if (activeTab == "playlist" && selectedPlaylist != null) {
                        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF171A20))) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RemoteCover(selectedPlaylist!!.cover, Modifier.size(176.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                        Text("PLAYLIST", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFF8296))
                                        Text(selectedPlaylist!!.name, style = MaterialTheme.typography.headlineMedium)
                                        Text(selectedPlaylist!!.description.ifBlank { selectedPlaylist!!.creator.ifBlank { selectedPlaylist!!.source } }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("${if (playlistTracks.isNotEmpty()) playlistTracks.size else selectedPlaylist!!.trackCount} 首歌曲 · ${selectedPlaylist!!.source}", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (loadingPlaylist) Text("正在加载歌单曲目…")
                                if (!loadingPlaylist && playlistTracks.isEmpty()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(enabled = playlistTracks.isNotEmpty(), onClick = { scope.launch { playSequenceSong(0, playlistTracks, false) } }) { Text("播放全部") }
                                    Button(enabled = playlistTracks.isNotEmpty(), onClick = { enqueueSongs(playlistTracks) }) { Text("全部加入队列") }
                                    Button(onClick = { activeTab = "discover"; selectedPlaylist = null; playlistTracks = emptyList() }) { Text("返回推荐") }
                                }
                                playlistTracks.forEachIndexed { index, song ->
                                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (currentSong?.key == song.key) Color(0xFF332129) else Color.Transparent).clickable { scope.launch { playSequenceSong(index, playlistTracks, false) } }.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(if (currentSong?.key == song.key) "♫" else "${index + 1}.", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFF6B83))
                                        RemoteCover(song.cover, Modifier.size(44.dp))
                                        Column(modifier = Modifier.weight(1f)) { Text(song.title); Text(song.subtitle, style = MaterialTheme.typography.bodySmall) }
                                        Button(onClick = { scope.launch { playSequenceSong(index, playlistTracks, false) } }) { Text("播放") }
                                        Button(onClick = { enqueueSongs(listOf(song)) }) { Text("加入队列") }
                                    }
                                }
                            }
                        }
                    }
                    if (activeTab == "search") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("跨平台音乐搜索", style = MaterialTheme.typography.titleLarge)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    label = { Text("歌曲、歌手或专辑") }
                                )
                                Spacer(Modifier.width(12.dp))
                                Button(
                                    enabled = !searching && query.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            searching = true
                                            status = "正在查询音乐源…"
                                            results = emptyList()
                                            try {
                                                results = repository.search(query.trim())
                                                val count = results.sumOf { it.songs.size }
                                                status = if (count > 0) "搜索完成，共找到 $count 首歌曲。" else "搜索完成，当前音源没有返回结果。"
                                            } catch (error: Exception) {
                                                status = "搜索失败：${error.message ?: error.javaClass.simpleName}"
                                            } finally {
                                                searching = false
                                            }
                                        }
                                    }
                                ) {
                                    Text(if (searching) "搜索中…" else "搜索")
                                }
                            }
                            Text(status, style = MaterialTheme.typography.bodyMedium)
                            results.forEach { group ->
                                Text(
                                    "${group.provider.name} · ${group.songs.size} 首",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                if (group.error != null) {
                                    Text("音源错误：${group.error}", color = MaterialTheme.colorScheme.error)
                                }
                                group.songs.take(20).forEachIndexed { index, song ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF171A20)).padding(8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RemoteCover(song.cover, Modifier.size(46.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(song.title, style = MaterialTheme.typography.bodyLarge)
                                            Text(song.subtitle, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Button(onClick = {
                                            scope.launch { playSequenceSong(0, listOf(song), false, results.flatMap { it.songs }) }
                                        }) { Text("播放") }
                                        Button(onClick = { enqueueSongs(listOf(song)) }) { Text("加入队列") }
                                        Text(song.source, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    }
                    if (activeTab == "queue") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("播放队列 · ${queueSongs.size} 首", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                    Button(enabled = queueSongs.isNotEmpty(), onClick = { queueSongs = emptyList(); queueIndex = -1; if (activePlaybackIsQueue) { activePlaybackSongs = emptyList(); activePlaybackIndex = -1; activePlaybackIsQueue = false } }) { Text("清空队列") }
                                }
                                if (queueSongs.isEmpty()) Text("播放队列为空。搜索或发现页的“播放”不会自动加入队列；使用“加入队列”手动添加。")
                                queueSongs.forEachIndexed { index, song ->
                                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(if (activePlaybackIsQueue && index == activePlaybackIndex) "▶" else "${index + 1}.")
                                        Column(modifier = Modifier.weight(1f)) { Text(song.title); Text(song.subtitle, style = MaterialTheme.typography.bodySmall) }
                                        Button(onClick = { scope.launch { playSequenceSong(index, queueSongs, true) } }) { Text("播放") }
                                        Button(onClick = { queueSongs = queueSongs.filterIndexed { i, _ -> i != index }; if (queueIndex == index) queueIndex = -1 }) { Text("移除") }
                                    }
                                }
                            }
                        }
                    }


                    }
                                        if (currentSong != null) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    RemoteCover(currentSong!!.cover, Modifier.size(58.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFF8296))
                                        Text(currentSong!!.title, style = MaterialTheme.typography.titleMedium)
                                        Text(currentSong!!.subtitle, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(enabled = activePlaybackIndex > 0, onClick = { scope.launch { playSequenceSong(activePlaybackIndex - 1, activePlaybackSongs, activePlaybackIsQueue) } }) { Text("上一首") }
                                        Button(enabled = currentSong != null, onClick = { audioPlayer.toggle() }) { Text(if (playback.playing) "Ⅱ" else "▶") }
                                        Button(enabled = activePlaybackIndex >= 0 && activePlaybackSongs.size > 1, onClick = {
                                            val nextIndex = when {
                                                shuffleEnabled && activePlaybackSongs.size > 1 -> (activePlaybackSongs.indices.filter { it != activePlaybackIndex }).random()
                                                activePlaybackIndex < activePlaybackSongs.lastIndex -> activePlaybackIndex + 1
                                                repeatMode == "列表循环" -> 0
                                                else -> -1
                                            }
                                            if (nextIndex >= 0) scope.launch { playSequenceSong(nextIndex, activePlaybackSongs, activePlaybackIsQueue) }
                                        }) { Text("下一首") }
                                        Button(enabled = currentSong != null, onClick = { stopPlayback() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF343740))) { Text("■ 停止") }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Button(onClick = { shuffleEnabled = !shuffleEnabled }, colors = ButtonDefaults.buttonColors(containerColor = if (shuffleEnabled) Color(0xFFFF375F) else Color(0xFF30333B))) { Text(if (shuffleEnabled) "🔀 随机已开" else "🔀 随机播放") }
                                    Button(onClick = { repeatMode = when (repeatMode) { "顺序播放" -> "列表循环"; "列表循环" -> "单曲循环"; else -> "顺序播放" } }, colors = ButtonDefaults.buttonColors(containerColor = if (repeatMode != "顺序播放") Color(0xFFFF375F) else Color(0xFF30333B))) { Text(when (repeatMode) { "单曲循环" -> "↻¹ 单曲循环"; "列表循环" -> "↻ 列表循环"; else -> "顺序播放" }) }
                                }
                                Slider(
                                    value = seekPosition.coerceIn(
                                        0f,
                                        playback.durationMs.toFloat().coerceAtLeast(1f)
                                    ),
                                    onValueChange = {
                                        seekPosition = it
                                        audioPlayer.seekTo(it.toLong())
                                    },
                                    valueRange = 0f..playback.durationMs.toFloat().coerceAtLeast(1f),
                                    enabled = playback.durationMs > 0 && playback.error == null
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(formatTime(seekPosition.toLong()), style = MaterialTheme.typography.labelSmall)
                                    Text(formatTime(playback.durationMs), style = MaterialTheme.typography.labelSmall)
                                }
                                playback.error?.let {
                                    Text("播放错误：$it", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "myMusic") {
        MusicHome()
    }
}

private fun formatTime(ms: Long): String { val total = (ms / 1000).toInt().coerceAtLeast(0); return "%d:%02d".format(total / 60, total % 60) }
