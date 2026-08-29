package com.taichioikawa.ytdropperandroid.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.taichioikawa.ytdropperandroid.ui.history.HistoryScreen
import com.taichioikawa.ytdropperandroid.ui.home.HomeScreen
import com.taichioikawa.ytdropperandroid.ui.settings.SettingsScreen
import com.taichioikawa.ytdropperandroid.ui.update.AppUpdateHost

object Routes {
    const val HOME = "home"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
}

@Composable
fun AppNavHost(sharedUrls: List<String>) {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                sharedUrls = sharedUrls,
                onOpenHistory = { navController.navigate(Routes.HISTORY) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.HISTORY) {
            HistoryScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }

    // どの画面にいても更新ダイアログを出せるように重ねて配置する
    AppUpdateHost()
}
