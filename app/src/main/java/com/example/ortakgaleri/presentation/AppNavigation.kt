package com.example.ortakgaleri.presentation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ortakgaleri.presentation.entry.EntryScreen
import com.example.ortakgaleri.presentation.event.EventScreen
import com.example.ortakgaleri.presentation.gallery.GalleryScreen
import com.example.ortakgaleri.presentation.gallery.TransferScreen

/** Navigation routes for the demo flows. */
object AppRoutes {
    const val ENTRY = "entry"
    const val GALLERY = "gallery"
    const val EVENT = "event"
    const val TRANSFER = "transfer"
}

/**
 * App NavHost:
 *  - [AppRoutes.ENTRY]    admin/guest sign-in; the app starts here (flow 4)
 *  - [AppRoutes.GALLERY]  folders list/detail/sub-album/media add (flow 1)
 *  - [AppRoutes.EVENT]    event start + six-digit code + countdown (flow 2)
 *  - [AppRoutes.TRANSFER] pick -> upload -> second-session visibility -> download original (flow 3)
 */
@Composable
fun AppNavigation(
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = AppRoutes.ENTRY,
    ) {
        composable(AppRoutes.ENTRY) {
            EntryScreen(
                onSignedIn = {
                    navController.navigate(AppRoutes.GALLERY) {
                        popUpTo(AppRoutes.ENTRY) { inclusive = true }
                    }
                },
            )
        }
        composable(AppRoutes.GALLERY) {
            GalleryScreen(
                onOpenEvent = { navController.navigate(AppRoutes.EVENT) },
                onOpenTransfer = { navController.navigate(AppRoutes.TRANSFER) },
                onSignedOut = {
                    navController.navigate(AppRoutes.ENTRY) {
                        popUpTo(AppRoutes.GALLERY) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(AppRoutes.EVENT) {
            EventScreen(onBack = { navController.popBackStack() })
        }
        composable(AppRoutes.TRANSFER) {
            TransferScreen(onBack = { navController.popBackStack() })
        }
    }
}
