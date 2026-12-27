package dev.s7a.strata.integration.docs

/**
 * Shares the Fabric dependency example across the installation guide, authoring skill and distribution pages.
 */
internal object FabricDependencyMarkdown {
    /**
     * Keeps the public API and the version-specific Modrinth runtime on the same Strata release.
     */
    internal fun render(releaseVersion: String): String =
        """Get the API from Maven Central and the versioned Mod from [Modrinth Maven](https://support.modrinth.com/en/articles/8801191-modrinth-maven).
Replace `<minecraft-version>` with the exact game version.
For [Minecraft 26.1 and later](https://www.fabricmc.net/2026/03/14/261.html), use the following setup.

```kotlin
repositories {
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") }
        filter { includeModule("maven.modrinth", "strata-ui") }
    }
}

dependencies {
    compileOnly("dev.s7a.strata:strata-api:$releaseVersion")
    runtimeOnly("maven.modrinth:strata-ui:$releaseVersion+mc<minecraft-version>")
    runtimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    runtimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
}
```

For Minecraft 1.20 through 1.21.11 with remapping Loom, keep the repositories above and use this dependencies block instead.
[Loom removes nested JAR declarations during remapping](https://docs.fabricmc.net/develop/loom/).
The three `localRuntime` dependencies supply all six shared Strata libraries for development without adding them to your Mod's published dependencies.

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-api:$releaseVersion")
    modRuntimeOnly("maven.modrinth:strata-ui:$releaseVersion+mc<minecraft-version>")
    modRuntimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    modRuntimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
    localRuntime("dev.s7a.strata:strata-runtime-minecraft-fonts-lwjgl:$releaseVersion")
    localRuntime("dev.s7a.strata:strata-runtime-headless:$releaseVersion")
    localRuntime("dev.s7a.strata:strata-runtime-remote:$releaseVersion")
}
```

When upgrading from 0.4.2 or earlier, replace the old `dev.s7a.strata` Fabric runtime dependency with this one.
Keep existing Fabric API and Fabric Language Kotlin dependencies if your Mod already declares them."""
}
