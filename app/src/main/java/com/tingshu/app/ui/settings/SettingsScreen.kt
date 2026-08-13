package com.tingshu.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tingshu.app.core.source.WebSourceService

@Composable
fun SettingsScreen() {
    val service = remember { WebSourceService() }
    var configUrl by remember { mutableStateOf(service.configUrl) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("设置", style = MaterialTheme.typography.headlineSmall)
        Text("书源配置地址", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = configUrl,
            onValueChange = {
                configUrl = it
                service.configUrl = it
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Text(
            "书源配置通过 HTTP 获取，格式兼容原版 book.json。修改后重启生效。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "本应用为逆向学习重建版，仅供学习使用。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
