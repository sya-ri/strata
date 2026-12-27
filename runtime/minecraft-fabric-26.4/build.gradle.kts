import org.gradle.api.tasks.testing.Test

plugins {
    `java-library`
    alias(libs.plugins.fabricLoom)
}

apply(from = rootProject.file("runtime/minecraft-fabric-publication.gradle.kts"))

tasks.withType<Test>().configureEach {
    // Match the launcher's export so LWJGL can select its JDK backend instead of legacy sun.misc.Unsafe.
    jvmArgs("--enable-native-access=ALL-UNNAMED", "--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED")
}

dependencies {
    implementation(libs.fabric.api264)
    minecraft(libs.minecraft264)
    compileOnly(libs.fabric.loader264)
    testImplementation(project(":runtime:remote"))
}

loom {
    accessWidenerPath.set(file("src/main/resources/strata-sampled-gui.accesswidener"))
}
