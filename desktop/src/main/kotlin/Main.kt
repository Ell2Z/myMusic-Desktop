import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Checkbox
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Window
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.application
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.github.mytv.music.data.native.ScriptSourceManager
import com.github.mytv.music.update.UpdateManager
import com.github.mytv.music.settings.DesktopSettingsStore
import com.github.mytv.music.settings.DesktopAppSettings
import androidx.compose.ui.text.input.PasswordVisualTransformation
import javax.swing.JFileChooser
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter


@Composable
private fun SodaQrCode(content: String, modifier: Modifier = Modifier) {
    val matrix = remember(content) { QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 220, 220) }
    Canvas(modifier.background(Color.White).padding(8.dp)) {
        val cellW = size.width / matrix.width
        val cellH = size.height / matrix.height
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (matrix[x,y]) drawRect(Color.Black, Offset(x*cellW,y*cellH), Size(cellW+0.2f,cellH+0.2f))
        }
    }
}

@Composable
private fun NavGlyph(kind: String, tint: Color) {
    Canvas(Modifier.size(19.dp)) {
        val s = size.minDimension
        val stroke = s * 0.095f
        when (kind) {
            "home" -> {
                val roof = Path().apply { moveTo(s*.12f,s*.48f); lineTo(s*.5f,s*.14f); lineTo(s*.88f,s*.48f) }
                drawPath(roof,tint,style=androidx.compose.ui.graphics.drawscope.Stroke(stroke,cap=StrokeCap.Round))
                drawRoundRect(tint,Offset(s*.22f,s*.45f),Size(s*.56f,s*.43f),CornerRadius(s*.05f))
                drawRect(Color(0xFF111318),Offset(s*.43f,s*.62f),Size(s*.14f,s*.26f))
            }
            "search" -> { drawCircle(tint,s*.29f,Offset(s*.42f,s*.42f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); drawLine(tint,Offset(s*.63f,s*.63f),Offset(s*.9f,s*.9f),stroke,cap=StrokeCap.Round) }
            "music" -> { drawLine(tint,Offset(s*.63f,s*.18f),Offset(s*.63f,s*.72f),stroke,cap=StrokeCap.Round); drawLine(tint,Offset(s*.63f,s*.2f),Offset(s*.88f,s*.27f),stroke,cap=StrokeCap.Round); drawCircle(tint,s*.16f,Offset(s*.37f,s*.76f)); drawCircle(tint,s*.16f,Offset(s*.73f,s*.68f)) }
            "queue" -> for (i in 0..2) { val y=s*(.27f+i*.25f); drawLine(tint,Offset(s*.18f,y),Offset(s*.82f,y),stroke,cap=StrokeCap.Round) }
            "sources" -> for (i in 0..2) { val y=s*(.25f+i*.25f); drawLine(tint,Offset(s*.16f,y),Offset(s*.84f,y),stroke,cap=StrokeCap.Round); drawCircle(tint,s*.09f,Offset(s*(if(i==1).65f else .36f),y)) }
            else -> { drawCircle(tint,s*.27f,Offset(s*.5f,s*.5f),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke)); drawCircle(tint,s*.09f,Offset(s*.5f,s*.5f)); for(i in 0..7){ val a=i*Math.PI/4; val x=kotlin.math.cos(a).toFloat(); val y=kotlin.math.sin(a).toFloat(); drawLine(tint,Offset(s*(.5f+x*.31f),s*(.5f+y*.31f)),Offset(s*(.5f+x*.46f),s*(.5f+y*.46f)),stroke,cap=StrokeCap.Round) } }
        }
    }
}

@Composable
private fun MusicBrandMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        drawRoundRect(
            color = Color(0xFFEF3053),
            size = Size(s, s),
            cornerRadius = CornerRadius(s * 0.24f)
        )
        drawCircle(Color.White, radius = s * 0.105f, center = Offset(s * 0.31f, s * 0.73f))
        drawLine(
            color = Color.White,
            start = Offset(s * 0.48f, s * 0.34f),
            end = Offset(s * 0.48f, s * 0.70f),
            strokeWidth = s * 0.105f,
            cap = StrokeCap.Round
        )
        val flag = Path().apply {
            moveTo(s * 0.49f, s * 0.34f)
            lineTo(s * 0.80f, s * 0.43f)
            lineTo(s * 0.80f, s * 0.55f)
            lineTo(s * 0.49f, s * 0.46f)
            close()
        }
        drawPath(flag, Color.White)
        listOf(
            Triple(0.70f, 0.58f, 0.70f),
            Triple(0.81f, 0.53f, 0.74f),
            Triple(0.91f, 0.61f, 0.68f)
        ).forEach { (x, top, bottom) ->
            drawRoundRect(
                color = Color.White.copy(alpha = 0.92f),
                topLeft = Offset(s * x - s * 0.025f, s * top),
                size = Size(s * 0.05f, s * (bottom - top)),
                cornerRadius = CornerRadius(s * 0.025f)
            )
        }
    }
}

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
            NavGlyph("music", Color(0xFFFFB7C3))
        }
    }
}

