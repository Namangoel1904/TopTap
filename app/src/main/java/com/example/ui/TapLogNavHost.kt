package com.example.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.DetailScreen
import com.example.ui.screens.DigestScreen
import com.example.ui.screens.FeedScreen
import com.example.ui.screens.SettingsScreen

object TapLogRoutes {
    const val ROUTE_FEED = "feed"
    const val ROUTE_DETAIL = "detail/{entryId}"
    const val ROUTE_DIGEST = "digest"
    const val ROUTE_SETTINGS = "settings"

    fun detailRoute(entryId: Long): String = "detail/$entryId"
}

@Composable
fun TapLogNavHost(viewModel: TapLogViewModel) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = TapLogRoutes.ROUTE_FEED
    ) {
        composable(TapLogRoutes.ROUTE_FEED) {
            FeedScreen(
                viewModel = viewModel,
                onEntryClick = { entryId ->
                    navController.navigate(TapLogRoutes.detailRoute(entryId))
                },
                onOpenDigest = {
                    navController.navigate(TapLogRoutes.ROUTE_DIGEST)
                },
                onOpenSettings = {
                    navController.navigate(TapLogRoutes.ROUTE_SETTINGS)
                }
            )
        }

        composable(
            route = TapLogRoutes.ROUTE_DETAIL,
            arguments = listOf(navArgument("entryId") { type = NavType.LongType })
        ) { backStackEntry ->
            val entryId = backStackEntry.arguments?.getLong("entryId") ?: -1L
            DetailScreen(
                entryId = entryId,
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(TapLogRoutes.ROUTE_DIGEST) {
            DigestScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onEntryClick = { entryId ->
                    navController.navigate(TapLogRoutes.detailRoute(entryId))
                }
            )
        }

        composable(TapLogRoutes.ROUTE_SETTINGS) {
            SettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
