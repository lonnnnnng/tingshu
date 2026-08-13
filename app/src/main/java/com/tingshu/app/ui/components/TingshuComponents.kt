package com.tingshu.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.tingshu.app.ui.theme.TingshuDivider
import com.tingshu.app.ui.theme.TingshuOrange
import com.tingshu.app.ui.theme.TingshuText

/** @author long */
@Composable
fun TingshuBottomBarItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(45.dp)
            .clickable(onClick = onClick)
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) TingshuOrange else TingshuText,
            modifier = Modifier.height(22.dp),
        )
        Text(
            text = label,
            color = TingshuText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 14.sp,
        )
    }
}

@Composable
fun TingshuSectionTitle(title: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = title, color = Color(0xFF333333), fontSize = 18.sp)
        Box(
            modifier = Modifier
                .padding(start = 9.dp, top = 3.dp)
                .background(TingshuOrange)
                .height(2.dp)
                .fillMaxWidth(0.05f),
        )
    }
}

@Composable
fun ThinDivider() {
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(TingshuDivider))
}
