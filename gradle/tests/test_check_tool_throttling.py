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
    def test_all_failed_tasks_must_be_throttled_tool_reads(self):
        self.assertTrue(throttled(FAILURE + FAILURE.replace("detekt", "ktlint").replace("GET", "HEAD")))
        self.assertTrue(throttled(FAILURE.replace("detekt", "koverJvmAgent")))
        for other in ("", FAILURE.replace("429", "403"), FAILURE.replace("detekt", "compileClasspath"),
                      FAILURE.replace("GET", "POST"), FAILURE.replace("repo.maven.apache.org", "example.org"),
                      FAILURE + "> Task :client:runClientGameTest FAILED\n",
                      FAILURE + FAILURE.replace("429", "500"), FAILURE.replace("* Try:", "")):
            with self.subTest(other=other):
                self.assertFalse(throttled(other))
