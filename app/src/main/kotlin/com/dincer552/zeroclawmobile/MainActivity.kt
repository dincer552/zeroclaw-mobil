package com.dincer552.zeroclawmobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dincer552.zeroclawmobile.core.designsystem.ZeroClawTheme
import com.dincer552.zeroclawmobile.core.designsystem.ConnectionStatus
import com.dincer552.zeroclawmobile.core.navigation.AppRoutes
import com.dincer552.zeroclawmobile.core.navigation.PrimaryNavigationItems
import com.dincer552.zeroclawmobile.feature.chat.ChatScreen
import com.dincer552.zeroclawmobile.feature.configuration.ConfigurationScreen
import com.dincer552.zeroclawmobile.feature.onboarding.OnboardingScreen
import com.dincer552.zeroclawmobile.feature.server.ServerScreen
import com.dincer552.zeroclawmobile.feature.setup.SetupOverviewScreen
import com.dincer552.zeroclawmobile.feature.tasks.TasksScreen
import com.dincer552.zeroclawmobile.feature.onboarding.WelcomeScreen

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.dincer552.zeroclawmobile.core.ssh.SshAppContainer.initialize(this.applicationContext)
        setContent {
            ZeroClawTheme {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val destination = backStackEntry?.destination
                val currentRoute = destination?.route
                val showNavigation = currentRoute != null && currentRoute in AppRoutes.primaryRoutes

                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    text = "ZeroClaw Mobile",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            },
                            actions = {
                                ConnectionStatus(
                                    label = "Not connected",
                                    connected = false,
                                    modifier = Modifier.padding(end = 16.dp),
                                )
                            },
                        )
                    },
                    bottomBar = {
                        if (showNavigation) {
                            NavigationBar {
                                PrimaryNavigationItems.forEach { item ->
                                    val icon = when (item.route) {
                                        AppRoutes.Setup -> Icons.Default.Home
                                        AppRoutes.Configuration -> Icons.Default.Settings
                                        AppRoutes.Chat -> Icons.Default.Send
                                        AppRoutes.Tasks -> Icons.Default.List
                                        else -> Icons.Default.Info
                                    }
                                    NavigationBarItem(
                                        selected = destination?.hierarchy?.any { it.route == item.route } == true,
                                        onClick = {
                                            navController.navigate(item.route) {
                                                launchSingleTop = true
                                                restoreState = true
                                                popUpTo(AppRoutes.Setup) { saveState = true }
                                            }
                                        },
                                        icon = { Icon(icon, contentDescription = null) },
                                        label = { Text(item.label) },
                                    )
                                }
                            }
                        }
                    },
                ) { contentPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.Welcome,
                        modifier = Modifier.padding(contentPadding),
                    ) {
                        composable(AppRoutes.Welcome) {
                            WelcomeScreen(
                                onStartSetup = { navController.navigate(AppRoutes.Onboarding) },
                            )
                        }
                        composable(AppRoutes.Onboarding) {
                            OnboardingScreen(
                                onContinue = {
                                    navController.navigate(AppRoutes.Setup) {
                                        popUpTo(AppRoutes.Welcome) { inclusive = true }
                                    }
                                },
                            )
                        }
                        composable(AppRoutes.Setup) {
                            SetupOverviewScreen(
                                onConfigureProvider = {
                                    navController.navigate(AppRoutes.Configuration)
                                },
                                onEditConnection = {
                                    navController.navigate(AppRoutes.Onboarding)
                                },
                            )
                        }
                        composable(AppRoutes.Configuration) {
                            ConfigurationScreen()
                        }
                        composable(AppRoutes.Chat) {
                            ChatScreen(
                                onOpenHistory = {
                                    navController.navigate(AppRoutes.Tasks)
                                },
                            )
                        }
                        composable(AppRoutes.Tasks) {
                            TasksScreen()
                        }
                        composable(AppRoutes.Server) {
                            ServerScreen(
                                onAddServer = {
                                    navController.navigate(AppRoutes.Onboarding)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
