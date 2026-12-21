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
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.launch

@Composable
private fun MusicHome() {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<DesktopProviderSearchResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("输入歌曲、歌手或专辑名称开始搜索。") }
    val repository = remember { DesktopMusicRepository() }
    val scope = rememberCoroutineScope()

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
                        "第一阶段已接入上游原生音乐业务层：当前开放 Jamendo 搜索，后续逐步加入国内平台、聚合搜索与播放。",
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
                                        Text(song.source, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "当前阶段：音乐源数据模型、HTTP 层、音质模型和 Jamendo 原生 Provider 已迁入；播放引擎尚未接入。",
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
