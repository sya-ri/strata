import org.gradle.api.tasks.testing.Test

plugins {
    `java-library`
    alias(libs.plugins.fabricLoom)
}

apply(from = rootProject.file("runtime/minecraft-fabric-publication.gradle.kts"))

tasks.withType<Test>().configureEach {
    // Use JOML's NIO path for world transforms on this binding without a JDK-internal backend.
    systemProperty("joml.nounsafe", "true")
    // The launcher explicitly selects the unsafe classifier for this release.
    jvmArgs("--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow")
}

dependencies {
    implementation(libs.fabric.api262)
    testImplementation(project(":runtime:remote"))
    minecraft(libs.minecraft262)
    compileOnly(libs.fabric.loader)
}
