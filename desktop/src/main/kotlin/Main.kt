import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

@Composable
private fun MusicHome() {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<DesktopProviderSearchResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("输入歌曲、歌手或专辑名称开始搜索。") }
    val repository = remember { DesktopMusicRepository() }
    val scope = rememberCoroutineScope()
    val audioPlayer = remember { DesktopAudioPlayer() }
    var currentSong by remember { mutableStateOf<com.github.mytv.music.data.Song?>(null) }
    var playback by remember { mutableStateOf(DesktopAudioPlayer.Snapshot(false, 0, 0, null)) }
    var seekPosition by remember { mutableFloatStateOf(0f) }
    DisposableEffect(audioPlayer) { onDispose { audioPlayer.close() } }
    LaunchedEffect(audioPlayer) { while (true) { playback = audioPlayer.snapshot(); if (playback.durationMs > 0) seekPosition = playback.positionMs.toFloat(); delay(500) } }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Card(
                    modifier = Modifier.width(220.dp).fillMaxSize(),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Text("myMusic", style = MaterialTheme.typography.headlineMedium)
                        Text("桌面版 · 业务迁移中", style = MaterialTheme.typography.bodyMedium)
                        Text("发现")
                        Text("搜索")
                        Text("我的音乐")
                        Spacer(Modifier.weight(1f))
                        Text("Windows / macOS")
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Text("音乐，随时开始", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "已接入网易云、QQ、酷我、5sing 与 Jamendo 搜索，支持多音源并发聚合和基础播放。",
                        style = MaterialTheme.typography.bodyLarge
                    )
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
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("${index + 1}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(song.title, style = MaterialTheme.typography.bodyLarge)
                                            Text(song.subtitle, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Button(onClick = {
                                            currentSong = song
                                            scope.launch {
                                                try {
                                                    status = "正在解析播放地址：" + song.title
                                                    val candidates = results.flatMap { it.songs }
                                                    val resolved = repository.resolvePlayableSong(song, candidates)
                                                    currentSong = resolved.song
                                                    val attemptedSources = mutableSetOf(song.source, resolved.song.source)
                                                    fun attachPlayback(url: String, playingSong: com.github.mytv.music.data.Song) {
                                                        audioPlayer.play(url) { playbackError ->
                                                            scope.launch {
                                                                status = "播放失败，正在尝试其他音源：" + playbackError
                                                                try {
                                                                    val fallback = repository.resolvePlayableSong(
                                                                        playingSong, candidates, attemptedSources.toSet()
                                                                    )
                                                                    attemptedSources += fallback.song.source
                                                                    currentSong = fallback.song
                                                                    status = "已切换至 " + fallback.song.source + "，正在启动播放"
                                                                    attachPlayback(fallback.url, fallback.song)
                                                                } catch (fallbackError: Exception) {
                                                                    status = "播放失败，已尝试可用匹配音源：" + (fallbackError.message ?: fallbackError.javaClass.simpleName)
                                                                }
                                                            }
                                                        }
                                                    }
                                                    attachPlayback(resolved.url, resolved.song)
                                                    status = if (resolved.fallback) {
                                                        "原音源不可用，已切换至 " + resolved.song.source + "：" + resolved.song.title
                                                    } else {
                                                        "正在播放：" + resolved.song.title
                                                    }
                                                } catch (error: Exception) {
                                                    status = "无法播放：" + (error.message ?: error.javaClass.simpleName)
                                                }
                                            }
                                        }) { Text("播放") }
                                        Text(song.source, style = MaterialTheme.typography.labelSmall)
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("正在播放", style = MaterialTheme.typography.labelMedium)
                                        Text(currentSong!!.title, style = MaterialTheme.typography.titleMedium)
                                        Text(currentSong!!.subtitle, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Button(
                                        enabled = playback.error == null,
                                        onClick = { audioPlayer.toggle() }
                                    ) {
                                        Text(if (playback.playing) "暂停" else "继续")
                                    }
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
                    Spacer(Modifier.weight(1f))
                    Text(
                        "桌面版已接入多音源搜索、网易云/QQ/酷我取流与 Windows 音频播放引擎。",
                        style = MaterialTheme.typography.bodySmall
                    )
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
