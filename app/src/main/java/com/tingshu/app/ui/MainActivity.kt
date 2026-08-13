package com.tingshu.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.tingshu.app.ui.navigation.TingshuApp
import com.tingshu.app.ui.theme.TingshuTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TingshuTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    TingshuApp()
                }
            }
        }
    }
}