@Composable
private fun MusicHome() {
    var activeTab by remember { mutableStateOf("discover") }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<DesktopProviderSearchResult>>(emptyList()) }
    var playlistSearchResults by remember { mutableStateOf<List<DesktopProviderPlaylistSearchResult>>(emptyList()) }
    var recommendedGroups by remember { mutableStateOf<List<DesktopMusicRepository.DesktopProviderPlaylists>>(emptyList()) }
    var loadingRecommendations by remember { mutableStateOf(false) }
    var selectedPlaylist by remember { mutableStateOf<com.github.mytv.music.data.Playlist?>(null) }
    var allPlaylistsGroup by remember { mutableStateOf<DesktopMusicRepository.DesktopProviderPlaylists?>(null) }
    var playlistTracks by remember { mutableStateOf<List<com.github.mytv.music.data.Song>>(emptyList()) }
    var loadingPlaylist by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var searchMode by remember { mutableStateOf("songs") }
    var sodaSongCursor by remember { mutableStateOf<String?>(null) }
    var sodaPlaylistCursor by remember { mutableStateOf<String?>(null) }
    var loadingMoreSearch by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("输入歌曲、歌手或专辑名称开始搜索。") }
    val repository = remember { DesktopMusicRepository() }
    val settingsStore = remember { DesktopSettingsStore() }
    var sodaCookie by remember { mutableStateOf(settingsStore.load().sodaCookie) }
    var sodaQrSessionId by remember { mutableStateOf("") }
    var sodaQrContent by remember { mutableStateOf("") }
    var sodaQrStatus by remember { mutableStateOf("") }
    var creatingSodaQr by remember { mutableStateOf(false) }
    var sodaSignerUrl by remember { mutableStateOf(settingsStore.load().sodaSignerUrl) }
    var sodaSignerToken by remember { mutableStateOf(settingsStore.load().sodaSignerToken) }
    var sodaClientDir by remember { mutableStateOf(settingsStore.load().sodaClientDir) }
    var sodaNodePath by remember { mutableStateOf(settingsStore.load().sodaNodePath) }
    var sodaUseLocalSigner by remember { mutableStateOf(settingsStore.load().sodaUseLocalSigner) }
    val sourceManager = remember { ScriptSourceManager() }
    var sourceFiles by remember { mutableStateOf(sourceManager.listScripts()) }
    var providerInfos by remember { mutableStateOf<List<com.github.mytv.music.data.ProviderInfo>>(emptyList()) }
    var disabledProviderIds by remember { mutableStateOf(settingsStore.load().disabledProviderIds.toSet()) }
    var editingSourceId by remember { mutableStateOf("") }
    var sourceEditor by remember { mutableStateOf("") }
    var sourceMessage by remember { mutableStateOf("音源脚本保存在用户目录中，可独立备份和迁移。") }
    var updateMessage by remember { mutableStateOf("当前版本 ${UpdateManager.CURRENT_VERSION}") }
    var checkingUpdate by remember { mutableStateOf(false) }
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
    LaunchedEffect(repository) { providerInfos = repository.allProviders(); loadRecommendations() }
    LaunchedEffect(sodaQrSessionId) {
        val sessionId = sodaQrSessionId
        if (sessionId.isNotBlank()) {
            while (sodaQrSessionId == sessionId) {
                delay(2500)
                try {
                    val result = repository.checkSodaQrLogin(sessionId)
                    sodaQrStatus = result.message
                    if (result.status == "success") {
                        sodaCookie = result.cookie
                        settingsStore.save(settingsStore.load().copy(sodaCookie = result.cookie))
                        sodaQrSessionId = ""; sodaQrContent = ""
                        status = "汽水音乐扫码登录成功，Cookie 已保存。"
                    } else if (result.status == "expired" || result.status == "failed") {
                        sodaQrSessionId = ""; sodaQrContent = ""
                    }
                } catch (error: Exception) { sodaQrStatus = "登录状态检查失败：" + (error.message ?: "未知错误") }
            }
        }
    }

    LaunchedEffect(audioPlayer) { while (true) { playback = audioPlayer.snapshot(); if (playback.durationMs > 0) seekPosition = playback.positionMs.toFloat(); delay(500) } }
    val darkMode = isSystemInDarkTheme()
    val appBackground = if (darkMode) Color(0xFF090A0D) else Color(0xFFF4F5F7)
    val navBackground = if (darkMode) Color(0xFF111318) else Color.White
    val contentBackground = if (darkMode) Color(0xFF101216) else Color.White
    val cardBackground = if (darkMode) Color(0xFF1A1D23) else Color(0xFFF0F1F4)
    val playerBackground = if (darkMode) Color(0xFF191B20) else Color(0xFFE9EAF0)
    val selectedBackground = if (darkMode) Color(0xFF33202A) else Color(0xFFFFE8ED)
    val mutedText = if (darkMode) Color(0xFF92949D) else Color(0xFF666A75)
    val primaryAccent = Color(0xFFFF375F)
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
                            val nextSongs = activePlaybackSongs
                            val failedIndex = activePlaybackIndex
                            val nextIndex = when {
                                shuffleEnabled && nextSongs.size > 1 -> (nextSongs.indices.filter { it != failedIndex }).random()
                                failedIndex + 1 < nextSongs.size -> failedIndex + 1
                                repeatMode == "列表循环" && nextSongs.size > 1 -> 0
                                else -> -1
                            }
                            if (nextIndex >= 0) {
                                status = "替代音源也无法播放，自动跳过：" + playingSong.title
                                playSequenceSong(nextIndex, nextSongs, activePlaybackIsQueue, nextSongs)
                            } else {
                                currentSong = null; audioPlayer.stop()
                                status = "播放失败，已尝试所有可用音源：" + (fallbackError.message ?: fallbackError.javaClass.simpleName)
                            }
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
        } catch (error: Exception) {
            if (requestId == playbackRequestId) {
                val nextSongs = activePlaybackSongs
                val failedIndex = activePlaybackIndex
                val nextIndex = when {
                    shuffleEnabled && nextSongs.size > 1 -> (nextSongs.indices.filter { it != failedIndex }).random()
                    failedIndex + 1 < nextSongs.size -> failedIndex + 1
                    repeatMode == "列表循环" && nextSongs.size > 1 -> 0
                    else -> -1
                }
                if (nextIndex >= 0) {
                    status = "歌曲无法播放，跳过并继续下一首：" + requestedSong.title
                    playSequenceSong(nextIndex, nextSongs, activePlaybackIsQueue, nextSongs)
                } else {
                    currentSong = null; audioPlayer.stop()
                    status = "歌曲无法播放：" + requestedSong.title + "。已尝试所有可用音源。"
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = if (darkMode) darkColorScheme(
            primary = primaryAccent, onPrimary = Color.White, secondary = Color(0xFFFF8A9D),
            background = appBackground, surface = cardBackground, surfaceVariant = Color(0xFF202228),
            onSurface = Color(0xFFF5F5F7), onSurfaceVariant = mutedText
        ) else androidx.compose.material3.lightColorScheme(
            primary = primaryAccent, onPrimary = Color.White, secondary = Color(0xFFB51F45),
            background = appBackground, surface = cardBackground, surfaceVariant = Color(0xFFE5E7EC),
            onSurface = Color(0xFF202127), onSurfaceVariant = mutedText
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = appBackground) {
            Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    // Navigation rail: separate from the content canvas, rather than another large card.
                    Column(
                        modifier = Modifier.width(218.dp).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(navBackground).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MusicBrandMark(Modifier.size(42.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("myMusic", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFFF375F))
                                Text("随心聆听", style = MaterialTheme.typography.labelSmall, color = mutedText)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        @Composable fun NavItem(label: String, tab: String, symbol: String) {
                            val selected = activeTab == tab
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) selectedBackground else Color.Transparent)
                                    .clickable { activeTab = tab }.padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                NavGlyph(symbol, if (selected) Color(0xFFFF617D) else Color(0xFFA6A8B1))
                                Text(label, color = if (selected) { if (darkMode) Color.White else Color(0xFF7D1730) } else { if (darkMode) Color(0xFFC5C6CC) else Color(0xFF44464D) }, style = MaterialTheme.typography.bodyMedium)
                                if (tab == "queue" && queueSongs.isNotEmpty()) {
                                    Spacer(Modifier.weight(1f))
                                    Text(queueSongs.size.toString(), color = mutedText, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        NavItem("现在就听", "discover", "home")
                        NavItem("搜索", "search", "search")
                        if (selectedPlaylist != null) NavItem("当前歌单", "playlist", "music")
                        NavItem("播放队列", "queue", "queue")
                        NavItem("音源管理", "sources", "sources")
                        NavItem("设置", "settings", "settings")
                        Spacer(Modifier.weight(1f))
                    }

                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(contentBackground).padding(horizontal = 24.dp, vertical = 20.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    when (activeTab) { "discover" -> "现在就听"; "search" -> "搜索"; "playlist" -> "歌单"; "allPlaylists" -> "全部歌单"; "sources" -> "音源管理"; "settings" -> "设置"; else -> "接下来播放" },
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = if (darkMode) Color.White else Color(0xFF202127)
                                )
                                Text(
                                    when (activeTab) {
                                        "discover" -> "探索来自所有音源的音乐。"
                                        "search" -> "跨音源搜索歌曲。"
                                        "playlist" -> "正在浏览的歌单。"
                                        "allPlaylists" -> "浏览该音源提供的全部歌单。"; "settings" -> "账号与应用设置。"; else -> "管理接下来播放的歌曲。"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mutedText
                                )
                            }
                            Text(status, modifier = Modifier.width(300.dp), maxLines = 2, style = MaterialTheme.typography.labelSmall, color = mutedText)
                        }
                        Spacer(Modifier.height(18.dp))
                        Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                            if (activeTab == "settings") {
                                 Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                                     Text("汽水音乐账号", style = MaterialTheme.typography.titleLarge, color = if (darkMode) Color.White else Color(0xFF202127))
                                     Text("公开搜索和平台提供的试听流无需登录。默认使用 SodaM 提供的公共签名服务，无需安装汽水客户端；需要会员整曲时仍须提供有效的汽水登录 Cookie。签名请求只发送给当前配置的签名服务。", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                     Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                         Button(enabled = !creatingSodaQr && sodaQrSessionId.isBlank(), onClick = {
                                             creatingSodaQr = true
                                             scope.launch {
                                                 try {
                                                     val qr = repository.createSodaQrLogin()
                                                     sodaQrSessionId = qr.sessionId; sodaQrContent = qr.scanUrl
                                                     sodaQrStatus = "请使用汽水音乐 App 扫描二维码，并在手机上确认。"
                                                 } catch (error: Exception) {
                                                     sodaQrStatus = "二维码生成失败：" + (error.message ?: "未知错误")
                                                 } finally { creatingSodaQr = false }
                                             }
                                         }) { Text(if (creatingSodaQr) "正在生成…" else "扫码登录汽水音乐") }
                                         if (sodaQrSessionId.isNotBlank()) Button(onClick = {
                                             repository.cancelSodaQrLogin(sodaQrSessionId)
                                             sodaQrSessionId = ""; sodaQrContent = ""; sodaQrStatus = "已取消扫码登录"
                                         }) { Text("取消") }
                                     }
                                     if (sodaQrContent.isNotBlank()) SodaQrCode(sodaQrContent, Modifier.size(190.dp))
                                     if (sodaQrStatus.isNotBlank()) Text(sodaQrStatus, color = mutedText, style = MaterialTheme.typography.bodySmall)
                                     OutlinedTextField(
                                         value = sodaCookie, onValueChange = { sodaCookie = it },
                                         label = { Text("汽水音乐 Cookie") }, modifier = Modifier.fillMaxWidth(),
                                         minLines = 2
                                     )
                                     OutlinedTextField(
                                         value = sodaSignerUrl, onValueChange = { sodaSignerUrl = it },
                                         label = { Text("自定义签名器地址（留空使用 SodaM 默认服务）") }, modifier = Modifier.fillMaxWidth(),
                                         singleLine = true, placeholder = { Text("https://signer.lingchuanbio.com/sign") }
                                     )
                                     OutlinedTextField(
                                         value = sodaSignerToken, onValueChange = { sodaSignerToken = it },
                                         label = { Text("自定义签名器 Token（默认服务无需填写）") }, modifier = Modifier.fillMaxWidth(),
                                         singleLine = true, visualTransformation = PasswordVisualTransformation()
                                     )
                                     OutlinedTextField(
                                         value = sodaClientDir, onValueChange = { sodaClientDir = it },
                                         label = { Text("汽水音乐客户端目录（可选，自动检测优先）") },
                                         modifier = Modifier.fillMaxWidth(), singleLine = true
                                     )
                                     OutlinedTextField(
                                         value = sodaNodePath, onValueChange = { sodaNodePath = it },
                                         label = { Text("Node.js 可执行文件路径（可选）") },
                                         modifier = Modifier.fillMaxWidth(), singleLine = true
                                     )
                                     Row(verticalAlignment = Alignment.CenterVertically) {
                                         Checkbox(checked = sodaUseLocalSigner, onCheckedChange = { sodaUseLocalSigner = it })
                                         Text("改用本机汽水客户端 bdms.node 签名（需要安装官方客户端）", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                     }
                                     Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                         Button(onClick = {
                                             runCatching {
                                                 settingsStore.save(settingsStore.load().copy(sodaCookie = sodaCookie.trim(), sodaSignerUrl = sodaSignerUrl.trim(), sodaSignerToken = sodaSignerToken.trim(), sodaClientDir = sodaClientDir.trim(), sodaNodePath = sodaNodePath.trim(), sodaUseLocalSigner = sodaUseLocalSigner))
                                                 status = "汽水音乐设置已保存。"
                                             }.onFailure { status = "保存设置失败：" + (it.message ?: "未知错误") }
                                         }) { Text("保存设置") }
                                         Button(onClick = {
                                             sodaCookie = ""
                                             sodaSignerUrl = ""
                                             sodaSignerToken = ""
                                             sodaClientDir = ""
                                             sodaNodePath = ""
                                             sodaUseLocalSigner = false
                                             settingsStore.save(DesktopAppSettings())
                                             status = "已清除汽水账号与签名器设置。"
                                         }) { Text("清除") }
                                     }
                                     Text("默认 SodaM 公共签名服务与 Android 原版一致；也可以填写自己的兼容 /sign 服务，或勾选本机签名。使用远程签名器时，请注意待签请求头可能包含 Cookie，只信任你选择的服务。会员整曲仍受汽水账号权限控制。", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                 }
                                  Spacer(Modifier.height(8.dp))
                                  Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                      Text("应用更新", style = MaterialTheme.typography.titleLarge, color = if (darkMode) Color.White else Color(0xFF202127))
                                      Text("当前版本 ${UpdateManager.CURRENT_VERSION}", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                      Button(enabled = !checkingUpdate, onClick = {
                                          checkingUpdate = true
                                          scope.launch {
                                              updateMessage = try {
                                                  val update = UpdateManager.checkLatest()
                                                  if (update == null) "已是最新版本（${UpdateManager.CURRENT_VERSION}）"
                                                  else {
                                                      if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().browse(java.net.URI(update.url))
                                                      "发现新版本 v${update.version}，已打开下载页。"
                                                  }
                                              } catch (error: Exception) {
                                                  "检查失败：" + (error.message ?: error.javaClass.simpleName)
                                              }
                                              checkingUpdate = false
                                          }
                                      }) { Text(if (checkingUpdate) "正在检查更新…" else "检查更新") }
                                      Text(updateMessage, style = MaterialTheme.typography.bodySmall, color = mutedText)
                                  }
                             }
                             if (activeTab == "sources") {
                                Text("内置音源", style = MaterialTheme.typography.titleLarge)
                                Text("可以单独启用或停用程序自带的音源；停用后不会参与搜索、推荐歌单或自动换源。", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                                    providerInfos.filter { it.id != "fivesing" }.forEach { provider ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(cardBackground).padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(provider.name, style = MaterialTheme.typography.bodyLarge)
                                                Text(
                                                    listOfNotNull(
                                                        if (provider.search) "歌曲搜索" else null,
                                                        if (provider.searchPlaylist) "歌单搜索" else null,
                                                        if (provider.recommendedPlaylists) "推荐歌单" else null,
                                                        if (provider.download) "播放" else null
                                                    ).joinToString(" · ").ifBlank { "暂无可用功能" },
                                                    color = mutedText, style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                            Switch(
                                                checked = provider.id !in disabledProviderIds,
                                                onCheckedChange = { enabled ->
                                                    runCatching {
                                                        repository.setProviderEnabled(provider.id, enabled)
                                                        disabledProviderIds = if (enabled) disabledProviderIds - provider.id else disabledProviderIds + provider.id
                                                        providerInfos = repository.allProviders()
                                                        sourceMessage = if (enabled) "已启用：${provider.name}" else "已停用：${provider.name}"
                                                    }.onFailure { sourceMessage = "设置音源状态失败：${it.message}" }
                                                }
                                            )
                                        }
                                    }
                                }
                                androidx.compose.material3.HorizontalDivider()
                                Text("自定义脚本音源", style = MaterialTheme.typography.titleLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        val chooser = JFileChooser()
                                        chooser.fileFilter = javax.swing.filechooser.FileNameExtensionFilter("JavaScript 音源 (*.js)", "js")
                                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                            runCatching {
                                                val imported = sourceManager.importScript(chooser.selectedFile)
                                                sourceFiles = sourceManager.listScripts()
                                                editingSourceId = imported.nameWithoutExtension
                                                sourceEditor = sourceManager.readScript(editingSourceId)
                                                repository.reloadScriptProviders()
                                                sourceMessage = "已导入并加载：\${imported.name}"
                                            }.onFailure { sourceMessage = "导入失败：\${it.message}" }
                                        }
                                    }) { Text("导入脚本") }
                                    Button(enabled = editingSourceId.isNotBlank(), onClick = {
                                        val chooser = JFileChooser()
                                        chooser.selectedFile = java.io.File("\${editingSourceId}.js")
                                        if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                                            runCatching { sourceManager.exportScript(editingSourceId, chooser.selectedFile); sourceMessage = "导出成功。" }
                                                .onFailure { sourceMessage = "导出失败：\${it.message}" }
                                        }
                                    }) { Text("导出当前") }
                                    Button(onClick = {
                                        editingSourceId = "my-source"
                                        sourceEditor = """module.exports = {
  id: "my-source",
  name: "我的音源",
  search: true,
  download: true,
  searchSongs(keyword) { return []; },
  downloadUrl(song, quality) { return ""; }
};"""
                                        sourceMessage = "已创建模板。请实现搜索和播放地址解析后保存。"
                                    }) { Text("新建模板") }
                                }
                                Text(sourceMessage, color = mutedText, style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.width(190.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("已安装音源", style = MaterialTheme.typography.titleMedium)
                                        if (sourceFiles.isEmpty()) Text("尚未导入脚本", color = mutedText)
                                        sourceFiles.forEach { file ->
                                            Text(
                                                file.nameWithoutExtension,
                                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                                    .background(if (editingSourceId == file.nameWithoutExtension) selectedBackground else cardBackground)
                                                    .clickable {
                                                        editingSourceId = file.nameWithoutExtension
                                                        sourceEditor = runCatching { sourceManager.readScript(editingSourceId) }.getOrDefault("")
                                                        sourceMessage = "正在编辑：\${file.name}"
                                                    }.padding(10.dp),
                                                maxLines = 1, overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Button(enabled = editingSourceId.isNotBlank(), onClick = {
                                            runCatching {
                                                sourceManager.removeScript(editingSourceId)
                                                sourceFiles = sourceManager.listScripts()
                                                editingSourceId = ""
                                                sourceEditor = ""
                                                repository.reloadScriptProviders()
                                                sourceMessage = "音源已删除并卸载。"
                                            }.onFailure { sourceMessage = "删除失败：\${it.message}" }
                                        }) { Text("删除音源") }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(if (editingSourceId.isBlank()) "脚本编辑器" else "编辑：\${editingSourceId}.js", style = MaterialTheme.typography.titleMedium)
                                        OutlinedTextField(
                                            value = sourceEditor,
                                            onValueChange = { sourceEditor = it },
                                            modifier = Modifier.fillMaxWidth().height(390.dp),
                                            placeholder = { Text("导入脚本或点击“新建模板”开始编写") },
                                            minLines = 16
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(enabled = editingSourceId.isNotBlank() && sourceEditor.isNotBlank(), onClick = {
                                                runCatching {
                                                    sourceManager.saveScript(editingSourceId, sourceEditor)
                                                    sourceFiles = sourceManager.listScripts()
                                                    repository.reloadScriptProviders()
                                                    sourceMessage = "保存成功，音源已重新加载。"
                                                }.onFailure { sourceMessage = "保存失败：\${it.message}" }
                                            }) { Text("验证并保存") }
                                            Button(enabled = sourceEditor.isNotBlank(), onClick = {
                                                runCatching { sourceManager.validate(sourceEditor); sourceMessage = "脚本结构验证通过。" }
                                                    .onFailure { sourceMessage = "验证失败：\${it.message}" }
                                            }) { Text("验证脚本") }
                                        }
                                    }
                                }
                            }

                            if (activeTab == "discover") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("为你推荐", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                    Button(enabled = !loadingRecommendations, onClick = { scope.launch { loadRecommendations() } }) {
                                        Text(if (loadingRecommendations) "正在刷新…" else "刷新")
                                    }
                                }
                                if (loadingRecommendations) Text("正在加载推荐歌单…", color = Color(0xFF92949D))
                                if (!loadingRecommendations && recommendedGroups.isEmpty()) Text("暂时没有可用的推荐歌单。", color = Color(0xFF92949D))
                                recommendedGroups.forEach { group ->
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(group.provider.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                            Text("${group.playlists.size} 个歌单", style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                                        }
                                        group.error?.let { Text("加载失败：$it", color = MaterialTheme.colorScheme.error) }
                                        if (group.playlists.size > 12) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                Button(onClick = { allPlaylistsGroup = group; activeTab = "allPlaylists" }) { Text("查看全部 ${group.playlists.size} 个歌单 →") }
                                            }
                                        }
                                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            group.playlists.take(12).forEach { playlist ->
                                                Card(
                                                    modifier = Modifier.width(168.dp).clickable(enabled = !loadingPlaylist) {
                                                        scope.launch {
                                                            loadingPlaylist = true
                                                            selectedPlaylist = playlist
                                                            activeTab = "playlist"
                                                            playlistTracks = emptyList()
                                                            status = "Loading ${playlist.name}"
                                                            try {
                                                                playlistTracks = repository.playlistSongs(playlist)
                                                                status = "已加载 ${playlistTracks.size} 首歌曲。"
                                                            } catch (error: Exception) {
                                                                status = "歌单加载失败：${error.message ?: error.javaClass.simpleName}"
                                                            } finally { loadingPlaylist = false }
                                                        }
                                                    },
                                                    colors = CardDefaults.cardColors(containerColor = cardBackground),
                                                    shape = RoundedCornerShape(13.dp)
                                                ) {
                                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        RemoteCover(playlist.cover, Modifier.fillMaxWidth().height(146.dp))
                                                        Text(playlist.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                                        Text("${playlist.creator.ifBlank { playlist.source }} · ${playlist.trackCount} 首歌曲", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (activeTab == "allPlaylists" && allPlaylistsGroup != null) {
                                val group = allPlaylistsGroup!!
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(group.provider.name, style = MaterialTheme.typography.titleLarge)
                                        Text("共 ${group.playlists.size} 个歌单", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Button(onClick = { activeTab = "discover" }) { Text("返回发现页") }
                                }
                                group.playlists.forEach { playlist ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cardBackground)
                                            .clickable(enabled = !loadingPlaylist) {
                                                scope.launch {
                                                    loadingPlaylist = true; selectedPlaylist = playlist; activeTab = "playlist"; playlistTracks = emptyList()
                                                    status = "正在加载：${playlist.name}"
                                                    try { playlistTracks = repository.playlistSongs(playlist); status = "已加载 ${playlistTracks.size} 首歌曲。" }
                                                    catch (error: Exception) { status = "歌单加载失败：${error.message ?: error.javaClass.simpleName}" }
                                                    finally { loadingPlaylist = false }
                                                }
                                            }.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        RemoteCover(playlist.cover, Modifier.size(66.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${playlist.creator.ifBlank { playlist.source }} · ${playlist.trackCount} 首歌曲", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Text("打开 →", color = primaryAccent)
                                    }
                                }
                            }
                            if (activeTab == "playlist" && selectedPlaylist != null) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RemoteCover(selectedPlaylist!!.cover, Modifier.size(204.dp))
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                        Text("歌单", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFF7189))
                                        Text(selectedPlaylist!!.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.headlineMedium)
                                        Text(selectedPlaylist!!.description.ifBlank { selectedPlaylist!!.creator.ifBlank { selectedPlaylist!!.source } }, maxLines = 3, overflow = TextOverflow.Ellipsis, color = mutedText, style = MaterialTheme.typography.bodyMedium)
                                        Text("${playlistTracks.size} 首歌曲 · ${selectedPlaylist!!.source}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(enabled = playlistTracks.isNotEmpty(), onClick = { scope.launch { playSequenceSong(0, playlistTracks, false) } }) { Text("▶ 播放") }
                                            Button(enabled = playlistTracks.isNotEmpty(), onClick = { enqueueSongs(playlistTracks) }) { Text("加入队列") }
                                            Button(onClick = { activeTab = "discover" }) { Text("返回") }
                                        }
                                    }
                                }
                                Text("全部歌曲", style = MaterialTheme.typography.titleLarge)
                                playlistTracks.forEachIndexed { index, song ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                            .background(if (currentSong?.key == song.key) selectedBackground else Color.Transparent)
                                            .clickable { scope.launch { playSequenceSong(index, playlistTracks, false) } }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(if (currentSong?.key == song.key) "♫" else (index + 1).toString(), modifier = Modifier.width(24.dp), color = Color(0xFFFF7189))
                                        RemoteCover(song.cover, Modifier.size(42.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(song.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Color(0xFF92949D))
                                        }
                                        Text(song.source, style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                                        Button(onClick = { enqueueSongs(listOf(song)) }) { Text("+") }
                                    }
                                }
                            }

                            if (activeTab == "search") {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = query,
                                        onValueChange = { query = it },
                                        modifier = Modifier.weight(1f).onPreviewKeyEvent { event ->
                                            if (event.key == Key.Enter && event.type == KeyEventType.KeyUp && !searching && query.isNotBlank()) {
                                                scope.launch {
                                                    searching = true
                                                    status = "正在搜索各个音源…"
                                                    results = emptyList()
                                                    playlistSearchResults = emptyList()
                                                    sodaSongCursor = null
                                                    sodaPlaylistCursor = null
                                                    try {
                                                        results = repository.search(query.trim())
                                                        playlistSearchResults = repository.searchPlaylists(query.trim())
                                                        val songPage = repository.sodaSearchSongsPage(query.trim())
                                                        val playlistPage = repository.sodaSearchPlaylistPage(query.trim())
                                                        sodaSongCursor = songPage.nextCursor
                                                        sodaPlaylistCursor = playlistPage.nextCursor
                                                        results = results.map { group -> if (group.provider.id == "soda") group.copy(songs = songPage.songs) else group }
                                                        playlistSearchResults = playlistSearchResults.map { group -> if (group.provider.id == "soda") group.copy(playlists = playlistPage.playlists) else group }
                                                        status = "找到 ${results.sumOf { it.songs.size }} 首歌曲、${playlistSearchResults.sumOf { it.playlists.size }} 个歌单。"
                                                    } catch (error: Exception) { status = "搜索失败：${error.message ?: error.javaClass.simpleName}" }
                                                    finally { searching = false }
                                                }
                                                true
                                            } else false
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(18.dp),
                                        placeholder = { Text("搜索歌曲、歌手、专辑或歌单") },
                                        leadingIcon = { Text("⌕", style = MaterialTheme.typography.headlineSmall, color = primaryAccent) },
                                        trailingIcon = { if (query.isNotBlank()) Text("清除", modifier = Modifier.clickable { query = "" }.padding(horizontal = 8.dp), color = mutedText) }
                                    )
                                    Button(enabled = !searching && query.isNotBlank(), onClick = {
                                        scope.launch {
                                            searching = true; status = "正在搜索各个音源…"; results = emptyList(); playlistSearchResults = emptyList()
                                            sodaSongCursor = null; sodaPlaylistCursor = null
                                            try {
                                                results = repository.search(query.trim())
                                                playlistSearchResults = repository.searchPlaylists(query.trim())
                                                val songPage = repository.sodaSearchSongsPage(query.trim())
                                                val playlistPage = repository.sodaSearchPlaylistPage(query.trim())
                                                sodaSongCursor = songPage.nextCursor
                                                sodaPlaylistCursor = playlistPage.nextCursor
                                                results = results.map { group -> if (group.provider.id == "soda") group.copy(songs = songPage.songs) else group }
                                                playlistSearchResults = playlistSearchResults.map { group -> if (group.provider.id == "soda") group.copy(playlists = playlistPage.playlists) else group }
                                                status = "找到 ${results.sumOf { it.songs.size }} 首歌曲、${playlistSearchResults.sumOf { it.playlists.size }} 个歌单。"
                                            } catch (error: Exception) {
                                                status = "搜索失败：${error.message ?: error.javaClass.simpleName}"
                                            } finally { searching = false }
                                        }
                                    }) { Text(if (searching) "搜索中…" else "搜索") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Button(onClick = { searchMode = "songs" }, enabled = searchMode != "songs") { Text("歌曲 · ${results.sumOf { it.songs.size }}") }
                                    Button(onClick = { searchMode = "playlists" }, enabled = searchMode != "playlists") { Text("歌单 · ${playlistSearchResults.sumOf { it.playlists.size }}") }
                                    Spacer(Modifier.weight(1f))
                                    if (query.isNotBlank()) Button(onClick = { query = ""; results = emptyList(); playlistSearchResults = emptyList(); status = "输入歌曲、歌手或歌单名称开始搜索。" }) { Text("清空") }
                                }
                                if (searchMode == "songs" && sodaSongCursor != null) {
                                    Button(enabled = !loadingMoreSearch && !searching, onClick = {
                                        scope.launch {
                                            loadingMoreSearch = true
                                            try {
                                                val page = repository.sodaSearchSongsPage(query.trim(), sodaSongCursor!!)
                                                results = results.map { group -> if (group.provider.id == "soda") group.copy(songs = (group.songs + page.songs).distinctBy { it.key }) else group }
                                                sodaSongCursor = page.nextCursor
                                                status = "已加载更多汽水歌曲。"
                                            } catch (error: Exception) { status = "汽水歌曲分页失败：${error.message}" }
                                            finally { loadingMoreSearch = false }
                                        }
                                    }) { Text(if (loadingMoreSearch) "正在加载…" else "加载更多汽水歌曲") }
                                }
                                if (searchMode == "playlists" && sodaPlaylistCursor != null) {
                                    Button(enabled = !loadingMoreSearch && !searching, onClick = {
                                        scope.launch {
                                            loadingMoreSearch = true
                                            try {
                                                val page = repository.sodaSearchPlaylistPage(query.trim(), sodaPlaylistCursor!!)
                                                playlistSearchResults = playlistSearchResults.map { group -> if (group.provider.id == "soda") group.copy(playlists = (group.playlists + page.playlists).distinctBy { it.id }) else group }
                                                sodaPlaylistCursor = page.nextCursor
                                                status = "已加载更多汽水歌单。"
                                            } catch (error: Exception) { status = "汽水歌单分页失败：${error.message}" }
                                            finally { loadingMoreSearch = false }
                                        }
                                    }) { Text(if (loadingMoreSearch) "正在加载…" else "加载更多汽水歌单") }
                                }
                                if (searchMode == "songs") {
                                if (!searching && results.isNotEmpty() && results.all { it.songs.isEmpty() }) Text("各音源均未找到匹配歌曲。", color = mutedText)
                                results.forEach { group ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(group.provider.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                            Text("${group.songs.size} 个结果", style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                                        }
                                        group.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                        group.songs.forEach { song ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(cardBackground).padding(8.dp),
                                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                RemoteCover(song.cover, Modifier.size(46.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(song.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Color(0xFF92949D))
                                                }
                                                Text(song.source, style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                                                Button(onClick = { scope.launch { playSequenceSong(0, listOf(song), false, results.flatMap { it.songs }) } }) { Text("▶") }
                                                Button(onClick = { enqueueSongs(listOf(song)) }) { Text("+") }
                                            }
                                        }
                                    }
                                }

                            } else {
                                if (!searching && playlistSearchResults.isNotEmpty() && playlistSearchResults.all { it.playlists.isEmpty() }) Text("各音源均未找到匹配歌单。", color = mutedText)
                                if (playlistSearchResults.any { it.playlists.isNotEmpty() || it.error != null }) {
                                 Text("歌单", style = MaterialTheme.typography.titleLarge)
                                 playlistSearchResults.forEach { group ->
                                     if (group.playlists.isNotEmpty() || group.error != null) {
                                         Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                             Text(group.provider.name, style = MaterialTheme.typography.titleMedium)
                                             group.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                             group.playlists.forEach { playlist ->
                                                 Row(
                                                     modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                                         .background(cardBackground).clickable {
                                                             loadingPlaylist = true
                                                             selectedPlaylist = playlist
                                                             activeTab = "playlist"
                                                             playlistTracks = emptyList()
                                                             scope.launch {
                                                                 try {
                                                                     playlistTracks = repository.playlistSongs(playlist)
                                                                     status = "已加载歌单：${playlist.name}"
                                                                 } catch (error: Exception) {
                                                                     status = "歌单加载失败：" + (error.message ?: error.javaClass.simpleName)
                                                                 } finally { loadingPlaylist = false }
                                                             }
                                                         }.padding(8.dp),
                                                     verticalAlignment = Alignment.CenterVertically,
                                                     horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                 ) {
                                                     RemoteCover(playlist.cover, Modifier.size(52.dp))
                                                     Column(modifier = Modifier.weight(1f)) {
                                                         Text(playlist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                         Text("${playlist.creator.ifBlank { playlist.source }} · ${playlist.trackCount} 首歌曲", color = mutedText, style = MaterialTheme.typography.bodySmall)
                                                     }
                                                     Text("打开 →", color = primaryAccent)
                                                 }
                                             }
                                         }
                                     }
                                 }
                             }
                             }
                             }
                             if (activeTab == "queue") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("接下来播放 · ${queueSongs.size}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                    Button(enabled = queueSongs.isNotEmpty(), onClick = {
                                        queueSongs = emptyList(); queueIndex = -1
                                        if (activePlaybackIsQueue) { activePlaybackSongs = emptyList(); activePlaybackIndex = -1; activePlaybackIsQueue = false }
                                    }) { Text("清空队列") }
                                }
                                if (queueSongs.isEmpty()) Text("队列为空。可以从搜索结果或歌单中添加歌曲。")
                                queueSongs.forEachIndexed { index, song ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                            .background(if (activePlaybackIsQueue && index == activePlaybackIndex) selectedBackground else Color.Transparent)
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        RemoteCover(song.cover, Modifier.size(42.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(song.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Color(0xFF92949D))
                                        }
                                        Button(onClick = { scope.launch { playSequenceSong(index, queueSongs, true) } }) { Text("播放") }
                                        Button(onClick = {
                                            queueSongs = queueSongs.filterIndexed { i, _ -> i != index }
                                            if (queueIndex == index) queueIndex = -1
                                        }) { Text("移除") }
                                    }
                                }
                            }
                        }
                    }
                }

                // A fixed-height mini-player: long titles are ellipsized and can never grow the bar.
                Card(
                    modifier = Modifier.fillMaxWidth().height(104.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = playerBackground)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        RemoteCover(currentSong?.cover.orEmpty(), Modifier.size(62.dp))
                        Column(modifier = Modifier.weight(1.15f), verticalArrangement = Arrangement.Center) {
                            Text("正在播放", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFF7189))
                            Text(currentSong?.title ?: "选择一首歌曲开始播放", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Text(currentSong?.subtitle ?: "歌曲信息将在这里显示", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Color(0xFF92949D))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(enabled = currentSong != null && activePlaybackIndex > 0, onClick = { scope.launch { playSequenceSong(activePlaybackIndex - 1, activePlaybackSongs, activePlaybackIsQueue) } }) { Text("◀") }
                            Button(enabled = currentSong != null, onClick = { audioPlayer.toggle() }) { Text(if (playback.playing) "Ⅱ" else "▶") }
                            Button(enabled = currentSong != null && activePlaybackSongs.size > 1, onClick = {
                                val nextIndex = when {
                                    shuffleEnabled && activePlaybackSongs.size > 1 -> (activePlaybackSongs.indices.filter { it != activePlaybackIndex }).random()
                                    activePlaybackIndex < activePlaybackSongs.lastIndex -> activePlaybackIndex + 1
                                    repeatMode == "列表循环" -> 0
                                    else -> -1
                                }
                                if (nextIndex >= 0) scope.launch { playSequenceSong(nextIndex, activePlaybackSongs, activePlaybackIsQueue) }
                            }) { Text("▶|") }
                            Button(enabled = currentSong != null, onClick = { stopPlayback() }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF353840))) { Text("■") }
                        }
                        Column(modifier = Modifier.weight(1.05f), verticalArrangement = Arrangement.Center) {
                            Slider(
                                value = seekPosition.coerceIn(0f, playback.durationMs.toFloat().coerceAtLeast(1f)),
                                onValueChange = { seekPosition = it; audioPlayer.seekTo(it.toLong()) },
                                valueRange = 0f..playback.durationMs.toFloat().coerceAtLeast(1f),
                                enabled = playback.durationMs > 0 && playback.error == null
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(formatTime(seekPosition.toLong()), style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                                Text(formatTime(playback.durationMs), style = MaterialTheme.typography.labelSmall, color = Color(0xFF92949D))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { shuffleEnabled = !shuffleEnabled }) { Text(if (shuffleEnabled) "🔀" else "随机播放") }
                            Button(onClick = { repeatMode = when (repeatMode) { "顺序播放" -> "列表循环"; "列表循环" -> "单曲循环"; else -> "顺序播放" } }) {
                                Text(when (repeatMode) { "单曲循环" -> "↻¹"; "列表循环" -> "↻"; else -> "↻̸" })
                            }
                        }
                    }
                }
            }
        }
    }
}

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "myMusic", icon = painterResource("app-icon.png")) {
        MusicHome()
    }
}

private fun formatTime(ms: Long): String { val total = (ms / 1000).toInt().coerceAtLeast(0); return "%d:%02d".format(total / 60, total % 60) }
