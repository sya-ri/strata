"""Preserve native owner boundaries and root multiplicities in the single-pass model check."""

import importlib.util
from pathlib import Path
import unittest


SPEC = importlib.util.spec_from_file_location("targets", Path(__file__).parents[1] / "verify-qodana-targets.py")
TARGETS = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(TARGETS)


class QodanaTargetTest(unittest.TestCase):
    versions = ("1.21.1", "1.21.10")
    font = "file://$PROJECT_DIR$/runtime/shared/minecraft-fabric/resources/font-stb/src/main/kotlin"
    component = "file://$PROJECT_DIR$/quality/component-benchmarks/src/workload/kotlin"
    parity = "file://$PROJECT_DIR$/integration/shared/font-parity/src/gametest/"

    def setUp(self):
        self.rows = [
            "font-backend\t-\tSource\tfile://$PROJECT_DIR$/runtime/minecraft-fonts-lwjgl/src/main/kotlin",
            f"font-backend\t-\tTestSource\t{self.parity}kotlin",
            f"font-backend\t-\tTestResource\t{self.parity}resources",
        ]
        for version in self.versions:
            self.rows.append(f"runtime\t{version}\tSource\t{self.font}")
            self.rows.append(f"integration\t{version}\tTestSource\t{self.component}")

    def test_interleaved_owners_on_a_single_pass_input(self):
        TARGETS.verify(reversed(self.rows), self.versions)

    def test_a_duplicate_in_one_version_cannot_cover_another(self):
        self.rows[-2] = self.rows[-4]
        with self.assertRaisesRegex(ValueError, r"selected font Source: version=1\.21\.1 count=2"):
            TARGETS.verify(self.rows, self.versions)
        with self.assertRaisesRegex(ValueError, r"selected font Source: version=1\.21\.10 count=0"):
            TARGETS.verify(self.rows, reversed(self.versions))

    def test_component_also_declared_under_another_kind(self):
        self.rows.append(f"integration\t1.21.10\tSource\t{self.component}")
        with self.assertRaisesRegex(ValueError, r"version=1\.21\.10 source=1 total=2"):
            TARGETS.verify(self.rows, self.versions)

    def test_a_backend_parity_root_cannot_belong_to_a_game_version(self):
        self.rows[1] = f"font-backend\t1.21.1\tTestSource\t{self.parity}kotlin"
        with self.assertRaisesRegex(ValueError, "source=0 resource=1 total=2"):
            TARGETS.verify(self.rows, self.versions)
