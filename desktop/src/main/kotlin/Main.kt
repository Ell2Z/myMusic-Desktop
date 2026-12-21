import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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

@Composable
private fun MusicHome() {
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }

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
                        Text("桌面版 · 开发预览", style = MaterialTheme.typography.bodyMedium)
                        Text("发现")
                        Text("搜索")
                        Text("我的音乐")
                        Spacer(Modifier.weight(1f))
                        Text("Windows Desktop")
                    }
                }

                Column(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Text("音乐，随时开始", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "这是独立桌面端的第一阶段界面。接下来会逐步迁移音乐源、搜索、歌词和播放能力。",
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
                            Text("搜索入口", style = MaterialTheme.typography.titleLarge)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    label = { Text("歌曲、歌手或专辑") }
                                )
                                Spacer(Modifier.width(12.dp))
                                Button(onClick = { submittedQuery = query.trim() }) {
                                    Text("搜索")
                                }
                            }
                            if (submittedQuery.isNotEmpty()) {
                                Text("已记录搜索词：$submittedQuery")
                                Text("搜索服务正在开发中。")
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "当前状态：桌面构建骨架已建立；尚未接入真实音乐服务与播放器。",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "myMusic"
    ) {
        MusicHome()
    }
}
