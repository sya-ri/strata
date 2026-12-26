kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":runtime:core")) }
        webMain.dependencies {
            implementation(libs.kotlinx.browser)
            implementation(libs.kotlinx.coroutines.core)
        }
        webTest.dependencies { implementation(libs.kotlin.test) }
    }
}
