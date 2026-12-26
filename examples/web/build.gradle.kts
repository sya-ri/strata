import org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode

// The demo and runtime share a short project name but must not share Gradle component coordinates.
group = "dev.s7a.strata.examples"

kotlin {
    js {
        compilerOptions {
            target.set("es2015")
            sourceMapEmbedSources.set(JsSourceMapEmbedMode.SOURCE_MAP_SOURCE_CONTENT_ALWAYS)
            sourceMapPrefix.set("webpack://strata/")
        }
        outputModuleName = "strata-web-demos"
        binaries.executable()
        browser {
            commonWebpackConfig {
                outputFileName = "app.js"
            }
        }
    }
    sourceSets {
        jsMain.dependencies {
            implementation(project(":runtime:web"))
            implementation(libs.kotlinx.browser)
        }
        jsTest.dependencies { implementation(libs.kotlin.test) }
    }
}
