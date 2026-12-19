package dev.s7a.strata.gradle.release

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.ProjectLayout
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import javax.inject.Inject

/**
 * Checks the release icon and gallery in a documentation build without resolving any release artifacts.
 */
@DisableCachingByDefault(because = "This read-only check produces no files.")
internal abstract class CheckModrinthProjectAssets
    @Inject
    constructor(
        private val layout: ProjectLayout,
    ) : DefaultTask() {
        @get:InputFile
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val projectMetadataFile: RegularFileProperty

        @get:InputFiles
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val projectAssetFiles: ConfigurableFileCollection

        /**
         * Only the icon and gallery entries participate, so the generated project description can be absent.
         */
        @TaskAction
        fun verify() {
            val metadata = ModrinthManifest.readProjectMetadata(projectMetadataFile.get().asFile, body = "")
            GenerateModrinthManifest.verifyProjectAssets(metadata, projectAssetFiles.files, layout.projectDirectory.asFile)
        }
    }
