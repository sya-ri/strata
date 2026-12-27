import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import io.papermc.hangarpublishplugin.model.Platforms
import java.security.MessageDigest
import java.util.HexFormat
import java.util.UUID
import com.vanniktech.maven.publish.Checksum
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.KotlinMultiplatform
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.SourcesJar
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import dev.s7a.strata.gradle.fabric.CanvasVerification
import dev.s7a.strata.gradle.fabric.FabricClientTestOptions
import dev.s7a.strata.gradle.fabric.FabricClientResourceService
import dev.s7a.strata.gradle.fabric.FabricToolchainManifest
import dev.s7a.strata.gradle.performance.PublishedPerformanceInventory
import dev.s7a.strata.gradle.release.StrataReleaseExtension
import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import net.fabricmc.loom.LoomRepositoryPlugin.RepositoryManagementPlugin
import net.fabricmc.loom.api.LoomGradleExtensionAPI
import net.fabricmc.loom.task.AbstractRunTask
import net.fabricmc.loom.task.prod.ServerProductionRunTask
import net.fabricmc.loom.task.prod.ClientProductionRunTask
import net.fabricmc.loom.task.RemapJarTask
import org.gradle.api.JavaVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.Task
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.publish.tasks.GenerateModuleMetadata
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.build.event.BuildEventsListenerRegistry
import org.gradle.api.tasks.GradleBuild
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.jvm.tasks.ProcessResources
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.process.CommandLineArgumentProvider
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.plugins.ide.idea.model.IdeaModel
import org.jetbrains.dokka.gradle.DokkaExtension
import org.jetbrains.dokka.gradle.engine.plugins.DokkaVersioningPluginParameters
import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import javax.inject.Inject
import org.jetbrains.kotlin.gradle.dsl.abi.BinariesSource.MAVEN_PUBLICATIONS
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsTargetDsl
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootExtension
import org.jetbrains.kotlin.gradle.targets.web.yarn.BaseYarnRootExtension
import java.util.zip.ZipFile

plugins {
    base
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.detekt)
    alias(libs.plugins.kotlinter) apply false
    alias(libs.plugins.vanniktechMavenPublish) apply false
    alias(libs.plugins.dokka)
    alias(libs.plugins.dokkaJavadocPlugin) apply false
    alias(libs.plugins.fabricLoom) apply false
    alias(libs.plugins.fabricLoomRemap) apply false
    alias(libs.plugins.kover)
    id("dev.s7a.strata.release")
    alias(libs.plugins.hangarPublish)
}

group = "dev.s7a.strata"
version = "0.4.2"
providers.gradleProperty("strataLocalVersion").orNull?.let { version = it }

fun BaseYarnRootExtension.configureBrowserResolutions() {
    // The test runner's transitive ranges predate these upstream security fixes.
    resolution("diff", libs.versions.npm.diff.get())
    resolution("ws", libs.versions.npm.ws.get())
    // Karma itself still calls the legacy callback API. Limit the new exports to compatible consumers.
    resolution("**/mocha/glob", libs.versions.npm.glob.get())
    resolution("**/mocha/minimatch", libs.versions.npm.minimatch.get())
    resolution("**/karma-webpack/minimatch", libs.versions.npm.minimatch.get())
    resolution("serialize-javascript", libs.versions.npm.serialize.javascript.get())
}

// Settings already restrict the Ivy distribution repositories to the Node.js and Yarn modules.
plugins.withType<YarnPlugin> {
    extensions.configure<YarnRootEnvSpec> { downloadBaseUrl.unset() }
    extensions.configure<YarnRootExtension> { configureBrowserResolutions() }
}
plugins.withType<WasmYarnPlugin> {
    extensions.configure<WasmYarnRootEnvSpec> { downloadBaseUrl.unset() }
    extensions.configure<WasmYarnRootExtension> { configureBrowserResolutions() }
}

private val sourceRevision = providers.gradleProperty("strata.sourceRevision").getOrElse("master")
check(sourceRevision.matches(Regex("(?:master|v[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][0-9A-Za-z.-]+)?|[0-9a-f]{40})"))) {
    "strata.sourceRevision must be master, a release tag, or a full lowercase Git commit."
}
private val sourceCommit =
    providers
        .gradleProperty("strata.sourceCommit")
        .orElse(providers.environmentVariable("GITHUB_SHA"))
        .orElse(
            providers
                .exec {
                    workingDir(rootDir)
                    commandLine("git", "rev-parse", "HEAD")
                }.standardOutput.asText
                .map(String::trim),
        ).map { commit ->
            check(commit.matches(Regex("[0-9a-f]{40}"))) {
                "strata.sourceCommit must be the full lowercase Git commit that produced the documentation."
            }
            commit
        }

private data class MinecraftFabricTarget(
    val uiFamily: UiFamily,
    val worldFamily: WorldFamily,
    val version: String,
    val javaVersion: Int,
    val remapped: Boolean,
    val canvasFamily: CanvasFamily,
    val nativePacingFamily: NativePacingFamily,
    val sourceLinkPaths: List<String>,
    val graphicsContext: Boolean = false,
    val hudApi: HudApi = HudApi.Callback,
    val remoteNetworkFamily: RemoteNetworkFamily = RemoteNetworkFamily.StreamCodec,
    val paperDistribution: PaperDistribution = PaperDistribution.Available,
    val canvasTestExtraction: CanvasTestExtraction =
        when (canvasFamily) {
            CanvasFamily.OpenGlPlatformBuffers, CanvasFamily.OpenGlBuffers, CanvasFamily.OpenGlNonReloadableTextures, CanvasFamily.Blaze3dDirectTextures -> CanvasTestExtraction.Flush
            CanvasFamily.Blaze3dTextureViews -> CanvasTestExtraction.Buffered
            CanvasFamily.Blaze3dSamplers -> CanvasTestExtraction.BufferedPointer
            CanvasFamily.Blaze3dGuiExtractor, CanvasFamily.Blaze3dBindGroups, CanvasFamily.RenderPearl -> CanvasTestExtraction.GuiExtractor
        },
) {
    /** Gradle-owned lock service used to limit unrelated tasks that share mutable external resources. */
    abstract class ExclusiveTaskService : BuildService<BuildServiceParameters.None>

    /** Inject the supported task-completion registry without reaching into Gradle internals. */
    abstract class ClientTaskEvents {
        @get:Inject
        abstract val registry: BuildEventsListenerRegistry
    }

    val runtimeProjectPath: String = ":runtime:minecraft-fabric-$version"
    val integrationProjectPath: String = ":integration:minecraft-fabric-$version"
    val canvasSourcePaths: List<String> =
        (listOf("common") + canvasFamily.sourceRoots).map { suffix -> "runtime/shared/minecraft-fabric/canvas/$suffix" }
    val inputSourcePaths: List<String> = listOf("runtime/shared/minecraft-fabric/input/${if (canvasFamily == CanvasFamily.RenderPearl) "sdl" else "glfw"}")
    val uiInputSourcePath: String = "runtime/shared/minecraft-fabric/input/${if (uiFamily == UiFamily.ExtractHud) "gui-holder" else "screen-field"}"
    val hudSourcePath: String =
        "runtime/shared/minecraft-fabric/hud/" +
            when (hudApi) {
                HudApi.Callback -> "callback-gui-graphics"
                HudApi.Layer -> "layer-delta-tracker"
                HudApi.Registry ->
                    when {
                        uiFamily == UiFamily.Delta -> "registry-delta-tracker"
                        graphicsContext -> "registry-graphics"
                        else -> "registry-extractor"
                    }
            }
    val serverSourcePaths: List<String> =
        listOf("runtime/shared/minecraft-fabric/server/common") +
            if (remoteNetworkFamily == RemoteNetworkFamily.StreamCodec) emptyList() else listOf("runtime/shared/minecraft-fabric/server/buffer-networking")
    val networkingDirectionSourcePath: List<String> = if (remoteNetworkFamily == RemoteNetworkFamily.StreamCodec) listOf("runtime/shared/minecraft-fabric/transport/${if (remapped) "typed-directions" else "named-directions"}") else emptyList()
    private fun nativeApiPaths(): List<String> =
        buildList {
            if (graphicsContext.not()) {
                add("runtime/shared/minecraft-fabric/native/legacy")
                if (uiFamily == UiFamily.ExtractHud || uiFamily == UiFamily.ExtractGui) add("runtime/shared/minecraft-fabric/native/gui-extractor")
            }
        }

    val worldSourcePaths: List<String> =
        (listOf("common") + worldFamily.sourceRoots).map { "runtime/shared/minecraft-fabric/world/$it" }
    val allSourceLinkPaths: List<String> =
        (sourceLinkPaths + nativeApiPaths() + networkingDirectionSourcePath + canvasSourcePaths + inputSourcePaths + uiInputSourcePath + serverSourcePaths + hudSourcePath + worldSourcePaths + "runtime/shared/minecraft-fabric/transport/${remoteNetworkFamily.sourceRoot}").distinct()
    /** Independent vanilla carried-item context selected by the verified native framebuffer API. */
    val tooltipReferenceSourcePath: String =
        when (canvasFamily) {
            CanvasFamily.OpenGlPlatformBuffers, CanvasFamily.OpenGlBuffers, CanvasFamily.OpenGlNonReloadableTextures, CanvasFamily.Blaze3dDirectTextures -> "integration/shared/minecraft-fabric/canvas/tooltip-reference/pose-gui-graphics"
            CanvasFamily.Blaze3dTextureViews, CanvasFamily.Blaze3dSamplers -> "integration/shared/minecraft-fabric/canvas/tooltip-reference/stratum-gui-graphics"
            CanvasFamily.Blaze3dGuiExtractor, CanvasFamily.Blaze3dBindGroups, CanvasFamily.RenderPearl -> if (graphicsContext) "integration/shared/minecraft-fabric/canvas/tooltip-reference/graphics" else "integration/shared/minecraft-fabric/canvas/tooltip-reference/gui-extractor"
        }
    val canvasTestSourcePaths: List<String> =
        (if (canvasFamily == CanvasFamily.RenderPearl) emptyList() else listOf("integration/shared/minecraft-fabric/canvas/target/blaze3d")) +
            canvasTestExtraction.sourceRoots.map { "integration/shared/minecraft-fabric/canvas/extraction/$it" } + listOf(
            "integration/shared/minecraft-fabric/canvas/common",
            "integration/shared/minecraft-fabric/canvas/pacing/common",
            tooltipReferenceSourcePath,
            "integration/shared/minecraft-fabric/canvas/pacing/${nativePacingFamily.sourceRoot}",
            if (canvasFamily == CanvasFamily.RenderPearl) "integration/shared/minecraft-fabric/canvas/window/sdl" else "integration/shared/minecraft-fabric/canvas/window/glfw",
            "integration/shared/minecraft-fabric/canvas/${canvasFamily.testSource}",
            when (canvasFamily) {
                CanvasFamily.OpenGlPlatformBuffers, CanvasFamily.OpenGlBuffers, CanvasFamily.OpenGlNonReloadableTextures, CanvasFamily.Blaze3dDirectTextures -> "integration/shared/minecraft-fabric/canvas/consumption/flush"
                CanvasFamily.Blaze3dTextureViews, CanvasFamily.Blaze3dSamplers, CanvasFamily.Blaze3dGuiExtractor -> "integration/shared/minecraft-fabric/canvas/consumption/buffer-source"
                CanvasFamily.Blaze3dBindGroups, CanvasFamily.RenderPearl -> "integration/shared/minecraft-fabric/canvas/consumption/vertex-buffer"
            },
        )

    /** Fixture-only limiter APIs verified from exact mapped clients; no runtime version dispatch. */
    enum class NativePacingFamily(val sourceRoot: String) {
        Legacy("legacy"), Tracker("tracker"), Reason("reason"), GameStateGetter("game-state-getter"), GameStateAccessor("game-state-accessor"),
    }
    /** Official HUD API generations, selected explicitly by each target. */
    enum class HudApi {
        Callback, Layer, Registry,
    }

    /** World pass, vertex emission and texture allocation evolve independently of HUD extraction. */
    enum class WorldFamily(vararg val sourceRoots: String) {
        Classic("unfrozen", "immediate", "last", "buffered", "gl-depth", "through-type", "float", "legacy-vertex", "dynamic", "unnamed"),
        Legacy("tick-rate", "immediate", "last", "buffered", "gl-depth", "through-type", "float", "legacy-vertex", "dynamic", "unnamed"),
        Tracker("tick-rate", "immediate", "last", "buffered", "gl-depth", "through-type", "tracker", "vertex", "dynamic", "unnamed"),
        FrameGraph("tick-rate", "immediate", "frame-graph", "overlay-mixin", "buffered", "gl-depth", "through-type", "tracker", "vertex", "dynamic", "unnamed"),
        Named("tick-rate", "immediate", "frame-graph", "overlay-mixin", "buffered", "pipeline-depth", "through-type", "tracker", "vertex", "dynamic", "named"),
        SubmitMixin("tick-rate", "projection", "perspective", "submit-mixin", "submit-type", "overlay-mixin", "buffered", "pipeline-depth", "through-type", "vertex", "dynamic", "named"),
        Submit("tick-rate", "projection", "perspective", "submit", "submit-type", "overlay-mixin", "buffered", "pipeline-depth", "through-type", "vertex", "dynamic", "named"),
        World("tick-rate", "projection", "perspective", "submit", "world-camera", "submit-types", "overlay-mixin", "buffered", "pipeline-depth", "vertex", "dynamic", "sampler"),
        Extraction("tick-rate", "projection", "extraction", "device-depth", "submit-types", "overlay-mixin", "buffered", "pipeline-depth", "vertex", "dynamic", "sampler"),
        Staged("tick-rate", "projection", "extraction", "device-info-depth", "staged", "vertex", "dynamic", "sampler"),
        Level("tick-rate", "projection", "level", "device-info-depth", "always-on-top", "vertex", "dynamic", "pearl-sampler"),
        Provider("tick-rate", "projection", "level", "device-info-depth", "always-on-top", "vertex", "provider"),
    }

    /** Native HUD extraction signatures verified from the exact client archives. */
    enum class UiFamily {
        Float, Delta, ExtractGui, ExtractHud,
    }

    /** Verified native API families, selected explicitly for every supported Minecraft artifact. */
    enum class CanvasFamily(val testSource: String, vararg val sourceRoots: String) {
        OpenGlPlatformBuffers("opengl/common", "glsl", "opengl/common", "opengl/reloadable-textures", "opengl/platform-buffer-allocation", "drawing/gui-graphics", "consumption/flush", "lifecycle/immediate-release"),
        OpenGlBuffers("opengl/common", "glsl", "opengl/common", "opengl/reloadable-textures", "opengl/buffer-allocation", "drawing/gui-graphics", "consumption/flush", "lifecycle/immediate-release"),
        OpenGlNonReloadableTextures("opengl/common", "glsl", "opengl/common", "opengl/non-reloadable-textures", "opengl/buffer-allocation", "drawing/gui-graphics", "consumption/flush", "lifecycle/immediate-release"),
        Blaze3dDirectTextures("blaze3d/direct-textures", "glsl", "portable-storage", "blaze3d/common", "blaze3d/direct-textures", "drawing/gui-graphics", "consumption/flush", "lifecycle/immediate-release", "lifecycle/immediate-portable-release"),
        Blaze3dTextureViews("blaze3d/texture-views", "glsl", "blaze3d/indexed-sampling", "portable-storage", "sampled-storage", "blaze3d/common", "blaze3d/texture-format-storage", "blaze3d/texture-views", "drawing/gui-graphics", "consumption/buffer-source", "discard/gui-graphics", "lifecycle/immediate-release", "lifecycle/immediate-portable-release"),
        Blaze3dSamplers("blaze3d/texture-views", "glsl", "blaze3d/indexed-sampling", "portable-storage", "sampled-storage", "blaze3d/common", "blaze3d/texture-format-storage", "blaze3d/samplers", "blaze3d/sampler-textures", "drawing/gui-graphics", "consumption/buffer-source", "discard/gui-graphics", "lifecycle/immediate-release", "lifecycle/immediate-portable-release"),
        Blaze3dGuiExtractor("blaze3d/texture-views", "glsl", "blaze3d/indexed-sampling", "portable-storage", "sampled-storage", "blaze3d/common", "blaze3d/texture-format-storage", "blaze3d/samplers", "blaze3d/sampler-textures", "drawing/gui-extractor", "drawing/texture-view-sampling", "consumption/buffer-source", "discard/gui-extractor", "lifecycle/immediate-release", "lifecycle/immediate-portable-release", "lifecycle/frame"),
        Blaze3dBindGroups("blaze3d/bind-groups", "glsl", "blaze3d/indexed-sampling", "portable-storage", "sampled-storage", "blaze3d/common", "blaze3d/bind-groups", "blaze3d/sampler-textures", "drawing/gui-extractor", "drawing/texture-view-sampling", "consumption/vertex-buffer", "discard/gui-extractor", "lifecycle/frame"),
        RenderPearl("renderpearl", "portable-storage", "sampled-storage", "renderpearl", "drawing/gui-extractor", "consumption/vertex-buffer", "discard/gui-extractor", "lifecycle/frame"),
    }

    /** Verified test-only native GUI constructor and traversal contracts, independent of the GPU driver family. */
    enum class CanvasTestExtraction(vararg val sourceRoots: String) {
        Flush("flush"),
        BufferedLayered("common", "layered-buffer-source"),
        Buffered("common", "buffer-source"),
        BufferedPointer("common", "pointer-buffer-source"),
        GuiExtractor("common", "gui-extractor"),
    }

    /** Publication support exposed by the Paper distribution table. */
    enum class PaperDistribution(val description: String) {
        Available("✅"),
        Unavailable("❌"),
    }

    /** Native packet families; compatible buffer APIs share one compiled transport implementation. */
    enum class RemoteNetworkFamily(val sourceRoot: String) {
        IdentifierBuffer("identifier-buffer"),
        CustomPayload("identifier-buffer"),
        StreamCodec("stream-codec"),
    }
}

val baselineJavaVersion = libs.versions.java.baseline.get().toInt()
val velocityJavaVersion = libs.versions.java.velocity.get().toInt()
val minecraftJavaVersion = libs.versions.java.minecraft.get().toInt()
val minecraftJava21Version = libs.versions.java.minecraft121.get().toInt()
private val legacyScrollTargets = setOf(libs.versions.minecraft120.get(), libs.versions.minecraft1201.get())
// The graphics-context release also raises the Fabric Loader floor and changes its bundled Mixin.
private val legacyLoader = libs.fabric.loader
private val currentLoader = libs.fabric.loader264
private val legacyMixin = libs.fabric.mixin
private val currentMixin = libs.fabric.mixin264
private val MinecraftFabricTarget.loaderDependency get() = if (graphicsContext) currentLoader else legacyLoader
private val MinecraftFabricTarget.mixinDependency get() = if (graphicsContext) currentMixin else legacyMixin
private val fabricLanguageKotlinVersion = libs.versions.fabric.language.kotlin.get()
private val canvasMixinExtrasDependency = libs.mixin.extras
val guiGraphicsRuntimeSourceLinks =
    listOf(
        "runtime/shared/minecraft-fabric/input/gui-graphics", "runtime/shared/minecraft-fabric/rendering/gui-graphics", "runtime/shared/minecraft-fabric/screen/gui-graphics",
        "runtime/shared/minecraft-fabric/canvas/common", "runtime/shared/minecraft-fabric/input/common", "runtime/shared/minecraft-fabric/lifecycle/common", "runtime/shared/minecraft-fabric/rendering/common", "runtime/shared/minecraft-fabric/resources/common", "runtime/shared/minecraft-fabric/screen/common", "runtime/shared/minecraft-fabric/transport/common",
    )
