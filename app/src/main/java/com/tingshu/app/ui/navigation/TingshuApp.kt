package com.tingshu.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tingshu.app.ui.shelf.ShelfScreen
import com.tingshu.app.ui.search.SearchScreen
import com.tingshu.app.ui.settings.SettingsScreen

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Shelf("shelf", "书架", Icons.Default.Book),
    Search("search", "发现", Icons.Default.Search),
    Settings("settings", "设置", Icons.Default.Settings),
}

@Composable
fun TingshuApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Tab.Shelf.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Tab.Shelf.route) { ShelfScreen(navController) }
            composable(Tab.Search.route) { SearchScreen(navController) }
            composable(Tab.Settings.route) { SettingsScreen() }
            composable("detail") {
                com.tingshu.app.ui.detail.DetailScreen(NavState.detailUrl, navController)
            }
            composable("player") {
                com.tingshu.app.ui.player.PlayerScreen(navController)
            }
        }
    }
}
