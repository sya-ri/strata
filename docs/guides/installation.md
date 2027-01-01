# Install Strata

Players need the [Fabric client setup](#prepare-the-client) to see Strata screens, even on Paper, Folia or Velocity.
If you're building a Mod or plugin, also [choose a host](#choose-a-host) for your UI.

For a browser or a JVM test, skip the Minecraft installation and follow the [Web](web.md) or [headless](headless.md) guide.

## Prepare the client

1. Find your exact Minecraft version and Java requirement in the [compatibility table](../reference/compatibility.md).
2. Download **one** matching Strata Fabric Mod from [Modrinth](https://modrinth.com/mod/strata-ui), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/strata-ui) or [GitHub Releases](https://github.com/sya-ri/strata/releases).
   If you're joining a server that uses Strata, match its Strata release.
3. Put the Mod in the client's `mods` directory with Fabric API and Fabric Language Kotlin.
   Launch the Fabric profile.

## Choose a host

The host runs your button handlers.
A local preferences dialog can run in the client Mod.
A shop that spends a player's balance belongs on the server that owns the balance.

| Your project | What to install on the host | What to compile against |
| --- | --- | --- |
| [Fabric client Mod](#fabric-client-and-server) | The client Mod and its dependencies | `strata-api` for ordinary UI definitions |
| [Fabric server Mod](#fabric-client-and-server) | The same Strata Mod and dependencies on the server | `strata-api` and the matching Fabric runtime for server entry points |
| [Paper or Folia plugin](#paper-folia-and-velocity) | The Strata Paper plugin | `strata-paper-api` and the Paper API |
| [Velocity plugin](#paper-folia-and-velocity) | The Strata Velocity plugin on the proxy | `strata-velocity-api` and the Velocity API |

Use the same Strata release for the client, the host and your compile dependencies.
The examples below use this checkout's release version.
If you use another release, open its tag before copying the build configuration.

## Fabric client and server

For a Fabric server, install Strata, Fabric API and Fabric Language Kotlin in the server's `mods` directory as well.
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
    compileOnly("dev.s7a.strata:strata-api:0.5.0")
    runtimeOnly("maven.modrinth:strata-ui:0.5.0+mc<minecraft-version>")
    runtimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    runtimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
}
```

For Minecraft 1.20 through 1.21.11 with remapping Loom, keep the repositories above and use this dependencies block instead.
[Loom removes nested JAR declarations during remapping](https://docs.fabricmc.net/develop/loom/).
The three `localRuntime` dependencies supply all six shared Strata libraries for development without adding them to your Mod's published dependencies.

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-api:0.5.0")
    modRuntimeOnly("maven.modrinth:strata-ui:0.5.0+mc<minecraft-version>")
    modRuntimeOnly("net.fabricmc:fabric-language-kotlin:<compatible-version>")
    modRuntimeOnly("net.fabricmc.fabric-api:fabric-api:<compatible-version>")
    localRuntime("dev.s7a.strata:strata-runtime-minecraft-fonts-lwjgl:0.5.0")
    localRuntime("dev.s7a.strata:strata-runtime-headless:0.5.0")
    localRuntime("dev.s7a.strata:strata-runtime-remote:0.5.0")
}
```

When upgrading from 0.4.2 or earlier, replace the old `dev.s7a.strata` Fabric runtime dependency with this one.
Keep existing Fabric API and Fabric Language Kotlin dependencies if your Mod already declares them.
<!-- strata-installation:end -->

Add the `strata` entry to the existing `depends` object in `fabric.mod.json`.

<!-- strata-manifest:start -->
```json
{
  "depends": {
    "strata": ">=0.5.0"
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
On a Fabric server, check [player readiness](fabric-server.md#readiness-extensions-and-lifecycle) before opening a screen.

## Paper, Folia, and Velocity

Download the JAR for the host that opens the UI from [GitHub Releases](https://github.com/sya-ri/strata/releases) or [Hangar](https://hangar.papermc.io/sya-ri/Strata) and put it in the host's `plugins` directory.
If Velocity opens the UI, the backend needs Strata only if it also opens screens.
For releases after 0.4.2, switch any installer that fetched the `plugin` classifier from Maven Central to the matching release asset.

<!-- strata-plugins:start -->
| Platform | Plugin JAR | Compile dependency |
| --- | --- | --- |
| [Paper / Folia](paper.md) | `strata-runtime-paper-0.5.0-plugin.jar` | `dev.s7a.strata:strata-paper-api:0.5.0` |
| [Velocity](velocity.md) | `strata-runtime-velocity-0.5.0-plugin.jar` | `dev.s7a.strata:strata-velocity-api:0.5.0` |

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
    compileOnly("dev.s7a.strata:strata-paper-api:0.5.0")
    compileOnly("io.papermc.paper:paper-api:<paper-api-version>")
}
```

**Velocity**

```kotlin
dependencies {
    compileOnly("dev.s7a.strata:strata-velocity-api:0.5.0")
    compileOnly("com.velocitypowered:velocity-api:<velocity-api-version>")
}
```
<!-- strata-plugins:end -->

Declare the dependency in your plugin metadata so Strata loads first.
Leave Strata out of your plugin JAR.

On Paper and Folia, add `depend: [Strata]` to [`plugin.yml`](../../examples/paper/src/main/resources/plugin.yml).
Folia also needs `folia-supported: true`.
The [Paper example](../../examples/paper/build.gradle.kts) shows the build configuration for both.

On Velocity, declare `strata` as a required plugin in [`velocity-plugin.json`](../../examples/velocity/src/main/resources/velocity-plugin.json), as in the [Velocity example](../../examples/velocity/build.gradle.kts).

## Check the installation

For a local screen, call [`openMenu()`](../../README.md#open-a-screen) on the Minecraft client thread.
Press Enter to activate **Back to game** and close the menu.

For a Fabric server, open the [server counter](fabric-server.md#definitions-and-ownership) and press **Increment**.
The label should change from **Count: 0** to **Count: 1**.

For a plugin, install the example from a matching checkout and connect as a player.
Run `/strata-demo` with the [Paper or Folia example](paper.md#try-the-example-plugin) or `/strata-proxy-demo` with the [Velocity example](velocity.md#try-the-example-plugin).
In either screen, change **Player** to **Alex** and press **Count: 0**.
You should see **Hello, Alex.** and **Count: 1**.

If a player can connect but the host cannot open a screen, check the client's installed Mods and the host's [connection and readiness events](../reference/platform-events.md).
If a Fabric extension fails to resolve at compile time, check that the runtime is on the compile classpath and that the chosen release contains the extension.
For a build from source, [publish the matching candidate artifacts locally](../development/build.md#packaging-and-publication-checks).

## Install the authoring skill

The optional [Strata skill](../../skills/strata/SKILL.md) gives an AI editor screen design guidance and examples checked against the API.
Preview the instructions with GitHub CLI.

```sh
gh skill preview sya-ri/strata skills/strata
```

Run the Skills CLI in your project to install it.

```sh
npx skills add sya-ri/strata --skill strata
```
