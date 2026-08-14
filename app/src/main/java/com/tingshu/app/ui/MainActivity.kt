package com.tingshu.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.tingshu.app.ui.navigation.TingshuApp
import com.tingshu.app.ui.player.PlayerViewModel
import com.tingshu.app.ui.theme.TingshuTheme

class MainActivity : ComponentActivity() {
    private val playerViewModel by viewModels<PlayerViewModel> {
        PlayerViewModel.factory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // long：播放页背景需要延伸到系统栏，普通页面再由 Compose insets 保证操作区域不被遮挡。
        enableEdgeToEdge()
        setContent {
            TingshuTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    TingshuApp(playerViewModel)
                }
            }
        }
    }
}
