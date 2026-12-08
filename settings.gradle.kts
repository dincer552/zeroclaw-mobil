pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ZeroClawMobile"

include(
    ":app",
    ":core:model",
    ":core:common",
    ":core:designsystem",
    ":core:navigation",
    ":core:security",
    ":core:ssh",
    ":core:installer",
    ":core:gateway",
    ":feature:onboarding",
    ":feature:setup",
    ":feature:configuration",
    ":feature:chat",
    ":feature:tasks",
    ":feature:server",
)
