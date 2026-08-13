package com.tingshu.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.tingshu.app.ui.theme.TingshuSettingBackground
import com.tingshu.app.ui.theme.TingshuTextDisabled
import com.tingshu.app.ui.theme.TingshuTextPrimary

/** @author long */
@Composable
fun SettingsScreen(navController: NavHostController) {
    Column(Modifier.fillMaxSize().background(TingshuSettingBackground)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(50.dp).background(Color.White).padding(start = 28.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text("设置", color = TingshuTextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(15.dp))
        Column(Modifier.padding(horizontal = 15.dp)) {
            SettingsEntry(
                title = "我的书源",
                icon = Icons.Default.Source,
                onClick = { navController.navigate("source-management") },
            )
            SettingsEntry(
                title = "听书设置",
                icon = Icons.AutoMirrored.Filled.MenuBook,
                onClick = { navController.navigate("listening-settings") },
            )
        }
    }
}

@Composable
private fun SettingsEntry(title: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(55.dp).background(Color.White).clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFF909090), modifier = Modifier.height(20.dp))
        Text(
            title,
            color = TingshuTextPrimary,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f).padding(start = 15.dp),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TingshuTextDisabled,
            modifier = Modifier.height(13.dp),
        )
    }
}
