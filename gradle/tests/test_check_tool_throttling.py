"""Exercise Gradle failure classification without issuing network requests."""
from pathlib import Path
import runpy
import unittest


policy = runpy.run_path(str(Path(__file__).parents[1] / "check-tool-throttling.py"))
throttled = policy["throttled"]
retryable_resolution = policy["retryable_resolution"]
retryable_check = policy["retryable_check"]
FAILURE = """> Task :runtime:detekt FAILED
* What went wrong:
Execution failed for task ':runtime:detekt' (registered by plugin 'dev.detekt').
> Could not resolve all files for configuration ':runtime:detekt'.
   > Could not GET 'https://repo.maven.apache.org/maven2/dev/detekt/cli.pom'.
      > Received status code 429 from server: Too Many Requests

* Try:
"""


class ToolThrottlingTest(unittest.TestCase):
    def test_plugin_classpath_is_retryable_only_before_tasks_start(self):
        plugin = """* What went wrong:
Error resolving plugin [id: 'org.jetbrains.kotlin.jvm']
> A problem occurred configuring project ':build-logic'.
   > Could not resolve all artifacts for configuration 'classpath'.
      > Could not GET 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-stdlib.jar'.
         > Received status code 429 from server: Too Many Requests

* Try:
"""
        self.assertTrue(throttled(plugin))
        for other in ("> Task :api:test\n" + plugin, "e: compilation failed\n" + plugin, plugin + FAILURE,
                      plugin.replace("classpath", "runtimeClasspath"), plugin.replace("429", "502")):
            self.assertFalse(throttled(other))

    def test_loom_metadata_throttling_requires_a_matching_project_before_product_tasks(self):
        failure = """> Task :build-logic:jar
* What went wrong:
A problem occurred configuring project ':runtime:minecraft-fabric-1.20.4'.
> Could not resolve all files for configuration ':runtime:minecraft-fabric-1.20.4:detachedConfiguration6'.
   > Could not download kotlin-metadata-jvm-2.5.0.jar
      > Could not GET 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/metadata.jar'.
         > Received status code 429 from server: Too Many Requests

* Try:
"""
        self.assertTrue(throttled(failure))
        self.assertTrue(throttled(failure.replace("\n         > Received", " Received")))
        for other in ("> Task :api:test\n" + failure, failure.replace("429", "4290"), failure.replace("429", "500"),
                      failure.replace("1.20.4", "1.21.9", 1), failure.replace("detachedConfiguration6", "compileClasspath"),
                      failure.replace("repo.maven.apache.org", "example.org"), failure + failure,
                      failure.replace("* Try:", "> Could not PUT 'https://example.org/write'.\n* Try:"),
                      failure.replace("* Try:", "> checksum differs\n* Try:")):
            with self.subTest(other=other):
                self.assertFalse(throttled(other))

    def test_only_the_interrupted_minecraft_transfer_can_restart_configuration(self):
        problem = """* What went wrong:
A problem occurred configuring project ':runtime:minecraft-fabric-1.21.4'.
> Failed to setup Minecraft, net.fabricmc.loom.util.download.DownloadException: Failed to download https://piston-data.mojang.com/v1/objects/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/client.jar after 3 attempts: java.lang.IllegalStateException: This operation (Download Minecraft jars - Download Minecraft jars) has not been started.

* Try:
"""
        for check in (retryable_resolution, throttled):
            self.assertTrue(check(problem))
            self.assertTrue(check("> Task :build-logic:jar UP-TO-DATE\n" + problem.replace("client.jar", "server.jar")))
            for other in (problem.replace("piston-data.mojang.com", "example.org"), problem.replace("client.jar", "other.jar"),
                          problem.replace("has not been started", "checksum differs"), problem + problem,
                          problem.replace("* Try:", "> Another problem.\n* Try:"), problem + "* What went wrong:\n",
                          "> Task :api:test\n" + problem, "AssertionError\n" + problem, problem + FAILURE):
                with self.subTest(policy=check.__name__, problem=other):
                    self.assertFalse(check(other))
        self.assertFalse(retryable_resolution(FAILURE))

    def test_only_a_single_interrupted_client_asset_task_can_restart_a_pr(self):
        task = ":integration:minecraft-fabric-1.21.3:downloadAssets"
        digest = "666999116c467f10622db1527a06ddc0a6efad2a"
        failure = f"""> Task :api:classes
> Task {task} FAILED
* What went wrong:
Execution failed for task '{task}' (registered by plugin 'fabric-loom').
> net.fabricmc.loom.util.download.DownloadException: Failed to download https://resources.download.minecraft.net/66/{digest} after 3 attempts: java.lang.IllegalStateException: This operation (Download Assets - Download Assets) has not been started.

* Try:
"""
        self.assertTrue(throttled(failure))
        self.assertTrue(retryable_check(failure, "pull_request"))
        self.assertFalse(retryable_resolution(failure))
        self.assertFalse(retryable_check(failure, "workflow_dispatch"))
        for other in (failure + FAILURE, failure + failure, failure + "> Task :api:test FAILED\n",
                      failure + "checksum differs", failure + "e: compilation failed",
                      failure.replace("1.21.3", "1.21.2", 1), failure.replace("downloadAssets", "test"),
                      failure.replace("fabric-loom", "other"), failure.replace("/66/", "/99/"),
                      failure.replace(digest, digest[:-1]), failure.replace("download.minecraft.net", "example.org"),
                      failure.replace("not been started", "failed"), failure.replace("> Task " + task + " FAILED", "")):
            with self.subTest(other=other):
                self.assertFalse(throttled(other))

    def test_js_package_resolution_can_retry_only_before_execution(self):
        failure = """> Task :build-logic:jar
* What went wrong:
Could not determine the dependencies of task ':kotlinNpmInstall'.
> Failed to query the value of task ':kotlinNpmInstall' property 'packageJsonFiles'.
   > Could not resolve all artifacts for configuration ':api:jsTestNpmAggregated'.
      > Could not GET 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-test-js/test.klib'.
         > Received status code 429 from server: Too Many Requests

* Try:
"""
        self.assertTrue(retryable_resolution(failure))
        for other in (failure.replace("429", "404"), "> Task :kotlinNpmInstall\n" + failure, failure + FAILURE,
                      failure.replace("repo.maven.apache.org", "registry.npmjs.org"), failure.replace("GET", "POST")):
            with self.subTest(log=other):
                self.assertFalse(retryable_resolution(other))

    def test_kotlin_transform_requires_only_a_throttled_compiler_classpath(self):
        failure = """> Task :api:compileKotlinJvm FAILED
* What went wrong:
Execution failed for task ':api:compileKotlinJvm' (registered in build file 'build.gradle.kts').
> Could not isolate parameters example.Snapshot$Parameters@abc of artifact transform ClasspathEntrySnapshotTransform
   > Could not isolate value example.Snapshot$Parameters@abc of type ClasspathEntrySnapshotTransform.Parameters
      > Could not resolve all files for configuration ':api:kotlinBuildToolsApiClasspath'.
         > Could not GET 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/tools.pom'.
            > Received status code 429 from server: Too Many Requests

* Try:
"""
        self.assertTrue(throttled(failure))
        self.assertTrue(throttled(FAILURE + failure))
        self.assertFalse(retryable_resolution(failure))
        for other in (failure.replace("429", "403"),
                      failure.replace("kotlinBuildToolsApiClasspath", "other"),
                      failure.replace("SnapshotTransform", "OtherTransform", 1),
                      failure.replace("@abc", "@other", 1), failure.replace("GET", "POST"),
                      failure.replace("* Try:", "> Another error\n* Try:"), failure + "Compilation error\n",
                      failure + "e: Unresolved reference\n", failure + "AssertionError\n",
                      failure + FAILURE.replace("429", "500")):
            with self.subTest(log=other):
                self.assertFalse(throttled(other))

    def test_only_pr_checks_retry_throttled_coverage_tasks(self):
        agent = """> Task :api:koverFindJar FAILED
* What went wrong:
Execution failed for task ':api:koverFindJar' (registered by plugin 'org.jetbrains.kotlinx.kover').
> Could not resolve all files for configuration ':api:koverJvmAgent'.
   > Could not HEAD 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx/kover-jvm-agent/agent.pom'.
      > Received status code 429 from server: Too Many Requests

* Try:
"""
        log = agent + agent.replace(":api:", ":performance-testkit:")
        self.assertTrue(retryable_check(log, "pull_request"))
        self.assertFalse(retryable_resolution(log))
        for event in ("workflow_dispatch", "workflow_call", "push", "", "pull_request_target"):
            self.assertFalse(retryable_check(log, event))
        for other in (log.replace("429", "503", 1), log + "e: compilation failed\n", log + "AssertionError\n",
                      log + "Test > failed() FAILED\n", log + "> Task :api:test FAILED\n"):
            self.assertFalse(retryable_check(other, "pull_request"))

    def test_only_a_trailing_identical_cause_summary_can_follow_a_throttled_task(self):
        summary = "> There are 2 more failures with identical causes."
        failure = """> Task :paper-api:qodanaDependencyInventory FAILED
* What went wrong:
Execution failed for task ':paper-api:qodanaDependencyInventory' (registered in build file 'build.gradle.kts').
> Could not resolve all artifacts for configuration ':paper-api:testRuntimeClasspath'.
   > Could not resolve org.ow2.asm:asm:9.4.
      > Repository MavenRepo is disabled due to earlier error below:
         > Could not determine artifacts for org.jetbrains.kotlin:kotlin-stdlib
            > Could not HEAD 'https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/stdlib-sources.jar'.
               > Received status code 429 from server: Too Many Requests
> There are 2 more failures with identical causes.

* Try:
"""
        self.assertTrue(retryable_check(failure, "pull_request"))
        self.assertTrue(throttled(failure.replace(summary, "> There is 1 more failure with an identical cause.")))
        self.assertFalse(retryable_check(failure, "workflow_dispatch"))
        for other in (failure.replace("429", "403"), failure.replace("HEAD", "PUT"),
                      failure.replace("identical causes", "other causes"), failure.replace("2 more", "0 more"),
                      failure.replace(summary, summary + "\n> Another failure."),
                      failure.replace(summary, "> Another failure.\n" + summary),
                      failure.replace(summary, summary + "\n" + summary), failure + "Test > failed() FAILED\n"):
            with self.subTest(log=other):
                self.assertFalse(throttled(other))

    def test_all_failed_tasks_must_be_throttled_dependency_reads(self):
        self.assertTrue(throttled(FAILURE + FAILURE.replace("detekt", "ktlint").replace("GET", "HEAD")))
        self.assertTrue(throttled(FAILURE.replace("detekt", "koverJvmAgent")))
        self.assertTrue(throttled(FAILURE.replace("configuration ':runtime:detekt'", "configuration ':runtime:gametestCompileClasspath'")))
        for other in ("", FAILURE.replace("429", "403"), FAILURE.replace("Could not resolve all files", "Compilation failed"),
                      "e: bad Kotlin\n" + FAILURE, "UnitTest > fails() FAILED\n" + FAILURE,
                      FAILURE.replace("GET", "POST"), FAILURE.replace("repo.maven.apache.org", "example.org"),
                      FAILURE + "> Task :client:runClientGameTest FAILED\n",
                      FAILURE.replace("* Try:", "> Could not GET 'https://repo.maven.apache.org/maven2/x'.\n* Try:"),
                      FAILURE + FAILURE.replace("429", "500"), FAILURE.replace("* Try:", "")):
            with self.subTest(other=other):
                self.assertFalse(throttled(other))