/** Both RenderPearl releases share the same source families except for the native extraction boundary. */
private fun renderPearlTarget(version: String, graphicsContext: Boolean = false): MinecraftFabricTarget =
    MinecraftFabricTarget(
        version = version,
        worldFamily = if (graphicsContext) MinecraftFabricTarget.WorldFamily.Provider else MinecraftFabricTarget.WorldFamily.Level,
        graphicsContext = graphicsContext,
        nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.GameStateAccessor,
        hudApi = MinecraftFabricTarget.HudApi.Registry,
        uiFamily = MinecraftFabricTarget.UiFamily.ExtractHud,
        canvasFamily = MinecraftFabricTarget.CanvasFamily.RenderPearl,
        javaVersion = minecraftJavaVersion,
        remapped = false,
        sourceLinkPaths =
            listOf(
                "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                "runtime/shared/minecraft-fabric/resources/font-free-type-saturating-metrics",
                "runtime/shared/minecraft-fabric/screen/gui-holder",
                "runtime/shared/minecraft-fabric/resources/argb-pixels",
                "runtime/shared/minecraft-fabric/resources/asset-skin",
                "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                "runtime/minecraft-fabric-$version",
                "runtime/shared/minecraft-fabric/screen/tooltip/gui-extractor",
                "runtime/shared/minecraft-fabric/resources/identifier",
                "runtime/shared/minecraft-fabric/canvas/common", "runtime/shared/minecraft-fabric/input/common", "runtime/shared/minecraft-fabric/lifecycle/common", "runtime/shared/minecraft-fabric/rendering/common", "runtime/shared/minecraft-fabric/resources/common", "runtime/shared/minecraft-fabric/screen/common", "runtime/shared/minecraft-fabric/transport/common",
                "runtime/shared/minecraft-fabric/canvas/gui-extractor", "runtime/shared/minecraft-fabric/input/gui-extractor", "runtime/shared/minecraft-fabric/rendering/gui-extractor", "runtime/shared/minecraft-fabric/resources/gui-extractor", "runtime/shared/minecraft-fabric/screen/gui-extractor",
            ) + if (graphicsContext) emptyList() else listOf("runtime/shared/minecraft-fabric/resources/dynamic-skin"),
    )

private val minecraftFabricTargets =
    listOf(
        MinecraftFabricTarget(
            version = libs.versions.minecraft120.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Classic,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Float,
            remoteNetworkFamily = MinecraftFabricTarget.RemoteNetworkFamily.IdentifierBuffer,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = baselineJavaVersion,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-stb",
                    "runtime/shared/minecraft-fabric/resources/atlas-images",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/primitive-callbacks",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/resource-location-constructor",
                    "runtime/minecraft-fabric-1.20",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/minecraft-fabric-1.20.1",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1201.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Classic,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Float,
            remoteNetworkFamily = MinecraftFabricTarget.RemoteNetworkFamily.IdentifierBuffer,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = baselineJavaVersion,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-stb",
                    "runtime/shared/minecraft-fabric/resources/atlas-images",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/primitive-callbacks",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/resource-location-constructor",
                    "runtime/minecraft-fabric-1.20.1",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1202.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Classic,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Float,
            remoteNetworkFamily = MinecraftFabricTarget.RemoteNetworkFamily.CustomPayload,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = baselineJavaVersion,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-stb-overlays",
                    "runtime/shared/minecraft-fabric/resources/fixed-nine-slice",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-constructor",
                    "runtime/minecraft-fabric-1.20.2",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/minecraft-fabric-1.20.4",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1203.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Legacy,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Float,
            paperDistribution = MinecraftFabricTarget.PaperDistribution.Unavailable,
            remoteNetworkFamily = MinecraftFabricTarget.RemoteNetworkFamily.CustomPayload,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = baselineJavaVersion,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-stb-overlays",
                    "runtime/shared/minecraft-fabric/resources/fixed-nine-slice",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-constructor",
                    "runtime/minecraft-fabric-1.20.3",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/minecraft-fabric-1.20.4",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1204.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Legacy,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Float,
            remoteNetworkFamily = MinecraftFabricTarget.RemoteNetworkFamily.CustomPayload,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = baselineJavaVersion,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-stb-overlays",
                    "runtime/shared/minecraft-fabric/resources/fixed-nine-slice",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-constructor",
                    "runtime/minecraft-fabric-1.20.4",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1205.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Legacy,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Float,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-filters",
                    "runtime/shared/minecraft-fabric/resources/fixed-nine-slice",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-constructor",
                    "runtime/minecraft-fabric-1.20.5",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/direct-skin-result",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1206.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Legacy,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Float,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-filters",
                    "runtime/shared/minecraft-fabric/resources/fixed-nine-slice",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-constructor",
                    "runtime/minecraft-fabric-1.20.6",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/direct-skin-result",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft121.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Tracker,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-filters",
                    "runtime/shared/minecraft-fabric/resources/fixed-nine-slice",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/minecraft-fabric-1.21",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/direct-skin-result",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1211.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Tracker,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Legacy,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlPlatformBuffers,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-filters",
                    "runtime/shared/minecraft-fabric/resources/fixed-nine-slice",
                    "runtime/shared/minecraft-fabric/rendering/gui-graphics-blit",
                    "runtime/shared/minecraft-fabric/resources/abgr-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/minecraft-fabric-1.21.1",
                    "runtime/shared/minecraft-fabric/screen/tooltip/empty-carried-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/direct-skin-result",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1212.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.FrameGraph,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Tracker,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            paperDistribution = MinecraftFabricTarget.PaperDistribution.Unavailable,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlBuffers,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-filters",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/minecraft-fabric-1.21.2",
                    "runtime/shared/minecraft-fabric/screen/tooltip/item-component-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/direct-skin-result",
                    "runtime/shared/minecraft-fabric/rendering/render-type",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1213.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.FrameGraph,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Tracker,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlBuffers,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-filters",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/minecraft-fabric-1.21.3",
                    "runtime/shared/minecraft-fabric/screen/tooltip/item-component-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/direct-skin-result",
                    "runtime/shared/minecraft-fabric/rendering/render-type",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1214.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.FrameGraph,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Tracker,
            hudApi = MinecraftFabricTarget.HudApi.Layer,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.OpenGlNonReloadableTextures,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-interleaved-shadows",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/optional-skin-result",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/minecraft-fabric-1.21.4",
                    "runtime/shared/minecraft-fabric/screen/tooltip/item-component-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-type",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1215.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Named,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Reason,
            hudApi = MinecraftFabricTarget.HudApi.Layer,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dDirectTextures,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-interleaved-shadows",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/rendering/pose-sampled-image",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/optional-skin-result",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/rendering/pose-gui-graphics",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/minecraft-fabric-1.21.5",
                    "runtime/shared/minecraft-fabric/screen/tooltip/item-component-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-type",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1216.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Named,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Reason,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dTextureViews,
            canvasTestExtraction = MinecraftFabricTarget.CanvasTestExtraction.BufferedLayered,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-prepared-text",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/optional-skin-result",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/minecraft-fabric-1.21.6",
                    "runtime/shared/minecraft-fabric/screen/tooltip/deferred-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-pipeline",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1217.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Named,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Reason,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dTextureViews,
            canvasTestExtraction = MinecraftFabricTarget.CanvasTestExtraction.BufferedLayered,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-prepared-text",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/optional-skin-result",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/minecraft-fabric-1.21.7",
                    "runtime/shared/minecraft-fabric/screen/tooltip/deferred-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-pipeline",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1218.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Named,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Reason,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dTextureViews,
            canvasTestExtraction = MinecraftFabricTarget.CanvasTestExtraction.BufferedLayered,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-prepared-text",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin-reference",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/resources/optional-skin-result",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/shared/minecraft-fabric/resources/resource-location-skin",
                    "runtime/minecraft-fabric-1.21.8",
                    "runtime/shared/minecraft-fabric/screen/tooltip/deferred-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-pipeline",
                    "runtime/shared/minecraft-fabric/input/primitive-callbacks", "runtime/shared/minecraft-fabric/resources/primitive-callbacks", "runtime/shared/minecraft-fabric/screen/primitive-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft1219.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.SubmitMixin,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Reason,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dTextureViews,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-baked-metrics",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/asset-skin",
                    "runtime/shared/minecraft-fabric/resources/dynamic-skin",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/minecraft-fabric-1.21.9",
                    "runtime/shared/minecraft-fabric/screen/tooltip/deferred-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-pipeline",
                    "runtime/shared/minecraft-fabric/input/event-callbacks", "runtime/shared/minecraft-fabric/resources/event-callbacks", "runtime/shared/minecraft-fabric/screen/event-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft12110.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Submit,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Reason,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dTextureViews,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-baked-metrics",
                    "runtime/shared/minecraft-fabric/resources/resource-location-factory",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/asset-skin",
                    "runtime/shared/minecraft-fabric/resources/dynamic-skin",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/client-initialization",
                    "runtime/minecraft-fabric-1.21.10",
                    "runtime/shared/minecraft-fabric/screen/tooltip/deferred-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-pipeline",
                    "runtime/shared/minecraft-fabric/input/event-callbacks", "runtime/shared/minecraft-fabric/resources/event-callbacks", "runtime/shared/minecraft-fabric/screen/event-callbacks",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft12111.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.World,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.Reason,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.Delta,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dSamplers,
            javaVersion = minecraftJava21Version,
            remapped = true,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/font-free-type-baked-metrics",
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/asset-skin",
                    "runtime/shared/minecraft-fabric/resources/dynamic-skin",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/viewport-initialization",
                    "runtime/minecraft-fabric-1.21.11",
                    "runtime/shared/minecraft-fabric/screen/tooltip/deferred-gui-graphics",
                    "runtime/shared/minecraft-fabric/rendering/render-pipeline",
                    "runtime/shared/minecraft-fabric/input/event-callbacks", "runtime/shared/minecraft-fabric/resources/event-callbacks", "runtime/shared/minecraft-fabric/screen/event-callbacks",
                    "runtime/shared/minecraft-fabric/resources/identifier",
                ) + guiGraphicsRuntimeSourceLinks,
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft261.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Extraction,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.GameStateGetter,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.ExtractGui,
            paperDistribution = MinecraftFabricTarget.PaperDistribution.Unavailable,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dGuiExtractor,
            javaVersion = minecraftJavaVersion,
            remapped = false,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/font-free-type-saturating-metrics",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/asset-skin",
                    "runtime/shared/minecraft-fabric/resources/dynamic-skin",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/shared/minecraft-fabric/screen/screen-field",
                    "runtime/shared/minecraft-fabric/screen/viewport-initialization",
                    "runtime/minecraft-fabric-26.1",
                    "runtime/shared/minecraft-fabric/screen/tooltip/gui-extractor",
                    "runtime/shared/minecraft-fabric/input/glfw-observation", "runtime/shared/minecraft-fabric/lifecycle/glfw-observation", "runtime/shared/minecraft-fabric/resources/glfw-observation",
                    "runtime/shared/minecraft-fabric/resources/identifier",
                    "runtime/shared/minecraft-fabric/canvas/common", "runtime/shared/minecraft-fabric/input/common", "runtime/shared/minecraft-fabric/lifecycle/common", "runtime/shared/minecraft-fabric/rendering/common", "runtime/shared/minecraft-fabric/resources/common", "runtime/shared/minecraft-fabric/screen/common", "runtime/shared/minecraft-fabric/transport/common",
                    "runtime/shared/minecraft-fabric/canvas/gui-extractor", "runtime/shared/minecraft-fabric/input/gui-extractor", "runtime/shared/minecraft-fabric/rendering/gui-extractor", "runtime/shared/minecraft-fabric/resources/gui-extractor", "runtime/shared/minecraft-fabric/screen/gui-extractor",
                ),
        ),
        MinecraftFabricTarget(
            version = libs.versions.minecraft262.get(),
            worldFamily = MinecraftFabricTarget.WorldFamily.Staged,
            nativePacingFamily = MinecraftFabricTarget.NativePacingFamily.GameStateAccessor,
            hudApi = MinecraftFabricTarget.HudApi.Registry,
            uiFamily = MinecraftFabricTarget.UiFamily.ExtractHud,
            canvasFamily = MinecraftFabricTarget.CanvasFamily.Blaze3dBindGroups,
            javaVersion = minecraftJavaVersion,
            remapped = false,
            sourceLinkPaths =
                listOf(
                    "runtime/shared/minecraft-fabric/resources/configurable-nine-slice",
                    "runtime/shared/minecraft-fabric/resources/font-free-type-fractional-unihex",
                    "runtime/shared/minecraft-fabric/screen/gui-holder",
                    "runtime/shared/minecraft-fabric/resources/argb-pixels",
                    "runtime/shared/minecraft-fabric/resources/asset-skin",
                    "runtime/shared/minecraft-fabric/resources/dynamic-skin",
                    "runtime/shared/minecraft-fabric/resources/gui-sprite-metadata",
                    "runtime/minecraft-fabric-26.2",
                    "runtime/shared/minecraft-fabric/screen/tooltip/gui-extractor",
                    "runtime/shared/minecraft-fabric/input/glfw-observation", "runtime/shared/minecraft-fabric/lifecycle/glfw-observation", "runtime/shared/minecraft-fabric/resources/glfw-observation",
                    "runtime/shared/minecraft-fabric/resources/identifier",
                    "runtime/shared/minecraft-fabric/canvas/common", "runtime/shared/minecraft-fabric/input/common", "runtime/shared/minecraft-fabric/lifecycle/common", "runtime/shared/minecraft-fabric/rendering/common", "runtime/shared/minecraft-fabric/resources/common", "runtime/shared/minecraft-fabric/screen/common", "runtime/shared/minecraft-fabric/transport/common",
                    "runtime/shared/minecraft-fabric/canvas/gui-extractor", "runtime/shared/minecraft-fabric/input/gui-extractor", "runtime/shared/minecraft-fabric/rendering/gui-extractor", "runtime/shared/minecraft-fabric/resources/gui-extractor", "runtime/shared/minecraft-fabric/screen/gui-extractor",
                ),
        ),
        renderPearlTarget(libs.versions.minecraft263.get()),
        renderPearlTarget(libs.versions.minecraft264.get(), graphicsContext = true),
    )
private val releaseMinecraftTargetsByJavaVersion =
    minecraftFabricTargets
        .groupBy(MinecraftFabricTarget::javaVersion)
        .toSortedMap()
        .values
        .toList()
private val representativeReleaseMinecraftVersions =
    releaseMinecraftTargetsByJavaVersion
        .mapIndexed { index, targets -> if (index == 0) targets.first().version else targets.last().version }
private val numericMinecraftVersionPattern = Regex("(?:0|[1-9][0-9]*)(?:\\.(?:0|[1-9][0-9]*))*")

private fun compareNumericMinecraftVersions(
    left: String,
    right: String,
): Int {
    val leftParts = left.split('.')
    val rightParts = right.split('.')
    repeat(maxOf(leftParts.size, rightParts.size)) { index ->
        val leftPart = leftParts.getOrElse(index) { "0" }
        val rightPart = rightParts.getOrElse(index) { "0" }
        val lengthComparison = leftPart.length.compareTo(rightPart.length)
        if (lengthComparison != 0) return lengthComparison
        val lexicalComparison = leftPart.compareTo(rightPart)
        if (lexicalComparison != 0) return lexicalComparison
    }
    return leftParts.size.compareTo(rightParts.size)
}

private val koverJvmProjectPaths = rootProject.file("gradle/kover-jvm-projects.txt").readLines().filter(String::isNotBlank)
check(koverJvmProjectPaths.distinct().size == koverJvmProjectPaths.size) {
    "gradle/kover-jvm-projects.txt must not contain duplicate project paths."
}
check(koverJvmProjectPaths.all { projectPath -> rootProject.file("${projectPath.removePrefix(":").replace(':', '/')}/build.gradle.kts").isFile }) {
    "gradle/kover-jvm-projects.txt must contain only existing Gradle project build files."
}
private val minecraftTargetByProjectPath =
    minecraftFabricTargets
        .flatMap { target -> listOf(target.runtimeProjectPath, target.integrationProjectPath).map { path -> path to target } }
        .toMap()
val releasePublicationProjectPaths =
    listOf(
        ":api",
        ":performance-testkit",
        ":detekt-rules",
        ":paper-api",
        ":velocity-api",
        ":runtime:core",
        ":runtime:remote",
        ":runtime:paper",
        ":runtime:velocity",
        ":runtime:web",
        ":runtime:headless",
        ":runtime:minecraft",
        ":runtime:minecraft-fonts-lwjgl",
    ) + minecraftFabricTargets.map(MinecraftFabricTarget::runtimeProjectPath)
val releaseArtifactByProjectPath =
    releasePublicationProjectPaths.associateWith { projectPath ->
        "$group:strata-${projectPath.removePrefix(":").replace(':', '-')}"
    }
val legacyJvmMultiplatformProjectPaths = setOf(":api", ":runtime:core", ":performance-testkit")
val wasmProjectPaths = setOf(":api", ":runtime:core", ":runtime:web")
val multiplatformProjectPaths = legacyJvmMultiplatformProjectPaths + setOf(":runtime:web", ":integration:web", ":examples:web")
val publishableProjectPaths = releasePublicationProjectPaths.toSet()
val verifyPublishedPerformanceInventory = tasks.register("verifyPublishedPerformanceInventory") {
    group = "verification"
    description = "Requires reviewed executable performance fixture registrations for every published project."
    val inventory = rootProject.file("gradle/performance-modules.tsv")
    inputs.file(inventory)
    inputs.property("publishedProjects", releasePublicationProjectPaths)
    doLast {
        val count = PublishedPerformanceInventory.verify(
            publishableProjectPaths,
            inventory.readLines(Charsets.UTF_8),
            { path -> rootProject.file(path).isFile },
            { path -> rootProject.findProject(path.substringBeforeLast(':'))?.tasks?.findByName(path.substringAfterLast(':')) != null },
        )
        println("Verified $count module/host fixture registrations for ${publishableProjectPaths.size} published projects; completed performance evidence is verified separately.")
    }
}
tasks.named("check") { dependsOn(verifyPublishedPerformanceInventory) }
val verifyMinecraftFabricTargetMatrix = tasks.register("verifyMinecraftFabricTargetMatrix") {
    group = "verification"
    description = "Verifies that the typed Minecraft target matrix covers every versioned runtime and integration project."
    inputs.property("targets", minecraftFabricTargets.map(MinecraftFabricTarget::version))
    inputs.property("targetJavaVersions", minecraftFabricTargets.map(MinecraftFabricTarget::javaVersion))
    inputs.property("representativeReleaseMinecraftVersions", representativeReleaseMinecraftVersions)
    inputs.property("sourceLinkPaths", minecraftFabricTargets.flatMap(MinecraftFabricTarget::allSourceLinkPaths))
    doLast {
        val expectedRuntimePaths = minecraftFabricTargets.map(MinecraftFabricTarget::runtimeProjectPath).toSet()
        val actualRuntimePaths =
            file("runtime").listFiles().orEmpty()
                .filter { candidate -> candidate.name.startsWith("minecraft-fabric-") && candidate.resolve("build.gradle.kts").isFile }
                .map { candidate -> ":runtime:${candidate.name}" }
                .toSet()
        check(actualRuntimePaths == expectedRuntimePaths) {
            "Minecraft runtime projects must match the target matrix: expected=$expectedRuntimePaths actual=$actualRuntimePaths"
        }
        val expectedIntegrationPaths = minecraftFabricTargets.map(MinecraftFabricTarget::integrationProjectPath).toSet()
        val actualIntegrationPaths =
            file("integration").listFiles().orEmpty()
                .filter { candidate -> candidate.name.startsWith("minecraft-fabric-") && candidate.resolve("build.gradle.kts").isFile }
                .map { candidate -> ":integration:${candidate.name}" }
                .toSet()
        check(actualIntegrationPaths == expectedIntegrationPaths) {
            "Minecraft integration projects must match the target matrix: expected=$expectedIntegrationPaths actual=$actualIntegrationPaths"
        }
        val targetVersions = minecraftFabricTargets.map(MinecraftFabricTarget::version)
        check(targetVersions.all { version -> version.matches(numericMinecraftVersionPattern) }) {
            "Minecraft target versions must use dot-separated numeric syntax: $targetVersions"
        }
        check(targetVersions.distinct().size == minecraftFabricTargets.size) {
            "Minecraft target versions must be unique."
        }
        check(targetVersions.zipWithNext().all { (earlier, later) -> compareNumericMinecraftVersions(earlier, later) < 0 }) {
            "Minecraft target versions must remain in strictly ascending numeric order: $targetVersions"
        }
        check(releaseMinecraftTargetsByJavaVersion.flatten() == minecraftFabricTargets) {
            "Minecraft targets must keep Java toolchain groups contiguous and in ascending toolchain order."
        }
        val supportedFloor = minecraftFabricTargets.firstOrNull()?.version
        val declaredSupportedFloor = libs.versions.minecraft120.get()
        check(supportedFloor == declaredSupportedFloor) {
            "The Minecraft target matrix must begin with the declared supported floor: " +
                "expected=$declaredSupportedFloor actual=$supportedFloor"
        }
        check(representativeReleaseMinecraftVersions.firstOrNull() == supportedFloor) {
            "The first representative release Minecraft version must be the supported floor: " +
                "expected=$supportedFloor actual=${representativeReleaseMinecraftVersions.firstOrNull()}"
        }
        val expectedLaterRepresentatives = releaseMinecraftTargetsByJavaVersion.drop(1).map { targets -> targets.last().version }
        check(representativeReleaseMinecraftVersions.drop(1) == expectedLaterRepresentatives) {
            "Each later Java toolchain must use its latest Minecraft target as the representative release version."
        }
        val targetByVersion = minecraftFabricTargets.associateBy(MinecraftFabricTarget::version)
        val unknownRepresentativeVersions = representativeReleaseMinecraftVersions.filterNot(targetByVersion::containsKey)
        check(unknownRepresentativeVersions.isEmpty()) {
            "Representative release Minecraft versions must belong to the target matrix: $unknownRepresentativeVersions"
        }
        val expectedRepresentativeJavaVersions = minecraftFabricTargets.map(MinecraftFabricTarget::javaVersion).distinct()
        val actualRepresentativeJavaVersions =
            representativeReleaseMinecraftVersions.map { version -> targetByVersion.getValue(version).javaVersion }
        check(actualRepresentativeJavaVersions == expectedRepresentativeJavaVersions) {
            "Representative release Minecraft versions must cover each Java toolchain exactly once and in order: " +
                "expected=$expectedRepresentativeJavaVersions actual=$actualRepresentativeJavaVersions"
        }
        minecraftFabricTargets.forEach { target ->
            check(target.allSourceLinkPaths.distinct().size == target.allSourceLinkPaths.size) {
                "Minecraft ${target.version} source-link paths must be unique: ${target.allSourceLinkPaths}"
            }
            target.allSourceLinkPaths.forEach { sourcePath ->
                check(rootProject.file(sourcePath).isDirectory) {
                    "Minecraft ${target.version} source-link path does not exist: $sourcePath"
                }
            }
        }
    }
}
tasks.named("check") {
    dependsOn(verifyMinecraftFabricTargetMatrix)
}

