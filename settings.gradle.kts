pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    // Google's mirror of Maven Central first: repo.maven.apache.org rate-limits shared
    // CI runner IPs (HTTP 429), which breaks dependency resolution mid-build.
    maven("https://maven-central.storage-download.googleapis.com/maven2") { name = "MavenCentralMirror" }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    // Same reason as above: hit the mirror before Maven Central itself.
    maven("https://maven-central.storage-download.googleapis.com/maven2") { name = "MavenCentralMirror" }
    mavenCentral()
    maven("https://jitpack.io") {
      content {
        includeGroupByRegex("com\\.github\\.adaptech-cz.*")
      }
    }
  }
}

rootProject.name = "Gawaya"

include(":app")
