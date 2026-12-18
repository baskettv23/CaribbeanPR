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

rootProject.name = "CaribbeanPR"

include(
    ":app",
    ":core",
    ":player",
    ":iptv",
    ":tmdb",
    ":torbox",
    ":realdebrid",
    ":updater",
    ":addons",
    ":torrent",
)
