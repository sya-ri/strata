package dev.s7a.strata.integration.docs

/**
 * Shares the Fabric dependency example across the README, authoring skill and distribution pages.
 */
internal object FabricDependencyMarkdown {
    /**
     * Keeps the public API and the version-specific Modrinth runtime on the same Strata release.
     */
    internal fun render(releaseVersion: String): String =
        """Get the API from Maven Central and the runtime from [Modrinth Maven](https://support.modrinth.com/en/articles/8801191-modrinth-maven).
Replace `<minecraft-version>` with the exact game version.
Use `runtimeOnly` for [Minecraft 26.1 and later](https://www.fabricmc.net/2026/03/14/261.html).
On earlier targets with remapping Loom, change all three runtime entries to `modRuntimeOnly`.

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

When upgrading from 0.4.2 or earlier, replace the old `dev.s7a.strata` Fabric runtime dependency with this one.
Keep existing Fabric API and Fabric Language Kotlin dependencies if your Mod already declares them."""
}
