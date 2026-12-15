"""Exercise Gradle failure classification without issuing network requests."""
from pathlib import Path
import runpy
import unittest


throttled = runpy.run_path(str(Path(__file__).parents[1] / "check-tool-throttling.py"))["throttled"]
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
