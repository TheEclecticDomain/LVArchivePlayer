pluginManagement {
    repositories {
        google()
        mavenCentral()
        maven(url = "https://repository-cdn.liferay.com/nexus/content/repositories/public")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven(url = "https://repository-cdn.liferay.com/nexus/content/repositories/public")
    }
}
rootProject.name = "LVArchivePlayer"
include(":app")
