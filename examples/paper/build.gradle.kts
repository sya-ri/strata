group = "dev.s7a.strata.examples"

kotlin.sourceSets.named("main") { kotlin.srcDir("src/shared/kotlin") }

dependencies {
    compileOnly(project(":paper-api"))
    compileOnly(libs.paper.api)
    // The companion client extension example registers native factories through the transport SPI.
    compileOnly(project(":runtime:remote"))
    testImplementation(project(":runtime:remote"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val pluginVersion = project.version.toString()

tasks.processResources {
    inputs.property("version", pluginVersion)
    filesMatching("plugin.yml") { expand("version" to pluginVersion) }
}
