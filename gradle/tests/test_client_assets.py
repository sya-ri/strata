"""Keep asset producers stable across full, selected and historical client builds."""
from pathlib import Path
import runpy
import unittest


asset_sources = runpy.run_path(str(
    Path(__file__).parents[2] / ".github/actions/cache-loom-assets/inventory.py"
))["asset_sources"]


class ClientAssetTest(unittest.TestCase):
    def test_selects_only_the_matching_group_in_numeric_order(self):
        versions = ["1.21.10", "1.21.1", "1.20", "1.21", "1.21.2", "1.21.9"]
        self.assertEqual(["1.21.1"], asset_sources(versions, "1.21"))
        self.assertEqual(["1.21.10"], asset_sources(versions, "1.21.2"))
        self.assertEqual(["1.21.1", "1.21.10"], asset_sources(versions, ""))
        self.assertCountEqual(["1.21.1", "1.21.10"], [v for v in versions if v in asset_sources(versions, v)])

    def test_full_build_restores_only_existing_groups(self):
        self.assertEqual(["1.20.6"], asset_sources(["1.20", "1.20.6"], ""))
        self.assertEqual(["26.4"], asset_sources(["1.21.5", "26.4"], ""))

    def test_rejects_a_version_missing_from_the_product(self):
        with self.assertRaises(ValueError):
            asset_sources(["1.21.1", "26.4"], "1.21.5")
