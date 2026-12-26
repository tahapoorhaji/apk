pluginManagement {
    repositories {
        google()
        maven {
            name = "GoogleCloudMavenCentralMirrorEU"
            url = uri("https://maven-central-eu.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        maven {
            name = "GoogleCloudMavenCentralMirrorEU"
            url = uri("https://maven-central-eu.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        flatDir {
            dirs("app/libs")
        }
    }
}

rootProject.name = "Nava"
include(":app")
