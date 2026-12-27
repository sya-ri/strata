package dev.s7a.strata.integration.docs

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Keeps the compiled example in the README and release-specific dependencies in the installation guide.
 */
internal object StrataReadmeMarkdown {
    /**
     * Embeds the same opening example used by the public skill and distribution pages.
     */
    internal fun render(
        projectRoot: Path,
        openExample: String,
    ): String =
        replaceGeneratedRegion(
            Files.readString(projectRoot.resolve(StrataGeneratedDocument.Readme.relativePath), StandardCharsets.UTF_8),
            "api-open-example",
            "```kotlin\n$openExample\n```",
        )

    /**
     * Updates only the version-dependent parts of the guide, preserving the surrounding instructions.
     */
    internal fun installation(
        projectRoot: Path,
        releaseVersion: String,
    ): String {
        val guide = Files.readString(projectRoot.resolve(StrataGeneratedDocument.Installation.relativePath), StandardCharsets.UTF_8)
        val fabric = replaceGeneratedRegion(guide, "installation", FabricDependencyMarkdown.render(releaseVersion))
        val manifest = replaceGeneratedRegion(fabric, "manifest", fabricManifest(releaseVersion))
        return replaceGeneratedRegion(manifest, "plugins", pluginDependencies(releaseVersion))
    }

    private fun fabricManifest(releaseVersion: String): String =
        """```json
{
  "depends": {
    "strata": ">=$releaseVersion"
  }
}
```"""

    private fun pluginDependencies(releaseVersion: String): String =
        """| Platform | Plugin JAR | Compile dependency |
| --- | --- | --- |
| [Paper / Folia](paper.md) | `strata-runtime-paper-$releaseVersion-plugin.jar` | `dev.s7a.strata:strata-paper-api:$releaseVersion` |
| [Velocity](velocity.md) | `strata-runtime-velocity-$releaseVersion-plugin.jar` | `dev.s7a.strata:strata-velocity-api:$releaseVersion` |

Add these repositories to your plugin's `build.gradle.kts`.

```kotlin
repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}
```

Choose one dependency block and substitute the API version for your target server or proxy.

**Paper or Folia**

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-paper-api:$releaseVersion")
    compileOnly("io.papermc.paper:paper-api:<paper-api-version>")
}
```

**Velocity**

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-velocity-api:$releaseVersion")
    compileOnly("com.velocitypowered:velocity-api:<velocity-api-version>")
}
```"""

    private fun replaceGeneratedRegion(
        document: String,
        name: String,
        content: String,
    ): String {
        val begin = "<!-- strata-$name:start -->"
        val end = "<!-- strata-$name:end -->"
        require(document.split(begin).size == 2 && document.split(end).size == 2) {
            "Expected exactly one strata-$name marker pair."
        }
        val beginIndex = document.indexOf(begin)
        val endIndex = document.indexOf(end)
        require(beginIndex < endIndex) { "The strata-$name markers are out of order." }
        return document.substring(0, beginIndex + begin.length) + "\n$content\n" + document.substring(endIndex)
    }
}
