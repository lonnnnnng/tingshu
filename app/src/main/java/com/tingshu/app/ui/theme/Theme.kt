package com.tingshu.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val TingshuOrange = Color(0xFFFFA000)
val TingshuTextPrimary = Color(0xFF333333)
val TingshuText = Color(0xFF5B5B5B)
val TingshuTextSecondary = Color(0xFF888888)
val TingshuTextDisabled = Color(0xFFB6B6B6)
val TingshuDivider = Color(0xFFF0F0F0)
val TingshuSettingBackground = Color(0xFFF6F6F6)
val TingshuPillBackground = Color(0xFFF2F3F5)

private val LightColors = lightColorScheme(
    primary = TingshuOrange,
    onPrimary = TingshuTextPrimary,
    secondary = Color(0xFFFFC107),
    background = Color.White,
    onBackground = TingshuTextPrimary,
    surface = Color.White,
    onSurface = TingshuTextPrimary,
    surfaceVariant = TingshuPillBackground,
    onSurfaceVariant = TingshuTextSecondary,
    outline = TingshuTextDisabled,
    outlineVariant = TingshuDivider,
)

@Composable
fun TingshuTheme(content: @Composable () -> Unit) {
    // 旧 App 只有固定浅色视觉；先保证截图还原，再单独设计深色主题。
    MaterialTheme(
        colorScheme = LightColors,
        typography = Typography(),
        content = content,
    )
}
