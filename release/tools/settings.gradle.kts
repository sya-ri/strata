pluginManagement {
    repositories {
        // Reuse the product's Central metadata for the plugin classpath instead of revalidating through the portal.
        mavenCentral {
            content {
                includeGroup("com.google.code.gson")
                includeGroup("com.google.errorprone")
            }
        }
        gradlePluginPortal()
    }
}

rootProject.name = "strata-release-tools"

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../../gradle/libs.versions.toml")) }
    }
}