dependencies {
    dokkaPlugin(libs.dokka.versioning)
    releasePublicationProjectPaths.filter { it != ":runtime:web" }.mapNotNull(::findProject).forEach { dokka(project(it.path)) }
}

val compatibilityDocumentation = layout.projectDirectory.file("docs/reference/compatibility.md")
val compatibilityMarkdown = providers.provider {
    buildString {
        appendLine("<!-- Generated by :generateCompatibilityDocumentation. Do not edit. -->")
        appendLine()
        appendLine("# Minecraft compatibility")
        appendLine()
        appendLine("Install one Strata runtime matching the exact Minecraft version of your Fabric client or server.")
        appendLine("Each JAR includes the common Strata libraries and requires Fabric API and Fabric Language Kotlin.")
        appendLine("The Paper column shows whether the [official inventory](https://fill.papermc.io/v3/projects/paper) lists a distribution for that Minecraft version.")
        appendLine()
        appendLine("| Minecraft | Fabric JAR base name | Required Java | Paper distribution |")
        appendLine("| --- | --- | --- | --- |")
        minecraftFabricTargets.forEach { target ->
            val artifact = releaseArtifactByProjectPath.getValue(target.runtimeProjectPath).substringAfter(':')
            appendLine("| ${target.version} | `$artifact` | ${target.javaVersion} | ${target.paperDistribution.description} |")
        }
        appendLine()
        appendLine("Compile ordinary UI definitions against `strata-api` and use the same Strata release for the API and runtime.")
        appendLine("The [Fabric setup](../guides/installation.md#fabric-client-and-server) covers version-specific dependencies.")
        appendLine("For upgrade instructions, see the [changelog](../../CHANGELOG.md).")
        appendLine()
        appendLine("For plugin installation, see [Paper and Folia](../guides/paper.md) or [Velocity](../guides/velocity.md).")
        appendLine("The [remote protocol](remote-protocol.md) describes connection and extension requirements.")
        appendLine()
        appendLine("The table comes from the build's target matrix. A listed distribution does not establish that it passed the tests.")
        appendLine("The [adapter guide](../development/minecraft-versions.md) and [verification procedures](../development/build.md) describe the checks for each target.")
    }
}
val generateCompatibilityDocumentation = tasks.register("generateCompatibilityDocumentation") {
    group = "documentation"
    description = "Generates supported Minecraft artifacts and Java requirements from the typed target matrix."
    dependsOn(verifyMinecraftFabricTargetMatrix)
    inputs.property("markdown", compatibilityMarkdown)
    outputs.file(compatibilityDocumentation)
    doLast {
        compatibilityDocumentation.asFile.parentFile.mkdirs()
        compatibilityDocumentation.asFile.writeText(compatibilityMarkdown.get())
    }
}
val checkCompatibilityDocumentation = tasks.register("checkCompatibilityDocumentation") {
    group = "verification"
    description = "Checks the generated compatibility reference without changing tracked documentation."
    dependsOn(verifyMinecraftFabricTargetMatrix)
    mustRunAfter(generateCompatibilityDocumentation)
    inputs.property("markdown", compatibilityMarkdown)
    inputs.file(compatibilityDocumentation)
    doLast {
        check(compatibilityDocumentation.asFile.readText() == compatibilityMarkdown.get()) {
            "The compatibility reference is stale. Run generateCompatibilityDocumentation."
        }
    }
}

val sharedSourceDocumentation = layout.projectDirectory.file("docs/development/minecraft-shared-sources.md")
val sharedSourceMarkdown = providers.provider {
    val mainSourcesByVersion = minecraftFabricTargets.associate { target ->
        val runtime = project(target.runtimeProjectPath)
        target.version to runtime.extensions.getByType<SourceSetContainer>().named("main").get().allSource
    }
    val sourcesByVersion = mainSourcesByVersion.mapValues { (_, sources) ->
        sources.srcDirs
            .filter { directory -> directory.isDirectory }
            .map { directory -> rootProject.relativePath(directory).replace('\\', '/').substringBefore("/src/") }
            .filter { path -> path.startsWith("runtime/shared/minecraft-fabric/") }
            .distinct()
            .sorted()
    }
    val rootsByRole = sourcesByVersion.values.flatten().distinct()
        .groupBy { path -> path.removePrefix("runtime/shared/minecraft-fabric/").substringBefore('/') }
        .mapValues { (role, roots) -> roots.filter { path -> path != "runtime/shared/minecraft-fabric/$role/common" } }
        .filterValues { roots -> roots.isNotEmpty() }
        .toSortedMap()
    val adaptersByPurpose = mapOf(
        "canvas" to linkedMapOf(
            "Rendering backend" to listOf(
                "FabricNativeCanvasDriver",
                "FabricNativeCanvasShaders",
                "FabricMinecraftSamplingShaders",
                "MinecraftCanvasContext",
                "FabricNativeCanvasTextureFactory",
                "FabricBorrowedTexture",
                "FabricNativeCanvasTargetFactory",
                "FabricMinecraftCompositionTextureAllocation",
            ),
            "GUI drawing" to listOf("FabricNativeCanvasDrawing", "FabricMinecraftExactSampledImageDrawing"),
            "GUI consumption and discard" to listOf("FabricMinecraftCanvasGuiConsumption", "FabricMinecraftCanvasRenderStateAccess"),
            "Resource lifecycle" to listOf("FabricNativeCanvasDestructionFactory", "FabricNativeCanvasPortableDestructionFactory", "FabricMinecraftCanvasRenderFrameMixin", "FabricMinecraftPortableTextureOwnership", "FabricMinecraftPortableTextureStorage"),
        ),
        "input" to linkedMapOf(
            "Inventory key and mouse bindings" to listOf("FabricMinecraftInventoryBridge", "FabricMinecraftInventoryNative", "FabricMinecraftKeyBindingBridge"),
            "Focused keyboard and text input" to listOf("FabricMinecraftFocusedInputMapping"),
            "Native keyboard and pointer mapping" to listOf("FabricMinecraftKeyMapping", "FabricMinecraftPointerMapping"),
            "Mouse routing" to listOf("FabricUiMouseMixin"),
            "Window focus hook" to listOf("FabricMinecraftWindowMixin"),
        ),
    )
    val sourceFilesByVersion = mainSourcesByVersion.mapValues { (_, sources) ->
        sources.files.filter { file -> file.extension in setOf("java", "kt") }
    }
    buildString {
        appendLine("<!-- Generated by :generateMinecraftSharedSources. Do not edit. -->")
        appendLine()
        appendLine("# Minecraft runtime shared sources")
        appendLine()
        appendLine("Rows are Minecraft versions; columns are source roots compiled into each runtime's main source set.")
        appendLine("A check marks a selected root. These are source directories, not separately installed or published libraries.")
        appendLine("Responsibility-wide `common` roots are omitted; backend-specific roots such as `opengl/common` and `blaze3d/common` remain visible.")
        appendLine("Tables are grouped by responsibility; labels omit that responsibility under `runtime/shared/minecraft-fabric/` when it matches the section, and retain it for collaborating roots such as `screen/gui-extractor`.")
        appendLine("Columns follow the first Minecraft version that uses each root, with names breaking ties.")
        appendLine("Canvas and input are split by purpose: each table compares the source roots providing its named adapters, including versioned source directories.")
        appendLine("Multiple checks in one row identify roots used together for that purpose.")
        appendLine("Different purpose tables are combined, not alternatives; one source root can provide several adapters and appear in several tables.")
        appendLine("Every purpose must resolve to at least one configured source root for every version; generation fails when an implementation is missing from the comparison.")
        appendLine("See [shared-source ownership](minecraft-versions.md#shared-source-ownership) for naming and compatibility rules.")
        rootsByRole.forEach { (role, roots) ->
            appendLine()
            appendLine("## $role")
            appendLine()
            val purposes = adaptersByPurpose[role]
            val documentedRoots = mutableSetOf<String>()
            if (purposes != null) {
                val commonRoot = "runtime/shared/minecraft-fabric/$role/common"
                check(sourcesByVersion.values.all { selected -> commonRoot in selected }) {
                    "The $role common support root must be configured for every documented runtime."
                }
            }
            purposes?.forEach { (purpose, adapters) ->
                val adapterRootsByVersion = sourceFilesByVersion.mapValues { (version, files) ->
                    val selected = adapters.flatMap { adapter ->
                        val matches = files.filter { file -> file.nameWithoutExtension == adapter }
                        check(matches.size <= 1) { "Multiple sources provide $adapter in Minecraft $version." }
                        matches.map { file -> rootProject.relativePath(file).replace('\\', '/').substringBefore("/src/") }
                    }.distinct().sorted()
                    check(selected.isNotEmpty()) { "No configured source provides $purpose in Minecraft $version." }
                    selected
                }
                val adapterRoots = adapterRootsByVersion.values.flatten().distinct()
                check(adapterRoots.isNotEmpty()) { "No configured source provides $purpose adapters." }
                documentedRoots.addAll(adapterRoots)
                appendLine("### $purpose")
                appendLine()
                appendLine("Tracks ${adapters.joinToString(", ") { adapter -> "`$adapter`" }} in each runtime's configured main sources.")
                appendLine()
                appendLine("| Minecraft | ${adapterRoots.joinToString(" | ") { path -> "[`${path.removePrefix("runtime/shared/minecraft-fabric/$role/").removePrefix("runtime/shared/minecraft-fabric/")}`](../../$path)" }} |")
                appendLine("| --- | ${adapterRoots.joinToString(" | ") { "---" }} |")
                adapterRootsByVersion.forEach { (version, selected) ->
                    appendLine("| $version | ${adapterRoots.joinToString(" | ") { path -> if (path in selected) "✓" else "" }} |")
                }
                appendLine()
            }
            if (purposes != null) {
                check(documentedRoots.containsAll(roots)) {
                    "Shared $role roots are missing from the purpose tables: ${roots - documentedRoots}"
                }
            }
            if (purposes == null) {
                appendLine("| Minecraft | ${roots.joinToString(" | ") { path -> "[`${path.removePrefix("runtime/shared/minecraft-fabric/$role/")}`](../../$path)" }} |")
                appendLine("| --- | ${roots.joinToString(" | ") { "---" }} |")
                sourcesByVersion.forEach { (version, selected) ->
                    appendLine("| $version | ${roots.joinToString(" | ") { path -> if (path in selected) "✓" else "" }} |")
                }
            }
        }
    }
}
val generateMinecraftSharedSources = tasks.register("generateMinecraftSharedSources") {
    group = "documentation"
    description = "Generates the version-by-shared-source matrix from configured runtime source sets."
    inputs.property("markdown", sharedSourceMarkdown)
    outputs.file(sharedSourceDocumentation)
    doLast { sharedSourceDocumentation.asFile.writeText(sharedSourceMarkdown.get()) }
}
val checkMinecraftSharedSources = tasks.register("checkMinecraftSharedSources") {
    group = "verification"
    description = "Checks that the shared-source matrix matches the configured runtime source sets."
    inputs.property("markdown", sharedSourceMarkdown)
    inputs.file(sharedSourceDocumentation)
    mustRunAfter(generateMinecraftSharedSources)
    doLast {
        check(sharedSourceDocumentation.asFile.readText() == sharedSourceMarkdown.get()) {
            "The shared-source matrix is stale. Run generateMinecraftSharedSources."
        }
    }
}
tasks.named("check") { dependsOn(checkMinecraftSharedSources) }

val generateDokkaModuleMarkdown =
    tasks.register("generateDokkaModuleMarkdown") {
        group = "documentation"
        description = "Links the Dokka introduction to the live guides or the selected release sources."
        val template = layout.projectDirectory.file("docs/publication/dokka-module.md")
        val output = layout.buildDirectory.file("generated/dokka/module.md")
        inputs.file(template)
        inputs.property("sourceRevision", sourceRevision)
        outputs.file(output)
        doLast {
            val source = template.asFile.readText()
            val guides = "https://github.com/sya-ri/strata/blob/master/docs/"
            val content =
                if (sourceRevision == "master") {
                    source.replace(Regex(Regex.escape(guides) + """([a-zA-Z/-]+)\.md""")) { match ->
                        val page = match.groupValues[1]
                        if (page == "README") "https://strata.s7a.dev/" else "https://strata.s7a.dev/$page.html"
                    }
                } else {
                    source.replace(guides, "https://github.com/sya-ri/strata/blob/$sourceRevision/docs/")
                        .replace("https://strata.s7a.dev/demos/", "demos/index.html")
                }
            val file = output.get().asFile
            file.parentFile.mkdirs()
            file.writeText(content)
        }
    }

