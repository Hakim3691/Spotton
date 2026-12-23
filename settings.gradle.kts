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

rootProject.name = "Spotton"

include(
    ":app",
    ":core-domain",
    ":core-data",
    ":core-binance",
    ":core-ml",
    ":core-storage",
)
