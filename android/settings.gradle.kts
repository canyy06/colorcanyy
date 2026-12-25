pluginManagement {
    repositories {
        google()
        mavenCentral()
        // the plugin that lists the licences is only there, and nothing else may come from there
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter { includeGroupAndSubgroups("com.mikepenz.aboutlibraries.plugin") }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ColorCanyy"
include(":app")