extensions.configure<DokkaExtension> {
    moduleName.set("Strata")
    pluginsConfiguration.named<DokkaVersioningPluginParameters>("versioning") {
        val current = if (sourceRevision == "master") "dev" else sourceRevision.removePrefix("v")
        val archive = providers.gradleProperty("strata.olderDocs").map(::file).orElse(layout.buildDirectory.dir("pages-store/older").map { it.asFile })
        val older = archive.map { directory ->
            directory.listFiles().orEmpty().filter { it.isDirectory && it.name != current && it.name.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+")) }
        }
        version.set(current)
        olderVersions.from(older)
        versionsOrdering.set(older.map { directories ->
            listOf(current) + directories.map { it.name }.sortedWith { first, second -> compareNumericMinecraftVersions(second, first) }
        })
    }
    dokkaPublications.named("html") {
        outputDirectory.set(layout.buildDirectory.dir("dokka/html"))
        includes.from(generateDokkaModuleMarkdown)
    }
}

val verifyGeneratedDokkaSourceLinks =
    tasks.register("verifyGeneratedDokkaSourceLinks") {
        group = "verification"
        description = "Verifies that generated Dokka HTML source links use the configured immutable revision."
        dependsOn("dokkaGenerate")
        val dokkaHtml = layout.buildDirectory.dir("dokka/html")
        inputs.files(
            dokkaHtml.map { directory ->
                directory.asFileTree.matching { include("**/*.html") }
            },
        )
        inputs.property("sourceRevision", sourceRevision)
        doLast {
            val sourceLinkPattern = Regex("https://github\\.com/sya-ri/strata/tree/([^/\"]+)/")
            val site = dokkaHtml.get().asFile
            val snapshots = site.resolve("older").listFiles().orEmpty().filter { it.isDirectory }
            (listOf(site) + snapshots).forEach { directory ->
                val expected = if (directory == site) sourceRevision else "v${directory.name}"
                if (directory != site) {
                    val receipt = JsonSlurper().parse(directory.resolve("source-receipt.json")) as Map<*, *>
                    check(receipt["revision"] == expected) { "Snapshot source receipt differs from $expected." }
                }
                val revisions = directory.walkTopDown()
                    .onEnter { it == directory || it.name != "older" }
                    .filter { it.isFile && it.extension == "html" }
                    .flatMap { file -> sourceLinkPattern.findAll(file.readText()).map { it.groupValues[1] } }
                    .toSet()
                check(revisions == setOf(expected)) {
                    "Generated Dokka source-link revisions differ from $expected: $revisions"
                }
            }
        }
    }

val stagePagesSourceRevision =
    tasks.register("stagePagesSourceRevision") {
        group = "documentation"
        description = "Stages the exact Dokka source revision and commit as public Pages release evidence."
        dependsOn("dokkaGenerate")
        val revisionFile = layout.buildDirectory.file("dokka/html/source-revision.txt")
        val receiptFile = layout.buildDirectory.file("dokka/html/source-receipt.json")
        inputs.property("sourceRevision", sourceRevision)
        inputs.property("sourceCommit", sourceCommit)
        outputs.files(revisionFile, receiptFile)
        doLast {
            val commit = sourceCommit.get()
            revisionFile.get().asFile.writeText("$sourceRevision\n")
            receiptFile.get().asFile.writeText("{\"commit\":\"$commit\",\"revision\":\"$sourceRevision\"}\n")
        }
    }

val detektRulesProject = project(":quality:detekt-rules")
dependencies {
    add("detektPlugins", project(detektRulesProject.path))
}

extensions.configure<DetektExtension> {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    source.setFrom(
        layout.projectDirectory.dir("build-logic/src/main/kotlin"),
        layout.projectDirectory.dir("build-logic/src/test/kotlin"),
    )
}

private val minecraftClientTaskNames =
    setOf("runClientGameTest", "runProductionClientGameTest", "runPublishedCoordinateClientGameTest")
private val ideaSyncActive = providers.systemProperty("idea.sync.active").map(String::toBoolean).getOrElse(false)
private val completeIdeaModelActive =
    ideaSyncActive || providers.gradleProperty("strata.completeIdeaModel").map(String::toBoolean).getOrElse(false)
private val ciMinecraftVersions =
    providers
        .gradleProperty("strata.minecraftVersions")
        .map { value -> value.split(',').map(String::trim).filter(String::isNotEmpty) }
        .getOrElse(emptyList())
private val ciMinecraftTargets = minecraftFabricTargets.filter { target -> target.version in ciMinecraftVersions }
private val requestedTaskNames = gradle.startParameter.taskNames
private val normalizedRequestedTaskNames =
    requestedTaskNames.map { taskName -> taskName.takeIf { it.startsWith(':') } ?: ":$taskName" }
private val standardMinecraftBenchmarkRequested = ":benchmarkMinecraft" in normalizedRequestedTaskNames
private val quickMinecraftBenchmarkRequested = ":benchmarkMinecraftQuick" in normalizedRequestedTaskNames
private val nativeMinecraftBenchmarkRequested = standardMinecraftBenchmarkRequested || quickMinecraftBenchmarkRequested
private val quickPerformance = providers.gradleProperty("strata.performance.quick").map(String::toBooleanStrict).getOrElse(quickMinecraftBenchmarkRequested)

/**
 * Dispatches a native measurement profile to one production client without narrowing correctness clients.
 */
private fun registerMinecraftBenchmark(name: String, quick: Boolean): TaskProvider<Task> {
    val target = if (":$name" in normalizedRequestedTaskNames) {
        require(normalizedRequestedTaskNames.size == 1) { "Run native performance collection as a standalone task" }
        require(quickPerformance == quick) { "$name requires strata.performance.quick=$quick" }
        require(providers.gradleProperty("strata.performance.nativeOutput").isPresent) { "Set strata.performance.nativeOutput to a fresh directory" }
        require(ciMinecraftVersions.size <= 1) { "Choose one Minecraft version for a native run" }
        if (ciMinecraftVersions.isEmpty()) minecraftFabricTargets.last() else minecraftFabricTargets.single { it.version == ciMinecraftVersions.single() }
    } else {
        null
    }
    return tasks.register(name) {
        group = "verification"
        description = if (quick) {
            "Collects one quick native component workload on one exact Minecraft version, without a full acceptance matrix."
        } else {
            "Collects standard native workloads on one exact Minecraft version, preserving all GUI scales and sample counts."
        }
        if (target != null) dependsOn("${target.integrationProjectPath}:runProductionClientGameTest")
    }
}

val benchmarkMinecraft = registerMinecraftBenchmark("benchmarkMinecraft", quick = false)
val benchmarkMinecraftQuick = registerMinecraftBenchmark("benchmarkMinecraftQuick", quick = true)
private val selectsEveryMinecraftClient =
    requestedTaskNames.any { taskName -> taskName == "check" || taskName in minecraftClientTaskNames }
private val selectsFontParityClients = requestedTaskNames.any { taskName -> taskName.substringAfterLast(':') == "verifyOfflineFontParity" }
private val fontParityComparisonsByVersion =
    mapOf(
        libs.versions.minecraft120.get() to ":runtime:minecraft-fonts-lwjgl:compareOfflineFontMinecraft120",
        libs.versions.minecraft1205.get() to ":runtime:minecraft-fonts-lwjgl:compareOfflineFontMinecraft1205",
        libs.versions.minecraft263.get() to ":runtime:minecraft-fonts-lwjgl:compareOfflineFontMinecraft263",
        libs.versions.minecraft264.get() to ":runtime:minecraft-fonts-lwjgl:compareOfflineFontMinecraft264",
    )
private val fontParityMinecraftVersions = fontParityComparisonsByVersion.keys
private val selectedMinecraftExecutionTargets =
    when {
        ciMinecraftVersions.isNotEmpty() ->
            minecraftFabricTargets.filter { target ->
                target in ciMinecraftTargets || (selectsFontParityClients && target.version in fontParityMinecraftVersions)
            }
        nativeMinecraftBenchmarkRequested -> listOf(minecraftFabricTargets.last())
        selectsEveryMinecraftClient -> minecraftFabricTargets
        else ->
            minecraftFabricTargets.filter { target ->
                normalizedRequestedTaskNames.any { taskName -> taskName.startsWith("${target.integrationProjectPath}:") } ||
                    (selectsFontParityClients && target.version in fontParityMinecraftVersions)
            }
    }
private val selectedMinecraftAssetTasks =
    selectedMinecraftExecutionTargets.map { target -> "${target.integrationProjectPath}:downloadAssets" }
private val selectedMinecraftClientTasks =
    selectedMinecraftExecutionTargets.flatMap { target ->
        buildList {
            add("${target.integrationProjectPath}:runClientGameTest")
            add("${target.integrationProjectPath}:runProductionClientGameTest")
        }
    }
private val minecraftClientParallelismSetting = providers.gradleProperty("strata.minecraftClientParallelism").getOrElse("auto")
private val automaticMinecraftClients =
    minecraftClientParallelismSetting == "auto" && providers.gradleProperty("strata.performance.nativeOutput").isPresent.not()
private val minecraftClientParallelism =
    (if (minecraftClientParallelismSetting == "auto") {
        if (automaticMinecraftClients) {
            minOf(Runtime.getRuntime().availableProcessors() / 2, gradle.startParameter.maxWorkerCount - 1).coerceAtLeast(1)
        } else {
            1
        }
    } else {
        minecraftClientParallelismSetting.toInt()
    }).also {
        require(0 < it) { "strata.minecraftClientParallelism must be positive" }
        require(it == 1 || providers.gradleProperty("strata.performance.nativeOutput").isPresent.not()) {
            "Native performance collection requires serial Minecraft client execution"
        }
    }
private val minecraftClientHeap =
    providers.gradleProperty("strata.minecraftClientHeap").orNull
        ?: if (automaticMinecraftClients) "1g" else "2g".takeIf { 1 < minecraftClientParallelism }
private val minecraftClientResourceService =
    if (automaticMinecraftClients) {
        gradle.sharedServices.registerIfAbsent("minecraftClientResources", FabricClientResourceService::class) {
            parameters.maximum.set(minecraftClientParallelism)
            parameters.clientHeap.set(checkNotNull(minecraftClientHeap))
        }.also { service ->
            objects.newInstance(MinecraftFabricTarget.ClientTaskEvents::class.java).registry.onTaskCompletion(service)
        }
    } else {
        null
    }
private val minecraftClientExecutionService =
    gradle.sharedServices.registerIfAbsent(
        "minecraftClientExecution",
        MinecraftFabricTarget.ExclusiveTaskService::class,
    ) {
        maxParallelUsages.set(minecraftClientParallelism)
    }
private val minecraftClientPreparationService =
    if (minecraftClientParallelism == 1) {
        minecraftClientExecutionService
    } else {
        gradle.sharedServices.registerIfAbsent(
            "minecraftClientPreparation",
            MinecraftFabricTarget.ExclusiveTaskService::class,
        ) {
            maxParallelUsages.set(1)
        }
    }
private val minecraftRemapExecutionService =
    gradle.sharedServices.registerIfAbsent(
        "minecraftRemapExecution",
        MinecraftFabricTarget.ExclusiveTaskService::class,
    ) {
        maxParallelUsages.set(1)
    }

if (completeIdeaModelActive) {
    apply(plugin = "idea")
    // Keep typed inventory on the root plugin classpath; applied scripts cannot resolve the Kotlin plugin model.
    /** Reads Git's selected revision and tracked membership without consulting generated IDEA metadata. */
    fun gitOutput(vararg arguments: String): String =
        providers.exec {
            workingDir(rootDir)
            commandLine("git", *arguments)
        }.standardOutput.asText.get()

    /** Creates a path lookup owned by one task action, never shared between parallel projects or builds. */
    fun canonicalFiles(): (File) -> File {
        val files = mutableMapOf<File, File>()
        return { file -> files.getOrPut(file) { file.canonicalFile } }
    }

    /** Identifies absent declared output directories whose producing tasks actually reported NO_SOURCE. */
    fun unproducedSourceOutputs(): Set<File> =
        gradle.taskGraph.allTasks.filter { it.state.noSource }.groupBy { it.project }.flatMap { (dependency, tasks) ->
            val declared = dependency.extensions.findByType<SourceSetContainer>()?.flatMap { it.output.files }.orEmpty().map { it.canonicalFile }.toSet()
            tasks.flatMap { it.outputs.files.files }.map { it.canonicalFile }
                .filter { it in declared && it.exists().not() }
        }.toSet()

    /** Finds authored auxiliary JVM compilations without introducing fixture names or KMP aliases. */
    fun Project.workingAuxiliarySourceSets(): List<SourceSet> {
        if (extensions.findByType<KotlinMultiplatformExtension>() != null) return emptyList()
        val kotlin = extensions.findByType<KotlinJvmProjectExtension>()
        return extensions.findByType<SourceSetContainer>()?.filter { sourceSet ->
            val inputs = kotlin?.target?.compilations?.findByName(sourceSet.name)?.allKotlinSourceSets.orEmpty()
            sourceSet.name !in setOf("main", "test", "jmh") && (sourceSet.java.files + inputs.flatMap { it.kotlin.files }).any { it.extension in setOf("kt", "java") }
        }.orEmpty()
    }

    val dependencyInventories = mutableMapOf<String, TaskProvider<Task>>()
    gradle.projectsEvaluated {
        val revision = gitOutput("rev-parse", "HEAD").trim()
        allprojects.sortedBy { it.path }.forEach { owner ->
            val sourceSets = owner.extensions.findByType<SourceSetContainer>() ?: return@forEach
            if (sourceSets.isEmpty()) return@forEach
            if (owner.extensions.findByType<IdeaModel>() == null) return@forEach
            val output = owner.layout.buildDirectory.file("qodana/dependencies.json")
            dependencyInventories[owner.path] = owner.tasks.register("qodanaDependencyInventory") {
                notCompatibleWithConfigurationCache("Reads this project's configured compiler and resolution model.")
                outputs.file(output)
                outputs.upToDateWhen { false }
                dependsOn(sourceSets.map { it.output })
                mustRunAfter(owner.tasks.named("ideaModule"))
                doLast {
                    val kotlin = owner.extensions.findByType<KotlinJvmProjectExtension>()
                    val multiplatform = owner.extensions.findByType<KotlinMultiplatformExtension>()
                    val compilations = kotlin?.target?.compilations.orEmpty() + multiplatform?.targets
                        ?.filter { it.platformType == KotlinPlatformType.jvm }?.flatMap { it.compilations }.orEmpty()
                    val canonical = canonicalFiles()
                    val declarations = sourceSets.associate { sourceSet ->
                        val matching = compilations.filter { it.defaultSourceSet.name == sourceSet.name }
                        require(matching.size <= 1) { "Ambiguous JVM compiler dependencies: ${owner.path}:${sourceSet.name}" }
                        val compilation = matching.singleOrNull()
                        val runtimeName = if (compilation == null) sourceSet.runtimeClasspathConfigurationName else requireNotNull(compilation.runtimeDependencyConfigurationName)
                        val runtimeFiles = if (compilation == null) sourceSet.runtimeClasspath else requireNotNull(compilation.runtimeDependencyFiles)
                        val classpaths = listOf(
                            Triple("compile", compilation?.compileDependencyConfigurationName ?: sourceSet.compileClasspathConfigurationName, compilation?.compileDependencyFiles ?: sourceSet.compileClasspath),
                            Triple("runtime", runtimeName, runtimeFiles),
                        )
                        // Resolve only while executing a task owned by this project, including parallel builds.
                        val artifacts = classpaths.flatMap { (_, name, _) -> owner.configurations.getByName(name).incoming.artifacts.artifacts }
                            .distinctBy { canonical(it.file) }.sortedBy { it.id.displayName }.map { artifact ->
                                val identity = when (val component = artifact.id.componentIdentifier) {
                                    is ProjectComponentIdentifier -> mapOf("project" to component.projectPath)
                                    is ModuleComponentIdentifier -> mapOf("identity" to "${component.group}:${component.module}:${component.version}:${artifact.file.name}")
                                    else -> mapOf("identity" to component.displayName)
                                }
                                identity + mapOf("path" to canonical(artifact.file).invariantSeparatorsPath)
                            }
                        sourceSet.name to mapOf(
                            "classpaths" to classpaths.associate { (role, name, _) -> role to name },
                            "files" to classpaths.associate { (_, name, files) -> name to files.files.map { canonical(it).invariantSeparatorsPath }.distinct() },
                            "artifacts" to artifacts,
                        )
                    }
                    output.get().asFile.apply {
                        parentFile.mkdirs()
                        writeText(JsonOutput.toJson(mapOf("revision" to revision, "project" to owner.path, "compilations" to declarations)) + "\n")
                    }
                }
            }
        }
    }

    tasks.register("qodanaDeclarationInventory") {
        group = "verification"
        description = "Recreates revision-bound JVM compiler root, SDK and dependency expectations from Gradle declarations."
        notCompatibleWithConfigurationCache("Reads the complete configured project and resolution model.")
        outputs.file(layout.buildDirectory.file("qodana/declarations.json"))
        outputs.upToDateWhen { false }
        dependsOn(provider {
            allprojects.filter { it.plugins.hasPlugin("me.champeau.jmh") }.map { it.tasks.named("jmhClasses") } +
                allprojects.flatMap { owner -> owner.extensions.findByType<SourceSetContainer>()?.map { it.output }.orEmpty() } + dependencyInventories.values
        })
        mustRunAfter(provider { allprojects.mapNotNull { it.tasks.findByName("ideaModule") } })
        doLast {
            val changedTrackedSources = gitOutput("diff", "--name-status", "--no-renames", "HEAD")
            require(changedTrackedSources.isBlank()) {
                "Declaration acceptance requires the selected revision's clean tracked sources. Changed tracked paths:\n$changedTrackedSources"
            }
            val revision = gitOutput("rev-parse", "HEAD").trim()
            val dependencyInputs = dependencyInventories.mapValues { (project, task) ->
                val input = JsonSlurper().parse(task.get().outputs.files.singleFile) as Map<*, *>
                require(input["revision"] == revision && input["project"] == project) { "Dependency inventory differs from the selected project revision: $project" }
                input["compilations"] as Map<*, *>
            }
            // All producers have completed; these maps live only for this action's immutable filesystem snapshot.
            val canonical = canonicalFiles()
            val repositoryRoot = rootDir.canonicalFile.toPath()
            val fileHashes = mutableMapOf<File, String>()
            val directoryFiles = mutableMapOf<File, Map<String, String>>()
            val buffer = ByteArray(128 * 1024)

            /** Returns a canonical repository path, rejecting linked roots outside the selected checkout. */
            fun File.repositoryPath(): String {
                val path = canonical(this).toPath()
                require(path.startsWith(repositoryRoot) && path != repositoryRoot) { "Declaration path must be inside the repository: $this" }
                return repositoryRoot.relativize(path).toString().replace(File.separatorChar, '/')
            }

            /** Hashes current bytes once per physical file or directory, bounding memory even for large game libraries. */
            fun File.sha256(): String = fileHashes.getOrPut(canonical(this)) {
                val digest = MessageDigest.getInstance("SHA-256")
                if (isDirectory) {
                    val files = walkTopDown().filter { it.isFile }.associate { it.relativeTo(this).invariantSeparatorsPath to it.sha256() }
                    digest.update(JsonOutput.toJson(files.toSortedMap()).toByteArray(Charsets.UTF_8))
                } else {
                    inputStream().use { stream ->
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                        }
                    }
                }
                HexFormat.of().formatHex(digest.digest())
            }

            /** Captures each current directory's membership once, preserving canonical repository paths. */
            fun File.declarationFiles(): Map<String, String> = directoryFiles.getOrPut(canonical(this)) {
                if (isDirectory) walkTopDown().filter { it.isFile }.map { it.repositoryPath() to it.sha256() }.sortedBy { it.first }.toMap() else emptyMap()
            }

            val tracked = gitOutput("ls-files", "-z").split('\u0000').filter(String::isNotEmpty).sorted().associateWith { file(it).sha256() }
            val absentOutputs = unproducedSourceOutputs()

            /**
             * Resolves actual compiler/runtime edges while omitting owner outputs and absent source-set outputs from NO_SOURCE tasks.
             * Missing required libraries still fail their byte inventory instead of disappearing from analysis.
             */
            fun Project.declarationDependencies(sourceSet: SourceSet): Map<String, Any> {
                val sourceSets = extensions.getByType<SourceSetContainer>()
                val ownOutputs = sourceSets.flatMap { declared -> declared.output.files.map { it.canonicalFile to declared.name } }.toMap()
                val input = dependencyInputs.getValue(path)[sourceSet.name] as Map<*, *>
                val classpaths = (input["classpaths"] as Map<*, *>).entries.associate { (role, name) -> role as String to name as String }
                val artifacts = (input["artifacts"] as List<*>).map { it as Map<*, *> }
                val dependencies = (input["files"] as Map<*, *>).entries.associate { (name, paths) ->
                    val files = (paths as List<*>).map { canonical(File(it as String)) }.toSet() - absentOutputs
                    val requiredFiles = files - ownOutputs.keys
                    val ownDependencies = (files.intersect(ownOutputs.keys).map { ownOutputs.getValue(it) }.toSet() - sourceSet.name).map { source ->
                        val primary = source == "main" || extensions.findByType<KotlinMultiplatformExtension>()?.targets
                            ?.filter { it.platformType == KotlinPlatformType.jvm }?.flatMap { it.compilations }
                            ?.any { it.name == "main" && it.defaultSourceSet.name == source } == true
                        val module = extensions.getByType<IdeaModel>().module.name
                        mapOf("kind" to "Module", "identity" to if (primary) module else "$source-$module", "project" to path)
                    }
                    val resolved = artifacts.filter { File(it["path"] as String) in requiredFiles }
                    val resolvedFiles = resolved.map { File(it["path"] as String) }.toSet()
                    val identities = resolved.map { artifact ->
                        val dependencyProject = artifact["project"] as String?
                        if (dependencyProject == null) {
                            val library = File(artifact["path"] as String)
                            mapOf("kind" to "Library", "identity" to artifact["identity"] as String, "path" to library.invariantSeparatorsPath, "sha256" to library.sha256())
                        } else {
                            val dependency = rootProject.project(dependencyProject)
                            mapOf("kind" to "Module", "identity" to dependency.extensions.getByType<IdeaModel>().module.name, "project" to dependencyProject)
                        }
                    }.distinct() + (requiredFiles - resolvedFiles).sortedBy { it.path }.map { file ->
                        mapOf("kind" to "Library", "identity" to "file:${file.path}", "path" to file.invariantSeparatorsPath, "sha256" to file.sha256())
                    }
                    name as String to (identities + ownDependencies)
                }
                return mapOf("classpaths" to classpaths, "dependencies" to dependencies)
            }

            val projects = allprojects.sortedBy { it.path }.map { owner ->
                val idea = owner.extensions.findByType<IdeaModel>()?.module
                val sourceSets = owner.extensions.findByType<SourceSetContainer>()
                val kotlin = owner.extensions.findByType<KotlinJvmProjectExtension>()
                val multiplatform = owner.extensions.findByType<KotlinMultiplatformExtension>()
                val platformCompilations = multiplatform?.targets?.filter { it.platformType == KotlinPlatformType.jvm }?.flatMap { it.compilations }.orEmpty()
                val roots = sourceSets?.flatMap { sourceSet ->
                    val matching = platformCompilations.filter { it.name == sourceSet.name || it.defaultSourceSet.name == sourceSet.name }
                    val inputs = kotlin?.target?.compilations?.findByName(sourceSet.name)?.allKotlinSourceSets.orEmpty() + matching.flatMap { it.allKotlinSourceSets }
                    val test = sourceSet.name != "main" && matching.none { it.name == "main" }
                    listOf(
                        Triple(if (test) "TestSource" else "Source", sourceSet.java.srcDirs + inputs.flatMap { it.kotlin.srcDirs }, sourceSet.java.files + inputs.flatMap { it.kotlin.files }),
                        Triple(if (test) "TestResource" else "Resource", sourceSet.resources.srcDirs + inputs.flatMap { it.resources.srcDirs }, sourceSet.resources.files + inputs.flatMap { it.resources.files }),
                    ).flatMap { (kind, directories, compilerInputs) ->
                        val selectedInputs = compilerInputs.map { canonical(it).toPath() }.distinct()
                        directories.map { directory ->
                            val directoryPath = directory.canonicalFile.toPath()
                            val generated = directoryPath.startsWith(owner.layout.buildDirectory.get().asFile.canonicalFile.toPath())
                            val files = directory.declarationFiles()
                            require(generated || tracked.keys.containsAll(files.keys)) { "Authored compiler roots must belong to the selected revision: ${owner.path}: $directory" }
                            require((generated && files.keys.any { it in tracked }).not()) { "Authored compiler inputs must not be hidden under build: $directory" }
                            val selected = selectedInputs.filter { it.startsWith(directoryPath) }.map { it.toFile().repositoryPath() }.sorted()
                            mapOf("kind" to kind, "path" to directory.repositoryPath(), "exists" to directory.isDirectory, "generated" to generated, "files" to files, "inputs" to selected, "sourceSets" to listOf(sourceSet.name))
                        }
                    }
                }.orEmpty().distinct()
                val outputs = sourceSets?.flatMap { sourceSet ->
                    val production = sourceSet.name == "main" || platformCompilations.any { it.name == "main" && it.defaultSourceSet.name == sourceSet.name }
                    sourceSet.output.files.sortedBy { it.repositoryPath() }.map { directory ->
                        mapOf("sourceSet" to sourceSet.name, "production" to production, "classes" to sourceSet.output.classesDirs.files.any { it.canonicalFile == directory.canonicalFile },
                            "path" to directory.repositoryPath(), "exists" to directory.isDirectory, "files" to directory.declarationFiles())
                    }
                }.orEmpty()
                val main = kotlin?.target?.compilations?.findByName("main")
                    ?: multiplatform?.targets?.findByName("jvm")?.compilations?.findByName("main")
                val commonSourceSets = if (multiplatform == null) emptyList() else {
                    main?.allKotlinSourceSets.orEmpty().filter { it != main?.defaultSourceSet }.sortedBy { it.name }.map { sourceSet ->
                        mapOf(
                            "name" to sourceSet.name,
                            "dependsOn" to sourceSet.dependsOn.map { it.name }.sorted(),
                            "kotlinRoots" to sourceSet.kotlin.srcDirs.map { it.repositoryPath() }.sorted(),
                            "resourceRoots" to sourceSet.resources.srcDirs.map { it.repositoryPath() }.sorted(),
                            "kotlinInputs" to sourceSet.kotlin.files.map { it.repositoryPath() }.sorted(),
                            "resourceInputs" to sourceSet.resources.files.map { it.repositoryPath() }.sorted(),
                        )
                    }
                }
                val compiler = main?.compileTaskProvider?.name?.let { owner.tasks.named<KotlinJvmCompile>(it).get() }
                val kotlinCompilers = owner.tasks.withType<KotlinJvmCompile>().associate { task ->
                    task.name to task.kotlinJavaToolchain.javaVersion.get().majorVersion.toInt()
                }
                val javaCompilers = owner.tasks.withType<JavaCompile>().associate { task ->
                    task.name to task.javaCompiler.get().metadata
                }
                val compilerToolchain = if (kotlinCompilers.isEmpty() && javaCompilers.isEmpty()) {
                    null
                } else {
                    val specification = owner.extensions.getByType<JavaPluginExtension>().toolchain
                    val metadata = owner.extensions.getByType<JavaToolchainService>().launcherFor(specification).get().metadata
                    val installation = metadata.installationPath.asFile.canonicalFile
                    require(kotlinCompilers.values.all { it == metadata.languageVersion.asInt() }) {
                        "Kotlin compiler SDK versions differ from the project toolchain: ${owner.path}: $kotlinCompilers"
                    }
                    require(javaCompilers.values.all { it.installationPath.asFile.canonicalFile == installation }) {
                        "Java compiler SDK installations differ from the project toolchain: ${owner.path}"
                    }
                    mapOf(
                        "java" to metadata.languageVersion.asInt(),
                        "vendor" to metadata.vendor,
                        "runtimeVersion" to metadata.javaRuntimeVersion,
                        "installation" to installation.invariantSeparatorsPath,
                        "kotlinCompilers" to kotlinCompilers,
                        "javaCompilers" to javaCompilers.keys.sorted(),
                    )
                }
                val configuredApi = kotlin?.explicitApi ?: multiplatform?.explicitApi
                val explicitApi = compiler?.compilerOptions?.freeCompilerArgs?.get()?.lastOrNull { it.startsWith("-Xexplicit-api=") }?.substringAfter('=')
                    ?: when (configuredApi) {
                        ExplicitApiMode.Strict -> "strict"
                        ExplicitApiMode.Warning -> "warning"
                        ExplicitApiMode.Disabled -> "disable"
                        null -> null
                    }
                require(explicitApi == null || explicitApi in setOf("strict", "warning", "disable")) { "Unsupported explicit API compiler mode: $explicitApi" }
                val friends = compiler?.friendPaths?.files.orEmpty().map { it.canonicalFile }.distinct().sortedBy { it.path }.map { input ->
                    require(input.exists() || input in absentOutputs) { "Missing required Kotlin friend input: ${owner.path}: $input" }
                    mapOf("path" to input.canonicalPath.replace(File.separatorChar, '/'), "exists" to input.exists(), "sha256" to input.takeIf { it.exists() }?.sha256())
                }
                val testCompilations = sourceSets.orEmpty().filter { sourceSet ->
                    sourceSet.name != "main" && platformCompilations.none { it.name == "main" && it.defaultSourceSet.name == sourceSet.name } &&
                        roots.any { sourceSet.name in it["sourceSets"] as List<*> && it["exists"] == true && it["generated"] == false && (it["inputs"] as List<*>).isNotEmpty() }
                }.map { sourceSet ->
                    val compilation = (kotlin?.target?.compilations.orEmpty() + platformCompilations)
                        .singleOrNull { it.defaultSourceSet.name == sourceSet.name }
                    val task = compilation?.compileTaskProvider?.name?.let { owner.tasks.named<KotlinJvmCompile>(it).get() }
                    val testExplicitApi = task?.compilerOptions?.freeCompilerArgs?.get()?.lastOrNull { it.startsWith("-Xexplicit-api=") }?.substringAfter('=')
                    val compilerFriends = task?.friendPaths?.files.orEmpty().map { it.canonicalFile }.distinct().sortedBy { it.path }.map { input ->
                        require(input.exists() || input in absentOutputs) { "Missing required Kotlin friend input: ${owner.path}:${sourceSet.name}: $input" }
                        mapOf("path" to input.invariantSeparatorsPath, "exists" to input.exists(), "sha256" to input.takeIf { it.exists() }?.sha256())
                    }
                    mapOf(
                        "sourceSet" to sourceSet.name,
                        "roots" to roots.filter { sourceSet.name in it["sourceSets"] as List<*> }.map { source ->
                            source + mapOf("kind" to if ((source["kind"] as String).endsWith("Resource")) "TestResource" else "TestSource")
                        },
                        "compiler" to task?.let { mapOf("moduleName" to it.compilerOptions.moduleName.get(), "jvmTarget" to it.compilerOptions.jvmTarget.get().target,
                            "explicitApi" to testExplicitApi, "friends" to compilerFriends, "expectActualClasses" to it.compilerOptions.freeCompilerArgs.get().contains("-Xexpect-actual-classes")) },
                    ) + owner.declarationDependencies(sourceSet)
                }
                mapOf(
                    "project" to owner.path,
                    "module" to idea?.name,
                    "directory" to owner.projectDir.takeUnless { it.canonicalFile == rootDir.canonicalFile }?.repositoryPath(),
                    "iml" to idea?.outputFile?.repositoryPath(),
                    "native" to (owner.path in minecraftTargetByProjectPath),
                    "roots" to roots.map { entry ->
                        val production = roots.firstOrNull { it["path"] == entry["path"] && it["kind"] in setOf("Source", "Resource") }
                        val selected = production ?: entry
                        val sameKind = roots.filter { it["path"] == entry["path"] && it["kind"].toString().removePrefix("Test") == selected["kind"].toString().removePrefix("Test") }
                        selected + mapOf(
                            "inputs" to sameKind.flatMap { it["inputs"] as List<*> }.distinct().sortedBy { it.toString() },
                            "sourceSets" to sameKind.flatMap { it["sourceSets"] as List<*> }.distinct().sortedBy { it.toString() },
                        )
                    }.distinct(),
                    "outputs" to outputs,
                    "defaultSourceSet" to main?.defaultSourceSet?.name,
                    "sourceSetDependencies" to main?.defaultSourceSet?.dependsOn.orEmpty().map { it.name }.sorted(),
                    "commonSourceSets" to commonSourceSets,
                    "compiler" to compiler?.let { mapOf("moduleName" to it.compilerOptions.moduleName.get(), "jvmTarget" to it.compilerOptions.jvmTarget.get().target, "explicitApi" to explicitApi, "friends" to friends,
                        "expectActualClasses" to it.compilerOptions.freeCompilerArgs.get().contains("-Xexpect-actual-classes")) },
                    "compilerToolchain" to compilerToolchain,
                    "productionCompilations" to sourceSets.orEmpty().filter { sourceSet ->
                        sourceSet.name == "main" || platformCompilations.any { it.name == "main" && it.defaultSourceSet.name == sourceSet.name }
                    }.map { sourceSet ->
                        mapOf("sourceSet" to sourceSet.name) + owner.declarationDependencies(sourceSet)
                    },
                    "testCompilations" to testCompilations,
                    "jmh" to (owner.plugins.hasPlugin("me.champeau.jmh") && sourceSets?.findByName("jmh") != null),
                    "auxiliarySourceSets" to owner.workingAuxiliarySourceSets().map { it.name }.sorted(),
                )
            }
            val owners = allprojects.filter { it.plugins.hasPlugin("me.champeau.jmh") }.sortedBy { it.path }.map { owner ->
                val sourceSets = owner.extensions.getByType<SourceSetContainer>()
                val kotlin = owner.extensions.findByType<KotlinJvmProjectExtension>()
                val idea = owner.extensions.getByType<IdeaModel>().module
                val jmh = sourceSets.getByName("jmh")
                val java = owner.extensions.getByType<JavaPluginExtension>().toolchain.languageVersion.get().asInt()
                val compiler = owner.extensions.getByType<JavaToolchainService>().launcherFor {
                    languageVersion.set(owner.extensions.getByType<JavaPluginExtension>().toolchain.languageVersion)
                }.get().metadata
                val roots = (listOf("main", "test", "jmh") + owner.workingAuxiliarySourceSets().map { it.name }).flatMap { sourceSetName ->
                    val sourceSet = sourceSets.getByName(sourceSetName)
                    val kotlinSets = kotlin?.target?.compilations?.findByName(sourceSetName)?.allKotlinSourceSets.orEmpty()
                    val inputs = if (sourceSetName == "main") kotlinSets else kotlinSets - kotlin?.target?.compilations?.findByName("main")?.allKotlinSourceSets.orEmpty()
                    val sourceRoots = sourceSet.java.srcDirs + inputs.flatMap { it.kotlin.srcDirs }
                    val resourceRoots = sourceSet.resources.srcDirs + inputs.flatMap { it.resources.srcDirs }
                    val test = sourceSetName != "main"
                    listOf((if (test) "TestSource" else "Source") to sourceRoots, (if (test) "TestResource" else "Resource") to resourceRoots).flatMap { (kind, directories) ->
                        directories.sortedBy { it.repositoryPath() }.map { directory ->
                            val generated = directory.canonicalFile.toPath().startsWith(owner.layout.buildDirectory.get().asFile.canonicalFile.toPath())
                            // Authored declarations under build must fail rather than disappear inside IDEA's default exclusion.
                            require(generated.not() || directory.walkTopDown().none { it.isFile && it.extension in setOf("kt", "java") }) {
                                "JMH declarations must not hide authored compiler inputs under build: $directory"
                            }
                            val files = directory.declarationFiles()
                            require(tracked.keys.containsAll(files.keys)) { "Authored JMH model roots must belong to the selected revision: ${owner.path}: $directory" }
                            mapOf(
                                "sourceSet" to sourceSetName,
                                "kind" to kind,
                                "path" to directory.repositoryPath(),
                                "exists" to directory.isDirectory,
                                "generated" to generated,
                                "files" to files,
                            )
                        }
                    }
                }.let { declarations ->
                    declarations.map { entry ->
                        declarations.firstOrNull { it["path"] == entry["path"] && it["kind"] in setOf("Source", "Resource") } ?: entry
                    }
                }.distinctBy { it["kind"] to it["path"] }
                val dependencies = owner.declarationDependencies(jmh)
                mapOf(
                    "project" to owner.path,
                    "directory" to owner.projectDir.repositoryPath(),
                    "module" to "jmh-${idea.name}",
                    "iml" to idea.outputFile.resolveSibling("jmh-${idea.name}.iml").repositoryPath(),
                    "java" to java,
                    "toolchain" to mapOf("vendor" to compiler.vendor, "runtimeVersion" to compiler.javaRuntimeVersion, "installation" to compiler.installationPath.asFile.canonicalPath.replace(File.separatorChar, '/')),
                    "roots" to roots.filter { it["sourceSet"] == "jmh" },
                    "compilations" to kotlin?.target?.compilations?.map { compilation ->
                        mapOf("name" to compilation.name, "sourceSets" to compilation.allKotlinSourceSets.map { it.name }.sorted(), "associatedWith" to compilation.associatedCompilations.map { it.name }.sorted())
                    }.orEmpty(),
                ) + dependencies
            }
            val auxiliary = allprojects.sortedBy { it.path }.flatMap { owner ->
                val idea = owner.extensions.findByType<IdeaModel>()?.module
                val kotlin = owner.extensions.findByType<KotlinJvmProjectExtension>()
                val mainKotlin = kotlin?.target?.compilations?.findByName("main")?.allKotlinSourceSets.orEmpty()
                owner.workingAuxiliarySourceSets().sortedBy { it.name }.map { sourceSet ->
                    val module = requireNotNull(idea)
                    val inputs = kotlin?.target?.compilations?.findByName(sourceSet.name)?.allKotlinSourceSets.orEmpty() - mainKotlin
                    val roots = listOf(
                        "TestSource" to (sourceSet.java.srcDirs + inputs.flatMap { it.kotlin.srcDirs }),
                        "TestResource" to (sourceSet.resources.srcDirs + inputs.flatMap { it.resources.srcDirs }),
                    ).flatMap { (kind, directories) -> directories.sortedBy { it.repositoryPath() }.mapNotNull { directory ->
                        val relative = directory.repositoryPath()
                        val generated = directory.canonicalFile.toPath().startsWith(owner.layout.buildDirectory.get().asFile.canonicalFile.toPath())
                        val authored = tracked.keys.any { it.startsWith("$relative/") }
                        require((generated && authored).not()) { "Auxiliary compiler inputs must not be hidden under build: $directory" }
                        if (generated) return@mapNotNull null
                        val files = directory.declarationFiles()
                        require(tracked.keys.containsAll(files.keys)) { "Authored auxiliary roots must belong to the selected revision: ${owner.path}: $directory" }
                        mapOf("sourceSet" to sourceSet.name, "kind" to kind, "path" to relative, "exists" to directory.isDirectory, "generated" to false, "files" to files)
                    } }.distinctBy { it["kind"] to it["path"] }
                    val outputs = sourceSet.output.classesDirs.files.sortedBy { it.repositoryPath() }.map { directory ->
                        val files = directory.declarationFiles()
                        mapOf("path" to directory.repositoryPath(), "exists" to directory.isDirectory, "files" to files)
                    }
                    require(outputs.any { (it["files"] as Map<*, *>).isNotEmpty() }) { "Working auxiliary compilation produced no classes or metadata: ${owner.path}:${sourceSet.name}" }
                    val name = "${sourceSet.name}-${module.name}"
                    mapOf("project" to owner.path, "sourceSet" to sourceSet.name, "directory" to owner.projectDir.repositoryPath(), "module" to name,
                        "java" to owner.extensions.getByType<JavaPluginExtension>().toolchain.languageVersion.get().asInt(),
                        "iml" to module.outputFile.resolveSibling("$name.iml").repositoryPath(), "roots" to roots, "outputs" to outputs) + owner.declarationDependencies(sourceSet)
                }
            }
            require(owners.isNotEmpty()) { "The complete model must discover configured working JMH owners." }
            val inventory = mapOf("revision" to revision, "tracked" to tracked, "projects" to projects, "owners" to owners, "auxiliary" to auxiliary, "taskGraph" to gradle.taskGraph.allTasks.map { it.path })
            val output = layout.buildDirectory.file("qodana/declarations.json").get().asFile
            output.parentFile.mkdirs()
            output.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(inventory)) + "\n")
            logger.lifecycle("Inventoried ${owners.size} declared JMH owners independently of generated IDEA and Qodana metadata.")
        }
    }

    apply(from = rootProject.file("gradle/qodana-idea-model.gradle.kts"))

}

