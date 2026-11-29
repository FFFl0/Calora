pluginManagement {
    repositories {
        google()
        maven("https://repo1.maven.org/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // RuStore Pay SDK.
        maven("https://nexus-external.rustore.ru/repository/maven-rustore-exposed") {
            content { includeGroupByRegex("ru\\.rustore.*"); includeGroupByRegex("ru\\.vk\\..*") }
        }
        // VK tracer (a RuStore Pay dependency): Maven Central serves its .aar files only
        // intermittently, so a verified copy is kept in the repository.
        maven(settingsDir.resolve("third_party/m2").toURI()) { content { includeGroup("ru.ok.tracer") } }
        google()
        maven("https://repo1.maven.org/maven2")
        mavenCentral()
    }
}
rootProject.name = "Calora"
include(":app")
