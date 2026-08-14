package com.tingshu.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.tingshu.app.App
import com.tingshu.app.core.source.SourceCatalogOrigin
import com.tingshu.app.data.source.SourceDefinition
import com.tingshu.app.ui.components.ThinDivider
import com.tingshu.app.ui.theme.TingshuDivider
import com.tingshu.app.ui.theme.TingshuOrange
import com.tingshu.app.ui.theme.TingshuSettingBackground
import com.tingshu.app.ui.theme.TingshuText
import com.tingshu.app.ui.theme.TingshuTextPrimary
import com.tingshu.app.ui.theme.TingshuTextSecondary
import kotlinx.coroutines.launch

/**
 * 管理在线 V2 书源；刷新失败时继续使用最近成功快照或 APK 内置配置。
 *
 * @author long
 */
@Composable
fun SourceManagementScreen(navController: NavHostController) {
    val repository = remember { App.instance.sourceRepository }
    val sources by repository.sources.collectAsState()
    val enabledCodes by repository.enabledSourceCodes.collectAsState()
    val defaultCode by repository.defaultSourceCode.collectAsState()
    val catalogOrigin by repository.catalogOrigin.collectAsState()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        error = null
        scope.launch {
            try {
                repository.loadSources(force = true)
            } catch (exception: Exception) {
                error = exception.message ?: "书源加载失败"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (sources.isEmpty()) refresh()
    }

    Column(Modifier.fillMaxSize().background(TingshuSettingBackground)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(50.dp).background(Color.White),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = navController::popBackStack, modifier = Modifier.size(50.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回", tint = TingshuTextPrimary)
            }
            Text("我的书源", color = TingshuTextPrimary, fontSize = 18.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = ::refresh, enabled = !loading, modifier = Modifier.size(50.dp)) {
                Icon(Icons.Default.Refresh, "刷新书源", tint = TingshuText)
            }
        }
        ThinDivider()
        Column(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text("在线书源 V2", color = TingshuTextPrimary, fontSize = 15.sp)
            Text(
                "当前来源：${catalogOrigin.label}。启用的书源参与搜索，点选左侧设为默认源。",
                color = TingshuTextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Box(Modifier.fillMaxWidth().height(10.dp).background(TingshuSettingBackground))
        if (loading && sources.isEmpty()) {
            Row(Modifier.fillMaxWidth().background(Color.White).padding(32.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(color = TingshuOrange, modifier = Modifier.size(28.dp))
            }
        }
        error?.let {
            Text(it, color = Color(0xFFD32F2F), fontSize = 13.sp, modifier = Modifier.fillMaxWidth()
                .background(Color.White).padding(horizontal = 20.dp, vertical = 10.dp))
        }
        LazyColumn(Modifier.fillMaxSize().background(Color.White)) {
            items(sources, key = { it.id }) { source ->
                SourceRow(
                    source = source,
                    enabled = source.id in enabledCodes,
                    isDefault = source.id == defaultCode,
                    onEnabledChange = { repository.setSourceEnabled(source.id, it) },
                    onDefault = { repository.setDefaultSource(source.id) },
                )
                Box(Modifier.fillMaxWidth().padding(start = 20.dp).height(0.5.dp).background(TingshuDivider))
            }
        }
    }
}

private val SourceCatalogOrigin.label: String
    get() = when (this) {
        SourceCatalogOrigin.REMOTE -> "GitHub 在线配置"
        SourceCatalogOrigin.SNAPSHOT -> "最近成功快照"
        SourceCatalogOrigin.LOCAL -> "APK 内置配置"
    }

@Composable
private fun SourceRow(
    source: SourceDefinition,
    enabled: Boolean,
    isDefault: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onDefault: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).clickable(enabled = enabled, onClick = onDefault)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = isDefault,
            onClick = onDefault,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(selectedColor = TingshuOrange),
        )
        Column(Modifier.weight(1f).padding(horizontal = 7.dp)) {
            Text(
                source.name,
                color = if (isDefault) TingshuOrange else TingshuTextPrimary,
                fontSize = 15.sp,
                maxLines = 1,
            )
            Text(
                source.baseUrl,
                color = TingshuTextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = TingshuOrange,
            ),
        )
    }
}