allprojects {
    group = rootProject.group
    version = rootProject.version

    // Each project can own a Node.js setup task. Use the same settings repository as Yarn.
    plugins.withType<NodeJsPlugin> {
        extensions.configure<NodeJsEnvSpec> { downloadBaseUrl.unset() }
    }
    plugins.withType<WasmNodeJsPlugin> {
        extensions.configure<WasmNodeJsEnvSpec> { downloadBaseUrl.unset() }
    }
}

subprojects {
    if (file("build.gradle.kts").isFile.not()) {
        return@subprojects
    }

    // Each module starts a short-lived Dokka worker. Keep the site aggregator on the normal JVM profile.
    if (providers.environmentVariable("GITHUB_ACTIONS").orNull.toBoolean()) {
        pluginManager.withPlugin("org.jetbrains.dokka") {
            extensions.configure<DokkaExtension> {
                dokkaGeneratorIsolation.set(ProcessIsolation { jvmArgs.add("-XX:TieredStopAtLevel=1") })
            }
        }
    }

    if (path in multiplatformProjectPaths) {
        val hasWasmTarget = path in wasmProjectPaths
        val hasJvmTarget = path in legacyJvmMultiplatformProjectPaths || path == ":integration:web"
        val published = path in releaseArtifactByProjectPath
        apply(plugin = "org.jetbrains.kotlin.multiplatform")
        if (published) {
            apply(plugin = "maven-publish")
            apply(plugin = "com.vanniktech.maven.publish")
            apply(plugin = "org.jetbrains.dokka")
        }
        if (hasJvmTarget) apply(plugin = "org.jetbrains.kotlinx.kover")
        apply(plugin = "org.jmailen.kotlinter")
        apply(plugin = "dev.detekt")
        val baseline = baselineJavaVersion

        extensions.configure<KotlinMultiplatformExtension> {
            explicitApi()
            if (hasJvmTarget) {
                jvmToolchain(baseline)
                jvm()
            }
            fun KotlinJsTargetDsl.configureBrowserTarget() {
                compilerOptions {
                    freeCompilerArgs.add("-Xklib-relative-path-base=${rootDir.absolutePath}")
                }
                browser {
                    testTask {
                        useKarma {
                            useChromeHeadless()
                            useConfigDirectory(rootProject.file("gradle/karma.config.d"))
                        }
                    }
                }
            }
            if (hasWasmTarget) wasmJs { configureBrowserTarget() }
            js {
                configureBrowserTarget()
                if (hasJvmTarget) {
                    nodejs {
                        testTask {
                            useMocha { timeout = "30s" }
                        }
                    }
                }
            }
            compilerOptions {
                allWarningsAsErrors.set(true)
                freeCompilerArgs.addAll("-Xexpect-actual-classes", "-Xexplicit-api=strict")
            }
            sourceSets {
                if (hasWasmTarget) {
                    matching { it.name in setOf("webMain", "webTest", "jsMain", "jsTest", "wasmJsMain", "wasmJsTest") }.configureEach {
                        languageSettings.optIn("kotlin.js.ExperimentalWasmJsInterop")
                    }
                }
                commonMain { kotlin.srcDir("src/main/kotlin") }
                if (hasJvmTarget) jvmTest { kotlin.srcDir("src/test/kotlin") }
            }
            if (published) {
                @OptIn(ExperimentalAbiValidation::class)
                abiValidation()
            }
        }

        tasks.withType<Test>().configureEach { useJUnitPlatform() }
        if (hasJvmTarget) {
            // Fabric nested-jar names remain stable when their producer becomes multiplatform.
            tasks.named<Jar>("jvmJar") { archiveAppendix.set("") }
            extensions.configure<SourceSetContainer> {
                matching { it.name == "jvmTest" }.configureEach {
                    resources.srcDir("src/test/resources")
                }
            }
        }
        tasks.register("test") { dependsOn(if (hasJvmTarget) "jvmTest" else "jsTest") }
        tasks.register("classes") { dependsOn(if (hasJvmTarget) "jvmMainClasses" else "jsMainClasses") }
        if (completeIdeaModelActive && hasJvmTarget) {
            apply(plugin = "idea")
            afterEvaluate {
                val kotlinSources = extensions.getByType<KotlinMultiplatformExtension>().sourceSets
                val javaSources = extensions.getByType<SourceSetContainer>()
                extensions.configure<IdeaModel> {
                    module {
                        sourceDirs = setOf("commonMain", "jvmMain").flatMap { kotlinSources.getByName(it).kotlin.srcDirs }.toSet() + javaSources.getByName("jvmMain").java.srcDirs
                        resourceDirs = setOf("commonMain", "jvmMain").flatMap { kotlinSources.getByName(it).resources.srcDirs }.toSet()
                        testSources.setFrom(setOf("commonTest", "jvmTest").flatMap { kotlinSources.getByName(it).kotlin.srcDirs }, javaSources.getByName("jvmTest").java.srcDirs)
                        testResources.setFrom(setOf("commonTest", "jvmTest").flatMap { kotlinSources.getByName(it).resources.srcDirs }, javaSources.getByName("jvmTest").resources.srcDirs)
                        scopes["PROVIDED"] = mapOf("plus" to listOf(configurations.getByName("jvmCompileClasspath")), "minus" to emptyList())
                        scopes["RUNTIME"] = mapOf("plus" to listOf(configurations.getByName("jvmRuntimeClasspath")), "minus" to emptyList())
                        scopes["TEST"] = mapOf("plus" to listOf(configurations.getByName("jvmTestCompileClasspath"), configurations.getByName("jvmTestRuntimeClasspath")), "minus" to emptyList())
                    }
                }
            }
        }
        tasks.matching { it.name in setOf("buildWeb", "verifyWeb", "jsBrowserTest", "wasmJsBrowserTest") }.configureEach {
            usesService(minecraftClientPreparationService)
            if (1 < minecraftClientParallelism) mustRunAfter(selectedMinecraftClientTasks)
        }

        extensions.configure<DetektExtension> {
            buildUponDefaultConfig = true
            config.setFrom(rootProject.file("config/detekt/detekt.yml"))
            source.setFrom(providers.provider {
                this@subprojects.extensions.getByType<KotlinMultiplatformExtension>().sourceSets.map { it.kotlin }
            })
        }
        dependencies.add("detektPlugins", dependencies.project(":quality:detekt-rules"))

        if (published.not()) return@subprojects

        val multiplatformArtifact = releaseArtifactByProjectPath.getValue(path).substringAfter(':')
        val metadataArtifact = if (hasJvmTarget) "$multiplatformArtifact-multiplatform" else multiplatformArtifact
        extensions.configure<MavenPublishBaseExtension> {
            // Assign all target coordinates together after Kotlin creates its publications.
            configure(
                KotlinMultiplatform(
                    javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationHtml"),
                    sourcesJar = SourcesJar.Sources(),
                ),
            )
            publishToMavenCentral()
            checksums(Checksum.MD5, Checksum.SHA1, Checksum.SHA256, Checksum.SHA512)
            excludeSignatureChecksums()
            signAllPublications()
        }
        extensions.configure<PublishingExtension> {
            publications.withType<MavenPublication>().configureEach {
                pom {
                    name.set("Strata ${project.name}")
                    description.set("Platform-neutral declarative UI contracts and retained behavior.")
                    url.set("https://github.com/sya-ri/strata")
                    inceptionYear.set("2026")
                    licenses {
                        license {
                            name.set("The MIT License")
                            url.set("https://opensource.org/licenses/MIT")
                            distribution.set("repo")
                        }
                    }
                    developers {
                        developer {
                            id.set("sya-ri")
                            name.set("sya-ri")
                            url.set("https://github.com/sya-ri")
                        }
                    }
                    scm {
                        connection.set("scm:git:https://github.com/sya-ri/strata.git")
                        developerConnection.set("scm:git:ssh://git@github.com/sya-ri/strata.git")
                        tag.set("v${project.version}")
                        url.set("https://github.com/sya-ri/strata")
                    }
                }
            }
        }
        afterEvaluate {
            extensions.configure<PublishingExtension> {
                publications.withType<MavenPublication>().configureEach {
                    artifactId = when (name) {
                        "wasmJs" -> "$multiplatformArtifact-wasm-js"
                        "jvm" -> multiplatformArtifact
                        "kotlinMultiplatform" -> metadataArtifact
                        else -> "$multiplatformArtifact-$name"
                    }
                }
            }
        }
        extensions.configure<DokkaExtension> {
            dokkaSourceSets.configureEach {
                sourceLink {
                    localDirectory.set(project.layout.projectDirectory)
                    remoteUrl("https://github.com/sya-ri/strata/tree/$sourceRevision/${project.path.removePrefix(":").replace(":", "/")}")
                    remoteLineSuffix.set("#L")
                }
            }
        }
        tasks.withType<GenerateModuleMetadata>().configureEach {
            dependsOn(tasks.matching { it.name.endsWith("DokkaJavadocJar") })
        }
        tasks.named("check") { dependsOn("allMetadataJar", "dokkaGeneratePublicationHtml") }

        tasks.withType<AbstractArchiveTask>().configureEach {
            from(rootProject.file("LICENSE")) {
                into("META-INF")
                rename { "LICENSE-strata" }
            }
        }
        return@subprojects
    }

    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "java-library")
    apply(plugin = "dev.detekt")
    apply(plugin = "org.jmailen.kotlinter")
    minecraftFabricTargets.firstOrNull { target -> path == target.runtimeProjectPath }?.let { target ->
        // Loom must establish the target's mapping mode before these shared inputs can resolve it.
        afterEvaluate {
            listOf(":runtime:remote", ":runtime:minecraft", ":runtime:minecraft-fonts-lwjgl", ":runtime:headless").forEach { dependency ->
                dependencies.add("compileOnly", dependencies.project(dependency))
            }
            listOf(":api", ":runtime:core", ":runtime:remote", ":runtime:headless", ":runtime:minecraft", ":runtime:minecraft-fonts-lwjgl").forEach { dependency ->
                dependencies.add("include", dependencies.project(dependency))
            }
            listOf(":runtime:minecraft", ":runtime:minecraft-fonts-lwjgl", ":runtime:headless").forEach { dependency ->
                dependencies.add("testImplementation", dependencies.project(dependency))
            }
            dependencies.add("runtimeOnly", rootProject.libs.fabric.language.kotlin)
            dependencies.add("testRuntimeOnly", target.loaderDependency)
            dependencies.add("testImplementation", rootProject.libs.junit.jupiter)
            dependencies.add("testRuntimeOnly", rootProject.libs.junit.platform.launcher)
            extensions.configure<LoomGradleExtensionAPI> {
                mods.register("strata") { sourceSet(project.extensions.getByType<SourceSetContainer>().named("main").get()) }
            }
        }
        dependencies.add("compileOnly", target.mixinDependency)
        dependencies.add("compileOnly", canvasMixinExtrasDependency)
        val runtimeRoots = target.allSourceLinkPaths.map { sourcePath -> rootProject.file("$sourcePath/src/main") }.filter { sourceRoot -> sourceRoot != layout.projectDirectory.dir("src/main").asFile }
        val testRoots = target.allSourceLinkPaths.map { sourcePath -> rootProject.file("$sourcePath/src/test") }
            .filter { sourceRoot -> sourceRoot.isDirectory && sourceRoot != layout.projectDirectory.dir("src/test").asFile }
        val nativeRoots = (target.canvasSourcePaths + target.inputSourcePaths + target.uiInputSourcePath + target.serverSourcePaths + target.hudSourcePath + target.worldSourcePaths).map { sourcePath -> rootProject.file("$sourcePath/src/main") }
        extensions.configure<SourceSetContainer> {
            named("main") {
                resources.srcDirs(nativeRoots.map { sourceRoot -> sourceRoot.resolve("resources") })
            }
        }
        extensions.configure<KotlinJvmProjectExtension> {
            sourceSets.named("main") {
                kotlin.srcDirs(runtimeRoots.map { sourceRoot -> sourceRoot.resolve("kotlin") })
            }
            sourceSets.named("test") {
                kotlin.srcDirs(testRoots.map { sourceRoot -> sourceRoot.resolve("kotlin") })
            }
        }
    }
    minecraftFabricTargets.firstOrNull { target -> path == target.integrationProjectPath }?.let { target ->
        val nativeTests = target.canvasTestSourcePaths.map { sourcePath -> rootProject.file("$sourcePath/src/gametest") }
        val gameTestMetadata = mapOf(
            "version" to project.version.toString(),
            "minecraftVersion" to target.version,
            "integrationModId" to "strata-integration-${project.name.replace('.', '-')}",
            "runtimeModId" to "strata",
        )
        tasks.withType<ProcessResources>().matching { it.name == "processGametestResources" }.configureEach {
            inputs.properties(gameTestMetadata)
            filesMatching("fabric.mod.json") { expand(gameTestMetadata) }
        }
        val canvasTestDependencies = dependencies
        configurations.matching { it.name == "gametestCompileOnly" }.configureEach {
            canvasTestDependencies.add(name, target.mixinDependency)
            canvasTestDependencies.add(name, canvasMixinExtrasDependency)
        }
        extensions.configure<SourceSetContainer> {
            matching { it.name == "gametest" }.configureEach {
                resources.srcDirs(nativeTests.map { sourceRoot -> sourceRoot.resolve("resources") })
                if (target.remapped) {
                    val gameTestCompileClasspath = compileClasspath
                    tasks.withType<RemapJarTask>().configureEach {
                        // The integration jar packages GameTest classes whose inherited runtime methods also need mapping.
                        classpath.from(gameTestCompileClasspath)
                    }
                }
            }
        }
        extensions.configure<KotlinJvmProjectExtension> {
            sourceSets.matching { it.name == "gametest" }.configureEach {
                kotlin.srcDirs(nativeTests.map { sourceRoot -> sourceRoot.resolve("kotlin") })
                kotlin.srcDir(rootProject.file("integration/shared/minecraft-fabric/runner/common/src/gametest/kotlin"))
            }
        }
    }
    if (completeIdeaModelActive) {
        apply(plugin = "idea")
    }
    if (path in koverJvmProjectPaths) {
        apply(plugin = "org.jetbrains.kotlinx.kover")
        if (path == ":runtime:minecraft-fonts-lwjgl") {
            // Native receipt comparison belongs to the integration gate, not the CPU coverage dependency graph.
            extensions.configure<KoverProjectExtension> {
                currentProject.instrumentation.disabledForTestTasks.addAll(
                    fontParityComparisonsByVersion.values.map { comparisonPath -> comparisonPath.substringAfterLast(':') },
                )
            }
        }
    }

    tasks.matching { name in setOf("generateWebDemos", "checkWebDemos") }.configureEach {
        usesService(minecraftClientPreparationService)
        if (1 < minecraftClientParallelism) mustRunAfter(selectedMinecraftClientTasks)
    }

    tasks.matching { task -> task.name == "downloadAssets" }.configureEach {
        usesService(minecraftClientPreparationService)
        val assetTaskIndex = selectedMinecraftAssetTasks.indexOf(path)
        if (assetTaskIndex != -1) {
            mustRunAfter(selectedMinecraftAssetTasks.take(assetTaskIndex))
        }
    }
    tasks
        .matching { task ->
            task.name in minecraftClientTaskNames &&
                minecraftTargetByProjectPath[task.project.path]?.integrationProjectPath == task.project.path
        }
        .configureEach {
            val gameTest = project.extensions.getByType<KotlinJvmProjectExtension>().sourceSets.named("gametest")
            val runner = rootProject.file("integration/shared/minecraft-fabric/runner/fabric-client-gametest/src/gametest/kotlin")
            val production = this is ClientProductionRunTask
            val verificationArguments = gameTest.map { sources ->
                if (runner in sources.kotlin.srcDirs) {
                    buildList {
                        // Loom already supplies this property for development client GameTests.
                        if (production) add("-Dfabric.client.gametest")
                        add("-Dfabric.client.gametest.disableNetworkSynchronizer=true")
                    }
                } else {
                    listOf("-Dstrata.clientVerification=true")
                }
            }
            when (this) {
                is ClientProductionRunTask -> jvmArgs.addAll(verificationArguments)
                is JavaExec -> jvmArgumentProviders.add(CommandLineArgumentProvider { verificationArguments.get() })
            }
            usesService(minecraftClientExecutionService)
            minecraftClientResourceService?.let { service ->
                usesService(service)
                doFirst { service.get().acquire(path) }
            }
            val target = checkNotNull(minecraftTargetByProjectPath[project.path])
            usesService(
                gradle.sharedServices.registerIfAbsent(
                    "minecraftClient-${target.version}",
                    MinecraftFabricTarget.ExclusiveTaskService::class,
                ) {
                    maxParallelUsages.set(1)
                },
            )
            minecraftClientHeap?.let { heap ->
                require(heap.matches(Regex("[1-9][0-9]*[kKmMgG]"))) {
                    "strata.minecraftClientHeap must be a positive JVM heap size with a unit"
                }
                when (this) {
                    is ClientProductionRunTask -> jvmArgs.add("-Xmx$heap")
                    is JavaExec -> maxHeapSize = heap
                }
            }
            mustRunAfter(selectedMinecraftAssetTasks)
            val clientTaskIndex = selectedMinecraftClientTasks.indexOf(path)
            if (clientTaskIndex != -1) {
                mustRunAfter(
                    selectedMinecraftClientTasks.take(clientTaskIndex).filter { previous ->
                        minecraftClientParallelism == 1 || previous.startsWith("${target.integrationProjectPath}:")
                    },
                )
            }
            val clientBuildDirectory = project.layout.buildDirectory
            val runDirectory =
                when (this) {
                    is ClientProductionRunTask -> runDir
                    is AbstractRunTask ->
                        project.extensions
                            .getByType<LoomGradleExtensionAPI>()
                            .runConfigs
                            .named("clientGameTest")
                            .flatMap { it.runDirectory }
                    else -> error("Unsupported Minecraft client verification task: $path")
                }
            doFirst {
                FabricClientTestOptions.prepare(clientBuildDirectory.get().asFile, runDirectory.get().asFile)
                logger.lifecycle("Prepared silent Minecraft client test options without initial narrator setup for $path")
            }
        }

    tasks.matching { task -> task.name in setOf("remapJar", "remapSourcesJar") }.configureEach {
        usesService(minecraftRemapExecutionService)
    }

    tasks
        .withType<AbstractArchiveTask>()
        .matching { task -> task.name in setOf("jar", "sourcesJar", "dokkaJavadocJar") }
        .configureEach {
            from(rootProject.file("LICENSE")) {
                into("META-INF")
                rename { "LICENSE-strata" }
            }
        }

    tasks
        .matching { task -> task.name in setOf("jar", "sourcesJar", "dokkaJavadocJar", "remapJar", "remapSourcesJar") }
        .configureEach {
            doLast {
                val archiveTask = this as? AbstractArchiveTask
                    ?: error("Published archive verification requires an AbstractArchiveTask: $path")
                val archive = archiveTask.archiveFile.get().asFile
                ZipFile(archive).use { zip ->
                    val licenseEntries = zip.entries().asSequence().count { entry -> entry.name == "META-INF/LICENSE-strata" }
                    check(licenseEntries == 1) {
                        "Published archive ${archive.name} must contain META-INF/LICENSE-strata exactly once; found $licenseEntries."
                    }
                    if (name in setOf("sourcesJar", "remapSourcesJar")) {
                        val entries = zip.entries().asSequence().map { entry -> entry.name }.toList()
                        check(entries.any { entry -> entry.endsWith(".kt") || entry.endsWith(".java") } && entries.none { entry -> entry.endsWith(".class") }) {
                            "Published sources archive ${archive.name} must contain source files and no compiled classes."
                        }
                    }
                }
            }
        }

    if (this != detektRulesProject) {
        dependencies {
            add("detektPlugins", project(detektRulesProject.path))
        }
    }

    extensions.configure<DetektExtension> {
        buildUponDefaultConfig = true
        val configFile = if (this@subprojects == detektRulesProject) {
            "config/detekt/detekt-rules.yml"
        } else {
            "config/detekt/detekt.yml"
        }
        config.setFrom(rootProject.file(configFile))
        source.setFrom(providers.provider {
            this@subprojects.extensions.getByType<KotlinJvmProjectExtension>().sourceSets.map { it.kotlin }
        })
    }

    val publishableModule = path in publishableProjectPaths
    if (publishableModule) {
        apply(plugin = "com.vanniktech.maven.publish")
        apply(plugin = "org.jetbrains.dokka")
        apply(plugin = "org.jetbrains.dokka-javadoc")
    }

    minecraftTargetByProjectPath[path]?.let { target ->
        // Settings own the filtered Minecraft repositories. Use Loom's marker before the target applies Loom.
        pluginManager.apply(RepositoryManagementPlugin::class.java)
        // Why: Loom otherwise selects native library upgrades using the Gradle daemon's Java instead of this game's toolchain.
        extensions.extraProperties["fabric.loom.runtimeJavaCompatibilityVersion"] = target.javaVersion
        if (path == target.integrationProjectPath) {
            if (providers.gradleProperty("strata.fabric.transportOnly").map(String::toBooleanStrict).getOrElse(false)) {
                require(
                    requestedTaskNames == listOf("$path:runClientGameTest") &&
                        providers.gradleProperty("strata.fabric.address").orNull.isNullOrBlank().not() &&
                        providers.gradleProperty("strata.fabric.run").orNull.isNullOrBlank().not() &&
                        providers.gradleProperty("strata.canvas.scope").orNull == CanvasVerification.Scope.TerminalOnly.argument,
                ) { "Fabric transport-only verification requires a standalone development client, dedicated server and terminal scope." }
                tasks.withType<JavaExec>().matching { it.name == "runClientGameTest" }.configureEach {
                    systemProperty("strata.fabric.transportOnly", true)
                }
            }
            tasks.register<ServerProductionRunTask>("runProductionServerUiTest") {
                group = "verification"
                description = "Starts an isolated production Fabric server for paired public UI acceptance."
                mods.from(project(target.runtimeProjectPath).tasks.named<AbstractArchiveTask>(if (target.remapped) "remapJar" else "jar"))
                runDir.set(layout.dir(providers.gradleProperty("strata.fabric.serverDirectory").map(::File)))
                val runId = providers.gradleProperty("strata.fabric.run")
                // Keep each invocation's bundled inputs separate from fresh worlds and acceptance evidence.
                jvmArgs.add(runId.map {
                    val directory = temporaryDir.resolve("bundler").resolve(UUID.fromString(it).toString())
                    "-DbundlerRepoDir=${directory.absolutePath}"
                })
                jvmArgs.add(runId.map { "-Dstrata.fabric.run=$it" })
                jvmArgs.add(providers.gradleProperty("strata.fabric.serverReceipt").map { "-Dstrata.fabric.receipt=$it" })
                jvmArgs.add(providers.gradleProperty("strata.fabric.serverStop").map { "-Dstrata.fabric.stop=$it" })
                val settingsDirectory = providers.gradleProperty("strata.fabric.serverSettings").map(::File)
                inputs.dir(settingsDirectory)
                // Gradle can clean the task's output directory before launch. Keep the verified bundle with the inputs.
                jvmArgs.addAll(settingsDirectory.map { directory ->
                    val bundle = directory.resolve(".fabric/${target.version}-server.jar")
                    if (bundle.isFile) listOf("-Dfabric.installer.server.gameJar=${bundle.absolutePath}") else emptyList()
                })
                outputs.upToDateWhen { false }
                doFirst {
                    val destination = runDir.get().asFile
                    destination.mkdirs()
                    listOf("eula.txt", "server.properties").forEach { name ->
                        settingsDirectory.get().resolve(name).copyTo(destination.resolve(name), overwrite = true)
                    }
                }
            }
            val productionVerificationLibraries = configurations.register("productionVerificationLibraries") {
                isCanBeConsumed = false
                isCanBeResolved = false
            }
            dependencies.add(
                productionVerificationLibraries.name,
                files(providers.provider {
                    project(":performance-testkit").tasks.named<Jar>("jvmJar").get().archiveFile.get().asFile
                }),
            )
            configurations.matching { it.name == "minecraftTestClientRuntimeLibraries" }.configureEach {
                extendsFrom(productionVerificationLibraries.get())
            }
            tasks.withType<ClientProductionRunTask>().configureEach {
                dependsOn(":performance-testkit:jvmJar")
            }
            val remoteVerification = rootProject.file("integration/shared/minecraft-fabric/transport/verification/src")
            val remoteVerificationFamily = remoteVerification.resolve(target.remoteNetworkFamily.sourceRoot)
            extensions.configure<KotlinJvmProjectExtension> {
                sourceSets.matching { it.name == "gametest" }.configureEach {
                    kotlin.srcDir(rootProject.file("integration/shared/minecraft-fabric/transport/verification/src/gametest/kotlin"))
                    kotlin.srcDir(remoteVerificationFamily.resolve("kotlin"))
                    if (target.remapped) kotlin.srcDir(rootProject.file("integration/shared/minecraft-fabric/transport/verification/src/gui-graphics-scenario/kotlin"))
                }
            }
            extensions.configure<SourceSetContainer> {
                matching { it.name == "gametest" }.configureEach {
                    dependencies.add(implementationConfigurationName, dependencies.project(":performance-testkit"))
                    resources.srcDir(remoteVerificationFamily.resolve("resources"))
                }
            }
            val profileCacheTests = rootProject.file("integration/shared/minecraft-fabric/resources/fabric-client-gametest/src/profile-cache/kotlin")
            val continuousInputTests = rootProject.file("integration/shared/minecraft-fabric/input/fabric-client-gametest/src/continuous-input/kotlin")
            val renderMonitoringTests = rootProject.file("integration/shared/minecraft-fabric/scenarios/fabric-client-gametest/src/render-monitoring/kotlin")
            val nativeComponentCases = rootProject.file("quality/component-benchmarks/src/workload/kotlin")
            val nativeShowcase = rootProject.file("integration/shared/minecraft-fabric/scenarios/gui-extractor/src/gametest/kotlin")
            val continuousScrollTests =
                rootProject.file(
                    if (target.version in legacyScrollTargets) {
                        "integration/shared/minecraft-fabric/input/fabric-client-gametest/src/continuous-input-legacy-scroll/kotlin"
                    } else {
                        "integration/shared/minecraft-fabric/input/fabric-client-gametest/src/continuous-input-directional-scroll/kotlin"
                    },
                )
            extensions.configure<KotlinJvmProjectExtension> {
                sourceSets.matching { sourceSet -> sourceSet.name == "gametest" }.configureEach {
                    kotlin.srcDir(profileCacheTests)
                    kotlin.srcDir(nativeComponentCases)
                    if (setOf(MinecraftFabricTarget.UiFamily.ExtractGui, MinecraftFabricTarget.UiFamily.ExtractHud).contains(target.uiFamily).not()) kotlin.srcDir(nativeShowcase)
                    kotlin.srcDir(continuousInputTests)
                    kotlin.srcDir(renderMonitoringTests)
                    kotlin.srcDir(continuousScrollTests)
                }
            }
            providers.gradleProperty("strata.performance.nativeOutput").orNull?.let { output ->
                val nativeOutput = rootProject.file(output).absoluteFile
                tasks.withType<JavaExec>().configureEach { systemProperty("strata.performance.quick", quickPerformance) }
                tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.performance.quick=$quickPerformance") }
                providers.gradleProperty("strata.performance.sampledImages").orNull?.let { selected ->
                    val sampled = selected.toBooleanStrict()
                    tasks.withType<JavaExec>().configureEach { systemProperty("strata.performance.sampledImages", sampled) }
                    tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.performance.sampledImages=$sampled") }
                }
                providers.gradleProperty("strata.performance.gpuQueries").orNull?.let { selected ->
                    val enabled = selected.toBooleanStrict()
                    tasks.withType<JavaExec>().configureEach { systemProperty("strata.performance.gpuQueries", enabled) }
                    tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.performance.gpuQueries=$enabled") }
                }
                providers.gradleProperty("strata.performance.inactivity").orNull?.let { selected ->
                    require(selected in setOf("minimized", "afk")) { "strata.performance.inactivity must be minimized or afk." }
                    tasks.withType<JavaExec>().configureEach { systemProperty("strata.performance.inactivity", selected) }
                    tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.performance.inactivity=$selected") }
                }
                providers.gradleProperty("strata.performance.workloads").orNull?.let { selected ->
                    tasks.withType<JavaExec>().configureEach { systemProperty("strata.performance.workloads", selected) }
                    tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.performance.workloads=$selected") }
                }
                tasks.withType<JavaExec>().configureEach { systemProperty("strata.performance.nativeOutput", nativeOutput.path) }
                tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.performance.nativeOutput=${nativeOutput.path}") }
                afterEvaluate {
                    tasks.named<ClientProductionRunTask>("runProductionClientGameTest") {
                        // Each receipt retains its actual processed-mod origins across later invocations.
                        runDir.set(layout.buildDirectory.dir("run/native-performance/${UUID.randomUUID()}"))
                        doFirst {
                            check(nativeOutput.resolve("report.json").exists().not() && nativeOutput.resolve("images").exists().not()) { "Use a fresh native performance directory" }
                        }
                    }
                }
            }
            fontParityComparisonsByVersion[target.version]?.let { comparison ->
                tasks.named("check") { dependsOn(comparison) }
            }
        }
    }
    if (path.startsWith(":integration:minecraft-fabric-")) {
        providers.gradleProperty("strata.velocity.performance").orNull?.let { performance ->
            tasks.withType<JavaExec>().configureEach { systemProperty("strata.velocity.performance", performance) }
            tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.velocity.performance=$performance") }
        }
        providers.gradleProperty("strata.velocity.run").orNull?.let { run ->
            tasks.withType<JavaExec>().configureEach { systemProperty("strata.velocity.run", run) }
            tasks.withType<ClientProductionRunTask>().configureEach { jvmArgs.add("-Dstrata.velocity.run=$run") }
        }
    }
    val javaVersion = when (path) {
        ":velocity-api", ":runtime:velocity", ":examples:velocity", ":integration:velocity" -> velocityJavaVersion
        else -> minecraftTargetByProjectPath[path]?.javaVersion ?: baselineJavaVersion
    }

    plugins.withId("me.champeau.jmh") {
        val fixture = extensions.getByType<SourceSetContainer>().named("jmh")
        val fixtureKotlin = extensions.getByType<KotlinJvmProjectExtension>().sourceSets.named("jmh")
        val analysisJava = extensions.getByType<JavaToolchainService>().launcherFor {
            languageVersion.set(JavaLanguageVersion.of(javaVersion))
        }
        tasks.named<Detekt>("detekt") {
            // Standard type resolution covers aliases and references; benchmark sampling belongs to JMH/the kit.
            source(fixtureKotlin.map { it.kotlin })
            libraries.from(fixture.map { it.runtimeClasspath })
            jvmTarget.set(javaVersion.toString())
            jdkHome.set(analysisJava.map { it.metadata.installationPath })
        }
    }

    if (path in setOf(":integration:paper", ":integration:velocity")) {
        val analysisJava = extensions.getByType<JavaToolchainService>().launcherFor {
            languageVersion.set(JavaLanguageVersion.of(javaVersion))
        }
        listOf("main" to "detektMain", "test" to "detektTest").forEach { (sourceSetName, taskName) ->
            val fixture = extensions.getByType<SourceSetContainer>().named(sourceSetName)
            val fixtureKotlin = extensions.getByType<KotlinJvmProjectExtension>().sourceSets.named(sourceSetName)
            tasks.named<Detekt>(taskName) {
                setSource(fixtureKotlin.map { it.kotlin })
                libraries.setFrom(fixture.map { it.compileClasspath }, fixture.map { it.runtimeClasspath })
                jvmTarget.set(javaVersion.toString())
                jdkHome.set(analysisJava.map { it.metadata.installationPath })
            }
        }
        tasks.named("detekt") { dependsOn("detektMain", "detektTest") }
    }

    extensions.configure<JavaPluginExtension> {
        val compatibility = JavaVersion.toVersion(javaVersion)
        sourceCompatibility = compatibility
        targetCompatibility = compatibility
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(javaVersion))
        }
        withSourcesJar()
    }

    if (completeIdeaModelActive && path in minecraftTargetByProjectPath) {
        afterEvaluate {
            val sourceSets = extensions.getByType<SourceSetContainer>()
            val mainSourceSet = sourceSets.named("main").get()
            val testSourceSet = sourceSets.named("test").get()
            val gameTestSourceSet = sourceSets.findByName("gametest")
            extensions.configure<IdeaModel> {
                module {
                    sourceDirs = mainSourceSet.allSource.srcDirs - mainSourceSet.resources.srcDirs
                    resourceDirs = mainSourceSet.resources.srcDirs
                    testSources.setFrom(testSourceSet.allSource.srcDirs - testSourceSet.resources.srcDirs)
                    testResources.setFrom(testSourceSet.resources.srcDirs)
                    if (gameTestSourceSet != null) {
                        testSources.from(gameTestSourceSet.allSource.srcDirs - gameTestSourceSet.resources.srcDirs)
                        testResources.from(gameTestSourceSet.resources.srcDirs)
                    }

                    val compilePlus = requireNotNull(scopes["COMPILE"]?.get("plus")) {
                        "The Gradle IDEA model must expose its compile-plus dependency scope."
                    }
                    compilePlus.add(configurations.getByName(mainSourceSet.compileClasspathConfigurationName))
                    val testPlus = requireNotNull(scopes["TEST"]?.get("plus")) {
                        "The Gradle IDEA model must expose its test-plus dependency scope."
                    }
                    testPlus.add(configurations.getByName(testSourceSet.compileClasspathConfigurationName))
                    if (gameTestSourceSet != null) {
                        testPlus.add(configurations.getByName(gameTestSourceSet.compileClasspathConfigurationName))
                    }
                }
            }
        }
    }

    // Export configured auxiliary JVM inputs through the existing TEST analysis view.
    plugins.withId("java") {
        if (completeIdeaModelActive && extensions.findByType<KotlinMultiplatformExtension>() == null) {
            afterEvaluate {
                val sourceSets = extensions.getByType<SourceSetContainer>()
                val auxiliary = sourceSets.filter { it.name !in setOf("main", "test") }
                val kotlin = extensions.findByType<KotlinJvmProjectExtension>()
                val mainInputs = kotlin?.target?.compilations?.findByName("main")?.allKotlinSourceSets.orEmpty()
                val mainSources = sourceSets.getByName("main").java.srcDirs + mainInputs.flatMap { it.kotlin.srcDirs }
                val mainResources = sourceSets.getByName("main").resources.srcDirs + mainInputs.flatMap { it.resources.srcDirs }
                extensions.configure<IdeaModel> {
                    module {
                        val inputs = auxiliary.flatMap { sourceSet -> kotlin?.target?.compilations?.findByName(sourceSet.name)?.allKotlinSourceSets.orEmpty() - mainInputs }
                        testSources.from((auxiliary.flatMap { it.java.srcDirs } + inputs.flatMap { it.kotlin.srcDirs }).filter { sourceDirs.contains(it).not() && mainSources.contains(it).not() })
                        testResources.from((auxiliary.flatMap { it.resources.srcDirs } + inputs.flatMap { it.resources.srcDirs }).filter { resourceDirs.contains(it).not() && mainResources.contains(it).not() })
                        val testPlus = requireNotNull(scopes["TEST"]?.get("plus"))
                        auxiliary.flatMap { listOf(it.compileClasspathConfigurationName, it.runtimeClasspathConfigurationName) }.forEach { name ->
                            val configuration = configurations.getByName(name)
                            if (testPlus.contains(configuration).not()) testPlus.add(configuration)
                        }
                    }
                }
            }
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release.set(javaVersion)
        options.isWarnings = true
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
    }

    tasks.withType<KotlinJvmCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(javaVersion.toString()))
            allWarningsAsErrors.set(true)
            freeCompilerArgs.add("-Xexplicit-api=strict")
        }
    }

    if (publishableModule) {
        if (minecraftTargetByProjectPath[project.path]?.runtimeProjectPath == project.path) {
            val target = minecraftTargetByProjectPath.getValue(project.path)
            val loaderVersion = target.loaderDependency.get().versionConstraint.requiredVersion
            val mixin = target.mixinDependency.get()
            val mixinVersion = mixin.versionConstraint.requiredVersion
            val mixinGroup = mixin.module.group
            val toolchainManifest = FabricToolchainManifest(loaderVersion, mixinVersion, mixinGroup)
            val languageKotlinVersion = fabricLanguageKotlinVersion
            // Register after the original module script establishes Loom's mapping mode and archive tasks.
            afterEvaluate {
                val archiveTask = tasks.named<AbstractArchiveTask>(if (target.remapped) "remapJar" else "jar")
                val apiVersion =
                    checkNotNull(
                        configurations.getByName(if (target.remapped) "modImplementation" else "implementation")
                            .dependencies.single { it.group == "net.fabricmc.fabric-api" && it.name == "fabric-api" }.version,
                    )
                val runtimeVersion = project.version.toString()
                tasks.named<ProcessResources>("processResources") {
                    val properties = mapOf(
                        "version" to runtimeVersion,
                        "fabricApi" to ">=$apiVersion",
                        "fabricLoader" to loaderVersion,
                        "minecraft" to target.version,
                        "fabricLanguageKotlin" to languageKotlinVersion,
                        "java" to target.javaVersion.toString(),
                    )
                    inputs.properties(properties)
                    filesMatching("fabric.mod.json") { expand(properties) }
                }
                val verifyFabricModArtifact = tasks.register("verifyFabricModArtifact") {
                    group = "verification"
                    description = if (target.remapped) "Verifies the exact remapped Fabric mod metadata and nested common-runtime jars." else "Verifies the exact Fabric mod metadata and nested common-runtime jars."
                    dependsOn(archiveTask)
                    inputs.file(archiveTask.flatMap { task -> task.archiveFile })
                    inputs.property("version", runtimeVersion)
                    inputs.property("fabricLoaderVersion", loaderVersion)
                    inputs.property("fabricApiVersion", apiVersion)
                    inputs.property("minecraftVersion", target.version)
                    inputs.property("fabricLanguageKotlinVersion", languageKotlinVersion)
                    inputs.property("javaVersion", target.javaVersion.toString())
                    doLast {
                        val artifact = archiveTask.get().archiveFile.get().asFile
                        ZipFile(artifact).use { archive ->
                            val entryNames = archive.entries().asSequence().map { entry -> entry.name }.toList()
                            val nestedNames =
                                entryNames
                                    .filter { name -> name.startsWith("META-INF/jars/") && name.endsWith(".jar") }
                                    .map { name -> name.substringAfterLast('/') }
                                    .sorted()
                            val expectedNestedNames =
                                listOf(
                                    "api-$runtimeVersion.jar",
                                    "core-$runtimeVersion.jar",
                                    "remote-$runtimeVersion.jar",
                                    "headless-$runtimeVersion.jar",
                                    "minecraft-$runtimeVersion.jar",
                                    "minecraft-fonts-lwjgl-$runtimeVersion.jar",
                                ).sorted()
                            check(nestedNames == expectedNestedNames) {
                                "Fabric artifact must contain each common runtime jar exactly once: $nestedNames"
                            }

                            val metadataEntries = entryNames.filter { name -> name == "fabric.mod.json" }
                            check(metadataEntries.size == 1) {
                                "Fabric artifact must contain exactly one top-level fabric.mod.json: $metadataEntries"
                            }
                            val metadata =
                                archive.getInputStream(archive.getEntry(metadataEntries.single())).bufferedReader().use { reader ->
                                    JsonSlurper().parse(reader) as Map<*, *>
                                }
                            check(metadata["schemaVersion"] == 1) {
                                "Fabric metadata must use schema version 1."
                            }
                            check(metadata["id"] == "strata") {
                                "Fabric metadata must use the reserved module id."
                            }
                            check(metadata["version"] == runtimeVersion) {
                                "Fabric metadata must contain the expanded project version."
                            }
                            check(metadata["environment"] == "*") {
                                "Fabric metadata must support both environments."
                            }
                            if (target.canvasFamily == MinecraftFabricTarget.CanvasFamily.RenderPearl) {
                                check(metadata["accessWidener"] == "strata-sampled-gui.accesswidener" && "strata-sampled-gui.accesswidener" in entryNames) {
                                    "Exact GUI sampling requires its packaged host access contract."
                                }
                            }
                            check(metadata["name"] == "Strata") {
                                "Fabric metadata must use the stable project name."
                            }
                            check(metadata["description"] == "A declarative Minecraft UI library for Fabric clients and servers.") {
                                "Fabric metadata must contain the shared project description."
                            }
                            check(metadata["authors"] == listOf("sya-ri")) {
                                "Fabric metadata must contain the project author."
                            }
                            check(
                                metadata["contact"] ==
                                    mapOf(
                                        "homepage" to "https://gh.s7a.dev/strata/",
                                        "sources" to "https://github.com/sya-ri/strata",
                                        "issues" to "https://github.com/sya-ri/strata/issues",
                                    ),
                            ) {
                                "Fabric metadata contact links must match the canonical project links."
                            }
                            check(metadata["license"] == "MIT") {
                                "Fabric metadata must declare the MIT license."
                            }
                            check(
                                metadata["entrypoints"] ==
                                    mapOf(
                                        "main" to listOf("dev.s7a.strata.runtime.minecraft.fabric.StrataFabric"),
                                        "client" to listOf("dev.s7a.strata.runtime.minecraft.fabric.StrataFabricClient"),
                                    ),
                            ) {
                                "Fabric metadata must install the shared server and client entrypoints."
                            }
                            check("META-INF/LICENSE-strata" in entryNames) {
                                "Fabric artifact must contain the project license."
                            }
                            val nestedMetadata =
                                (metadata["jars"] as? List<*>)
                                    ?.map { entry ->
                                        val item = entry as? Map<*, *> ?: error("Fabric nested-jar metadata entries must be objects: $entry")
                                        item["file"] as? String ?: error("Fabric nested-jar metadata entries must contain a file path: $entry")
                                    }
                                    ?.sorted()
                            val expectedNestedMetadata = expectedNestedNames.map { name -> "META-INF/jars/$name" }.sorted()
                            check(nestedMetadata == expectedNestedMetadata) {
                                "Fabric metadata must reference each common runtime jar exactly once: $nestedMetadata"
                            }
                            check(
                                metadata["depends"] ==
                                    mapOf(
                                        "fabric-api" to ">=$apiVersion",
                                        "fabricloader" to ">=${loaderVersion}",
                                        "minecraft" to target.version,
                                        "fabric-language-kotlin" to ">=${languageKotlinVersion}",
                                        "java" to ">=${target.javaVersion}",
                                    ),
                            ) {
                                "Fabric metadata dependencies must match the version catalog: ${metadata["depends"]}"
                            }
                        }
                    }
                }
                tasks.named("check") { dependsOn(verifyFabricModArtifact) }
            }
            tasks.matching { task -> task.name == "verifyFabricModArtifact" }.configureEach {
                val artifact = tasks.named<AbstractArchiveTask>(if (target.remapped) "remapJar" else "jar")
                inputs.file(artifact.flatMap { task -> task.archiveFile })
                inputs.property("manifestLoaderVersion", loaderVersion)
                inputs.property("manifestMixinVersion", mixinVersion)
                inputs.property("manifestMixinGroup", mixinGroup)
                doLast {
                    ZipFile(artifact.get().archiveFile.get().asFile).use(toolchainManifest::verify)
                }
            }
            val remoteNetworkingRuntime = rootProject.file("runtime/shared/minecraft-fabric/transport/${target.remoteNetworkFamily.sourceRoot}/src/main")
            extensions.configure<SourceSetContainer> {
                named("main") {
                    resources.srcDir(rootProject.file("runtime/shared/minecraft-fabric/lifecycle/common/src/main/resources"))
                    resources.srcDir(remoteNetworkingRuntime.resolve("resources"))
                }
            }
        }
        extensions.configure<KotlinJvmProjectExtension> {
            @OptIn(ExperimentalAbiValidation::class)
            abiValidation {
                binariesSource.set(MAVEN_PUBLICATIONS)
            }
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        if (project.path == ":runtime:minecraft") {
            systemProperty("strata.minecraftTargetVersions", minecraftFabricTargets.joinToString(",", transform = MinecraftFabricTarget::version))
        }
    }

    if (publishableModule) {
        val artifactId = releaseArtifactByProjectPath.getValue(path).substringAfter(':')
        if (minecraftTargetByProjectPath[path]?.remapped == true) {
            tasks.withType<AbstractArchiveTask>().matching { task -> task.name == "remapSourcesJar" }.configureEach {
                archiveClassifier.set("sources")
            }
            afterEvaluate {
                val rawSources = tasks.named("sourcesJar").get()
                configurations.named("sourcesElements").get().outgoing.artifacts.removeIf { artifact ->
                    rawSources in artifact.buildDependencies.getDependencies(null)
                }
            }
        }
        extensions.configure<MavenPublishBaseExtension> {
            coordinates(group.toString(), artifactId, version.toString())
            configure(
                KotlinJvm(
                    javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationJavadoc"),
                    sourcesJar =
                        if (minecraftTargetByProjectPath[path]?.remapped == true) {
                            SourcesJar.None()
                        } else {
                            SourcesJar.Sources()
                        },
                ),
            )
            publishToMavenCentral()
            checksums(Checksum.MD5, Checksum.SHA1, Checksum.SHA256, Checksum.SHA512)
            excludeSignatureChecksums()
            signAllPublications()
            pom {
                name.set("Strata ${project.name}")
                description.set(
                    "Declarative Minecraft UI with reusable component trees, version-independent layout and state, and headless testing without launching Minecraft.",
                )
                url.set("https://github.com/sya-ri/strata")
                inceptionYear.set("2026")
                licenses {
                    license {
                        name.set("The MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                        distribution.set("repo")
                    }
                }
                developers {
                    developer {
                        id.set("sya-ri")
                        name.set("sya-ri")
                        url.set("https://github.com/sya-ri")
                    }
                }
                scm {
                    connection.set("scm:git:https://github.com/sya-ri/strata.git")
                    developerConnection.set("scm:git:ssh://git@github.com/sya-ri/strata.git")
                    tag.set("v${project.version}")
                    url.set("https://github.com/sya-ri/strata")
                }
                issueManagement {
                    system.set("GitHub")
                    url.set("https://github.com/sya-ri/strata/issues")
                }
            }
        }

        extensions.configure<DokkaExtension> {
            val sourcePaths =
                minecraftFabricTargets
                    .singleOrNull { target -> path == target.runtimeProjectPath }
                    ?.allSourceLinkPaths
                    ?: listOf(path.removePrefix(":").replace(":", "/"))
            dokkaSourceSets.named("main") {
                for (sourcePath in sourcePaths) {
                    val sourceDirectory = rootProject.file("$sourcePath/src/main/kotlin")
                    if (sourceDirectory.isDirectory) {
                        sourceLink {
                            localDirectory.set(sourceDirectory)
                            remoteUrl("https://github.com/sya-ri/strata/tree/$sourceRevision/$sourcePath/src/main/kotlin")
                            remoteLineSuffix.set("#L")
                        }
                    }
                }
            }
        }

        tasks.withType<GenerateModuleMetadata>().configureEach {
            dependsOn("dokkaJavadocJar")
        }

        tasks.named("check").configure {
            dependsOn("dokkaGeneratePublicationJavadoc")
        }
    }
}

private val selectsFontParityComparison =
    requestedTaskNames.any { taskName ->
        fontParityComparisonsByVersion.values.any { comparisonPath -> comparisonPath.substringAfterLast(':') == taskName.substringAfterLast(':') }
    }
if (selectsFontParityClients || selectsFontParityComparison) {
    // Cross-project task-path discovery does not configure an empty parent project before its Kotlin-script children.
    evaluationDependsOn(":integration")
}

private val koverTaskNames = setOf("koverJvmTests", "koverHtmlReport", "koverXmlReport")
if (requestedTaskNames.any { taskName -> taskName.substringAfterLast(':') in koverTaskNames }) {
    koverJvmProjectPaths.forEach(::evaluationDependsOn)
    dependencies {
        koverJvmProjectPaths.forEach { projectPath -> kover(project(projectPath)) }
    }
}

val koverJvmTests = tasks.register("koverJvmTests") {
    group = "verification"
    description = "Runs ordinary JVM test tasks selected for Kover aggregation."
    dependsOn(koverJvmProjectPaths.map { projectPath -> "$projectPath:test" })
}

tasks.matching { task -> task.name in setOf("koverHtmlReport", "koverXmlReport") }.configureEach {
    dependsOn(koverJvmTests)
    doNotTrackState("Aggregate coverage reports are fresh verification evidence.")
}

ciMinecraftTargets.forEach { target ->
    evaluationDependsOn(target.runtimeProjectPath)
    evaluationDependsOn(target.integrationProjectPath)
}
val ciMinecraftCheck = tasks.register("ciMinecraftCheck") {
    group = "verification"
    description = "Runs runtime and loaded-client checks for the exact Minecraft versions selected by strata.minecraftVersions."
    inputs.property("minecraftVersions", ciMinecraftVersions)
    dependsOn(
        ciMinecraftTargets.flatMap { target ->
            listOf("${target.runtimeProjectPath}:check", "${target.integrationProjectPath}:check")
        },
    )
    doFirst {
        check(ciMinecraftVersions.isNotEmpty()) {
            "strata.minecraftVersions must select at least one exact Minecraft version."
        }
        check(ciMinecraftVersions.distinct().size == ciMinecraftVersions.size) {
            "strata.minecraftVersions must not contain duplicate versions: $ciMinecraftVersions"
        }
        val supportedVersions = minecraftFabricTargets.map(MinecraftFabricTarget::version).toSet()
        val unsupportedVersions = ciMinecraftVersions.filterNot(supportedVersions::contains)
        check(unsupportedVersions.isEmpty()) {
            "strata.minecraftVersions contains unsupported versions: $unsupportedVersions"
        }
    }
}

tasks.register("writeCiSourceModel") {
    group = "verification"
    description = "Exports actual shared source consumers for change-scoped CI."
    val destination = layout.buildDirectory.file("github-actions/source-model.json")
    outputs.file(destination)
    outputs.upToDateWhen { false }
    doLast {
        val minecraftSources = minecraftFabricTargets.associate { target ->
            val roots = listOf(target.runtimeProjectPath, target.integrationProjectPath).flatMap { path ->
                val owner = project(path)
                listOf(rootProject.relativePath(owner.projectDir)) +
                    owner.extensions.getByType<SourceSetContainer>().flatMap { source ->
                        source.allSource.srcDirs.map { directory -> rootProject.relativePath(directory) }
                    }
            } + target.allSourceLinkPaths
            target.version to roots.map { it.replace('\\', '/') }.distinct().sorted()
        }
        val documentationProject = project(":integration:docs")
        val documentationSources = (
            documentationProject.extensions.getByType<SourceSetContainer>().flatMap { source ->
                source.allSource.srcDirs.map { directory -> rootProject.relativePath(directory).replace('\\', '/') }
            } + (documentationProject.extensions.getByName("documentationSourceInputs") as FileCollection).files.map { file ->
                rootProject.relativePath(file).replace('\\', '/')
            }
        ).distinct().sorted()
        val webSources = project(":integration:web").extensions.getByType<KotlinMultiplatformExtension>().sourceSets
            .flatMap { source -> source.kotlin.srcDirs + source.resources.srcDirs }
            .map { directory -> rootProject.relativePath(directory).replace('\\', '/') }
            .distinct()
            .sorted()
        val model = mapOf("minecraft" to minecraftSources, "documentation" to documentationSources, "web" to webSources)
        destination.get().asFile.apply {
            parentFile.mkdirs()
            writeText(JsonOutput.prettyPrint(JsonOutput.toJson(model)) + "\n")
        }
    }
}

tasks.named("check") {
    dependsOn(gradle.includedBuild("build-logic").task(":check"))
}

val releaseArtifacts = releasePublicationProjectPaths.flatMap { projectPath ->
    val artifact = releaseArtifactByProjectPath.getValue(projectPath)
    when (projectPath) {
        in legacyJvmMultiplatformProjectPaths -> listOf(artifact, "$artifact-multiplatform", "$artifact-js")
        in multiplatformProjectPaths -> listOf(artifact, "$artifact-js")
        else -> listOf(artifact)
    } + if (projectPath in wasmProjectPaths) listOf("$artifact-wasm-js") else emptyList()
}
val verifyReleasePublicationMatrix =
    tasks.register("verifyReleasePublicationMatrix") {
        group = "verification"
        description = "Verifies configured Maven publications and the modules selected for Central."
        val coordinatesFile = layout.buildDirectory.file("release/maven-coordinates.txt")
        val centralModules = layout.projectDirectory.file("release/central-modules.txt")
        val fabricArtifacts = minecraftFabricTargets.map { releaseArtifactByProjectPath.getValue(it.runtimeProjectPath) }.toSet()
        dependsOn("mavenArtifactInventory")
        inputs.file(coordinatesFile)
        inputs.file(centralModules)
        inputs.property("fabricArtifacts", fabricArtifacts)
        inputs.property("publicationProjectPaths", releasePublicationProjectPaths)
        inputs.property("releaseArtifacts", releaseArtifacts)
        doLast {
            val generatedArtifacts = coordinatesFile.get().asFile.readLines().filter(String::isNotBlank)
            check(releasePublicationProjectPaths.isNotEmpty()) { "The release must publish at least one Maven artifact." }
            check(releasePublicationProjectPaths.distinct().size == releasePublicationProjectPaths.size) {
                "The typed publication matrix contains duplicate project paths."
            }
            check(releasePublicationProjectPaths.all { projectPath -> findProject(projectPath) != null }) {
                "The typed publication matrix contains an unknown Gradle project."
            }
            check(releaseArtifacts.distinct().size == releaseArtifacts.size) {
                "The typed publication matrix contains duplicate Maven artifacts."
            }
            check(generatedArtifacts == releaseArtifacts) {
                "The generated Maven artifact inventory differs from the typed publication matrix."
            }
            val modules = centralModules.asFile.readLines()
            val selected = modules.toSet()
            val expected = generatedArtifacts.toSet() - fabricArtifacts
            check(modules.none(String::isBlank) && modules.size == selected.size) {
                "The Central module list contains blank or duplicate entries."
            }
            check(selected == expected) {
                "Review release/central-modules.txt. Missing ${expected - selected}. Unexpected ${selected - expected}."
            }
        }
    }

tasks.named("check") {
    dependsOn(verifyReleasePublicationMatrix)
}

val publishToMavenLocal =
    tasks.register("publishToMavenLocal") {
        group = "publishing"
        description = "Publishes every configured Strata release artifact to Maven Local."
        dependsOn(releasePublicationProjectPaths.map { projectPath -> "$projectPath:publishToMavenLocal" })
    }

val verifyPublishedAuthoringChecks =
    tasks.register<GradleBuild>("verifyPublishedAuthoringChecks") {
        group = "verification"
        description = "Loads Maven-published authoring rules and analyzes the guide's valid and invalid examples."
        dependsOn(":api:publishToMavenLocal", ":detekt-rules:publishToMavenLocal")
        dir = layout.projectDirectory.dir("release/authoring-checks").asFile
        tasks = listOf("clean", "check")
        startParameter.projectProperties =
            startParameter.projectProperties + mapOf("strataVersion" to project.version.toString())
    }

val verifyPublishedConsumer =
    tasks.register<GradleBuild>("verifyPublishedConsumer") {
        group = "verification"
        description = "Publishes every Maven artifact locally and checks a standalone coordinate-only consumer."
        dependsOn(publishToMavenLocal, verifyMinecraftFabricTargetMatrix, verifyReleasePublicationMatrix, verifyPublishedAuthoringChecks)
        dir = layout.projectDirectory.dir("release/consumer").asFile
        tasks = listOf("clean", "check")
        startParameter.projectProperties =
            startParameter.projectProperties +
                mapOf(
                    "strataVersion" to project.version.toString(),
                    "strataRepresentativeMinecraftVersions" to representativeReleaseMinecraftVersions.joinToString(","),
                )
    }

extensions.configure<StrataReleaseExtension> {
    releaseVersion.set(project.version.toString())
    modrinthProjectId.set(
        providers
            .gradleProperty("strata.modrinthProjectId")
            .orElse(providers.environmentVariable("MODRINTH_PROJECT_ID"))
            .orElse(""),
    )
    modrinthApiBaseUrl.set(
        providers
            .gradleProperty("strata.modrinthApiBaseUrl")
            .orElse("https://api.modrinth.com/v2"),
    )
    releaseNotesFile.set(layout.projectDirectory.file("docs/releases/v${project.version}.md"))
    modrinthProjectMetadataFile.set(layout.projectDirectory.file("release/modrinth-project.json"))
    modrinthProjectBodyFile.set(layout.projectDirectory.file("docs/publication/modrinth-project.md"))
    projectAssetFiles.from(
        layout.projectDirectory.file("icon.png"),
        layout.projectDirectory.file("docs/components/overview.png"),
        layout.projectDirectory.file("docs/components/screen-inventory.png"),
        layout.projectDirectory.file("docs/components/screen-progress.png"),
    )
    mavenArtifacts.set(releaseArtifacts)
    mavenPublicationFiles.set(providers.provider {
        releasePublicationProjectPaths.flatMap { path ->
            project(path).extensions.getByType<PublishingExtension>().publications.withType<MavenPublication>().flatMap { publication ->
                val identity = "${publication.groupId}:${publication.artifactId}"
                val suffixes = publication.artifacts.filter { it.extension.endsWith(".asc").not() }.map { artifact ->
                    artifact.classifier?.takeIf(String::isNotEmpty)?.let { "-$it.${artifact.extension}" } ?: ".${artifact.extension}"
                }
                (listOf(".pom", ".module") + suffixes).sorted().map { suffix -> "$identity:$suffix" }
            }
        }
    })
    mavenLocalRepository.set(
        layout.dir(providers.provider { file("${System.getProperty("user.home")}/.m2/repository") }),
    )
    minecraftFabricTargets.forEach { fabricTarget ->
        target(
            gameVersion = fabricTarget.version,
            canonicalFileName = "strata-runtime-minecraft-fabric-${fabricTarget.version}-${project.version}.jar",
            artifact =
                providers.provider {
                    layout.projectDirectory.file(
                        "runtime/minecraft-fabric-${fabricTarget.version}/build/libs/minecraft-fabric-${fabricTarget.version}-${project.version}.jar",
                    )
                },
            verificationTaskPath = "${fabricTarget.runtimeProjectPath}:verifyFabricModArtifact",
        )
    }
}

val hangarVersion = project.version.toString()
val hangarProjectFile = layout.projectDirectory.file("release/hangar-project.json")
val hangarNamespace = providers.fileContents(hangarProjectFile).asText.map { text ->
    val metadata = JsonSlurper().parseText(text) as Map<*, *>
    (metadata["namespace"] as? String)?.takeIf { it.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) }
        ?: error("Configure the Hangar project namespace before publication.")
}
val hangarPaperVersions = minecraftFabricTargets.filter { it.paperDistribution == MinecraftFabricTarget.PaperDistribution.Available }.map { it.version }
val hangarVelocityVersions = listOf(libs.versions.velocity.api.get())
val hangarProjectBody = layout.projectDirectory.file("docs/publication/hangar-project.md")
val hangarReleaseNotes = layout.projectDirectory.file("docs/releases/v$hangarVersion.md")
val hangarPlatformVersions = mapOf("paper" to hangarPaperVersions, "velocity" to hangarVelocityVersions)
val hangarPluginFiles = hangarPlatformVersions.keys.associateWith { platform ->
    layout.projectDirectory.file("runtime/$platform/build/libs/strata-runtime-$platform-$hangarVersion-plugin.jar")
}
val hangarCanonicalFiles = hangarPlatformVersions.keys.associateWith { platform ->
    layout.buildDirectory.file("release/maven-central/evidence/dev/s7a/strata/strata-runtime-$platform/$hangarVersion/strata-runtime-$platform-$hangarVersion-plugin.jar")
}
val hangarManifest = tasks.register("hangarReleaseManifest") {
    group = "release"
    description = "Generates Hangar metadata from verified plugin JARs and the configured platform matrix."
    dependsOn(":runtime:paper:verifyPluginJar", ":runtime:velocity:verifyPluginJar")
    inputs.files(hangarPluginFiles.values, hangarProjectFile, hangarReleaseNotes, hangarProjectBody)
    inputs.property("releaseVersion", hangarVersion)
    inputs.property("paperVersions", hangarPaperVersions)
    inputs.property("velocityVersions", hangarVelocityVersions)
    val output = layout.buildDirectory.file("release/hangar/manifest.json")
    outputs.file(output)
    doLast {
        val artifacts = hangarPluginFiles.map { (platform, source) ->
            val file = source.asFile
            platform.uppercase() to linkedMapOf(
                "fileName" to file.name,
                "path" to file.absolutePath,
                "canonicalPath" to hangarCanonicalFiles.getValue(platform).get().asFile.absolutePath,
                "size" to file.length(),
                "sha256" to MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) },
                "platformVersions" to hangarPlatformVersions.getValue(platform),
            )
        }.toMap()
        val manifest = linkedMapOf(
            "schemaVersion" to 1, "version" to hangarVersion, "namespace" to hangarNamespace.get(),
            "projectBody" to hangarProjectBody.asFile.readText().replace("\r\n", "\n"),
            "channel" to "Release", "description" to hangarReleaseNotes.asFile.readText().replace("\r\n", "\n"), "artifacts" to artifacts,
        )
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(JsonOutput.prettyPrint(JsonOutput.toJson(manifest)) + "\n")
        }
    }
}

hangarPublish {
    publications.register("strata") {
        version.set(project.version.toString())
        id.set(hangarNamespace)
        channel.set("Release")
        changelog.set(providers.fileContents(hangarReleaseNotes).asText.map { it.replace("\r\n", "\n") })
        apiKey.set(providers.environmentVariable("HANGAR_API_TOKEN"))
        pages.resourcePage(providers.fileContents(hangarProjectBody).asText.map { it.replace("\r\n", "\n") })
        platforms {
            register(Platforms.PAPER) {
                jar.set(hangarCanonicalFiles.getValue("paper"))
                platformVersions.set(hangarPaperVersions)
            }
            register(Platforms.VELOCITY) {
                jar.set(hangarCanonicalFiles.getValue("velocity"))
                platformVersions.set(hangarVelocityVersions)
            }
        }
    }
}
