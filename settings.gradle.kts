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

rootProject.name = "Rainium"
include(":app", ":core:address", ":core:android", ":core:browser", ":engine:chromium")
include(":core:search", ":data:local", ":core:design", ":feature:search")
include(":shell", ":feature:player", ":feature:downloads", ":feature:documents")
include(":feature:scanner")
