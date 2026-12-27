# Install Strata

Choose the place where the player's actions should run.
For example, a local preferences dialog can run in the client Mod.
A shop that spends a player's balance belongs on the server that owns the balance.

| Your project | What to install on the host | What to compile against |
| --- | --- | --- |
| [Fabric client Mod](#fabric-client-and-server) | The client Mod and its dependencies | `strata-api` for ordinary UI definitions |
| [Fabric server Mod](#fabric-client-and-server) | The same Strata Mod and dependencies on the server | `strata-api` and the matching Fabric runtime for server entry points |
| [Paper or Folia plugin](#paper-folia-and-velocity) | The Strata Paper plugin | `strata-paper-api` and the Paper API |
| [Velocity plugin](#paper-folia-and-velocity) | The Strata Velocity plugin on the proxy | `strata-velocity-api` and the Velocity API |

For a browser or a JVM test, skip the Minecraft installation and follow the [Web](web.md) or [headless](headless.md) guide.

## Prepare the client

1. Find the player's exact Minecraft version and Java requirement in the [compatibility table](../reference/compatibility.md).
2. Download **one** matching Strata Fabric Mod from [Modrinth](https://modrinth.com/mod/strata-ui), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/strata-ui) or [GitHub Releases](https://github.com/sya-ri/strata/releases).
3. Put it in the client's `mods` directory with Fabric API and Fabric Language Kotlin. Launch the Fabric profile.

Every player who will see the interface needs this client setup, including players on Paper, Folia or Velocity.
Use the same Strata release for the client, the host and your compile dependencies.
The examples below use this checkout's release version.
If you use another release, open its tag before copying the build configuration.

## Fabric client and server

Add the repositories and dependencies to your Mod's `build.gradle.kts`.
Replace each `<compatible-version>` with the version used by your Fabric project.

<!-- strata-installation:start -->
Get the API from Maven Central and the versioned Mod from [Modrinth Maven](https://support.modrinth.com/en/articles/8801191-modrinth-maven).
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
    compileOnly("dev.s7a.strata:strata-api:0.4.2")
    runtimeOnly("maven.modrinth:strata-ui:0.4.2+mc<minecraft-version>")
    runtimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    runtimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
}
```

For Minecraft 1.20 through 1.21.11 with remapping Loom, keep the repositories above and use this dependencies block instead.
[Loom removes nested JAR declarations during remapping](https://docs.fabricmc.net/develop/loom/).
The three `localRuntime` dependencies supply all six shared Strata libraries for development without adding them to your Mod's published dependencies.

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-api:0.4.2")
    modRuntimeOnly("maven.modrinth:strata-ui:0.4.2+mc<minecraft-version>")
    modRuntimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    modRuntimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
    localRuntime("dev.s7a.strata:strata-runtime-minecraft-fonts-lwjgl:0.4.2")
    localRuntime("dev.s7a.strata:strata-runtime-headless:0.4.2")
    localRuntime("dev.s7a.strata:strata-runtime-remote:0.4.2")
}
```

When upgrading from 0.4.2 or earlier, replace the old `dev.s7a.strata` Fabric runtime dependency with this one.
Keep existing Fabric API and Fabric Language Kotlin dependencies if your Mod already declares them.
<!-- strata-installation:end -->

Declare Strata in the `depends` object of your `fabric.mod.json`.
Merge the entry into your existing manifest.

<!-- strata-manifest:start -->
```json
{
  "depends": {
    "strata": ">=0.4.2"
  }
}
```
<!-- strata-manifest:end -->

For an ordinary client screen, call [`UiDefinition.open()`](../../README.md#open-a-screen) on the Minecraft client thread.
The Mod supplies the presenter at runtime.

A Fabric server Mod also needs the runtime's platform entry points at compile time.
The same rule applies to a client Mod using [world displays](world-displays.md) in builds that include that extension.
Add the same Modrinth coordinate to `compileOnly` on unobfuscated targets or `modCompileOnly` on remapped targets.
Keep the runtime dependency for local launches and leave Strata out of your Mod JAR.
On a Fabric server, install the same three Mods as on the client, then check [player readiness](fabric-server.md#readiness-extensions-and-lifecycle) before opening a screen.

## Paper, Folia, and Velocity

For releases after 0.4.2, switch any installer that fetched the `plugin` classifier from Maven Central to the matching release asset.
Place the plugin JAR from [GitHub Releases](https://github.com/sya-ri/strata/releases) or [Hangar](https://hangar.papermc.io/sya-ri/Strata) in the host's `plugins` directory.
Choose the row for the host that opens the UI.
A Velocity-owned screen needs no Strata plugin on the backend unless the backend also opens screens.

<!-- strata-plugins:start -->
| Platform | Plugin JAR | Compile dependency |
| --- | --- | --- |
| [Paper / Folia](paper.md) | `strata-runtime-paper-0.4.2-plugin.jar` | `dev.s7a.strata:strata-paper-api:0.4.2` |
| [Velocity](velocity.md) | `strata-runtime-velocity-0.4.2-plugin.jar` | `dev.s7a.strata:strata-velocity-api:0.4.2` |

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
    compileOnly("dev.s7a.strata:strata-paper-api:0.4.2")
    compileOnly("io.papermc.paper:paper-api:<paper-api-version>")
}
```

**Velocity**

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-velocity-api:0.4.2")
    compileOnly("com.velocitypowered:velocity-api:<velocity-api-version>")
}
```
<!-- strata-plugins:end -->

Declare the dependency in your plugin metadata so Strata loads first.
Leave Strata out of your plugin JAR.

- **Paper and Folia** — Add `depend: [Strata]` to `plugin.yml`. On Folia also set `folia-supported: true`. See the [example project](../../examples/paper/build.gradle.kts) and its [descriptor](../../examples/paper/src/main/resources/plugin.yml).
- **Velocity** — Declare a required dependency on plugin ID `strata`. See the [example project](../../examples/velocity/build.gradle.kts) and its [descriptor](../../examples/velocity/src/main/resources/velocity-plugin.json).

## Check the installation

Run the example for [Paper and Folia](paper.md#try-the-example-plugin) or [Velocity](velocity.md#try-the-example-plugin) from a matching checkout.
For Fabric, start with the [client confirmation screen](../../README.md#open-a-screen) or the [server counter](fabric-server.md#definitions-and-ownership).

If a player can connect but the host cannot open a screen, check the client's installed Mods and the host's [connection and readiness events](../reference/platform-events.md).
If a Fabric extension fails to resolve at compile time, check that the runtime is on the compile classpath and that the chosen release contains the extension.
For a build from source, [publish the matching candidate artifacts locally](../development/build.md#packaging-and-publication-checks).

## Install the authoring skill

The [Strata skill](../../skills/strata/SKILL.md) gives an AI editor screen design guidance and examples checked against the API.
Preview the instructions with GitHub CLI.

```sh
gh skill preview sya-ri/strata skills/strata
```

To install the skill with the Skills CLI, run the following command in the project that uses Strata.

```sh
npx skills add sya-ri/strata --skill strata
```
