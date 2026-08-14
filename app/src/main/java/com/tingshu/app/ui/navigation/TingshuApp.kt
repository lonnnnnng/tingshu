package com.tingshu.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tingshu.app.ui.components.ThinDivider
import com.tingshu.app.ui.components.TingshuBottomBarItem
import com.tingshu.app.ui.discovery.DiscoveryScreen
import com.tingshu.app.ui.player.PlayerScreen
import com.tingshu.app.ui.player.PlayerViewModel
import com.tingshu.app.ui.search.SearchScreen
import com.tingshu.app.ui.settings.ListeningSettingsScreen
import com.tingshu.app.ui.settings.SettingsScreen
import com.tingshu.app.ui.settings.SourceManagementScreen
import com.tingshu.app.ui.shelf.ShelfScreen
import com.tingshu.app.ui.theme.TingshuOrange

enum class Tab(val route: String, val label: String, val selectedIcon: Int, val unselectedIcon: Int) {
    Discovery("discovery", "发现", com.tingshu.app.R.drawable.ic_tabbar_home_h, com.tingshu.app.R.drawable.ic_tabbar_home_n),
    Shelf("shelf", "书架", com.tingshu.app.R.drawable.ic_tabbar_collect_h, com.tingshu.app.R.drawable.ic_tabbar_collect_n),
    Settings("settings", "设置", com.tingshu.app.R.drawable.ic_tabbar_more_h, com.tingshu.app.R.drawable.ic_tabbar_more_n),
}

@Composable
fun TingshuApp(playerViewModel: PlayerViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val playlist by playerViewModel.playlist.collectAsState()
    val topLevelRoutes = Tab.entries.map { it.route }.toSet()
    val showMainChrome = currentRoute in topLevelRoutes

    Scaffold(
        containerColor = Color.White,
        bottomBar = {
            if (showMainChrome) {
                androidx.compose.foundation.layout.Column(Modifier.background(Color.White)) {
                    ThinDivider()
                    Row(Modifier.fillMaxWidth().height(45.dp)) {
                        Tab.entries.forEach { tab ->
                            TingshuBottomBarItem(
                                label = tab.label,
                                icon = painterResource(if (currentRoute == tab.route) tab.selectedIcon else tab.unselectedIcon),
                                selected = currentRoute == tab.route,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (showMainChrome && playlist.isNotEmpty()) {
                FloatingActionButton(
                    onClick = { navController.navigate("player") },
                    containerColor = Color.White,
                    contentColor = TingshuOrange,
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = "打开播放器")
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Discovery.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Tab.Discovery.route) { DiscoveryScreen(navController) }
            composable(Tab.Shelf.route) { ShelfScreen(navController, playerViewModel) }
            composable(Tab.Settings.route) { SettingsScreen(navController) }
            composable("search") { SearchScreen(navController) }
            composable("source-management") { SourceManagementScreen(navController) }
            composable("listening-settings") { ListeningSettingsScreen(navController) }
            composable("detail") {
                com.tingshu.app.ui.detail.DetailScreen(navController, playerViewModel)
            }
            composable("player") { PlayerScreen(navController, playerViewModel) }
        }
    }
}
