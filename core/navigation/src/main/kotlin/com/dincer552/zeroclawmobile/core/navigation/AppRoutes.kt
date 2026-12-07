package com.dincer552.zeroclawmobile.core.navigation

object AppRoutes {
    const val Welcome = "welcome"
    const val Onboarding = "onboarding"
    const val Setup = "setup"
    const val Configuration = "configuration"
    const val Chat = "chat"
    const val Tasks = "tasks"
    const val Server = "server"

    val primaryRoutes = listOf(Setup, Configuration, Chat, Tasks, Server)
    val allRoutes = listOf(Welcome, Onboarding) + primaryRoutes
}

data class NavigationItem(
    val route: String,
    val label: String,
)

val PrimaryNavigationItems = listOf(
    NavigationItem(AppRoutes.Setup, "Setup"),
    NavigationItem(AppRoutes.Configuration, "Provider"),
    NavigationItem(AppRoutes.Chat, "Chat"),
    NavigationItem(AppRoutes.Tasks, "Tasks"),
    NavigationItem(AppRoutes.Server, "Server"),
)
