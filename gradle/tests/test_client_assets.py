"""Keep asset producers stable across full, selected and historical client builds."""
import hashlib
from pathlib import Path
import runpy
import tempfile
import unittest


ACTION = Path(__file__).parents[2] / ".github/actions/cache-loom-assets"
asset_sources = runpy.run_path(str(ACTION / "inventory.py"))["asset_sources"]
objects = runpy.run_path(str(ACTION / "objects.py"))


def put(directory, data):
    """Create a content-addressed object as Loom would."""
    name = hashlib.sha1(data).hexdigest()
    target = directory / name[:2] / name
    target.parent.mkdir(exist_ok=True, parents=True)
    target.write_bytes(data)
    return target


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


class AdditionalObjectsTest(unittest.TestCase):
    def setUp(self):
        fixture = tempfile.TemporaryDirectory()
        self.addCleanup(fixture.cleanup)
        self.root = Path(fixture.name)
        self.objects = self.root / "assets/objects"
        self.extra = self.root / "loom-extra-objects"

    def test_restore_only_new_objects_and_leave_existing_objects_to_loom(self):
        base = put(self.objects, b"base")
        objects["update"]("record", self.objects, self.root)
        new = put(self.objects, b"new")
        duplicate = put(self.objects, b"overlap")
        objects["update"]("stage", self.objects, self.root)
        self.assertEqual({new.name, duplicate.name}, {p.name for p in objects["objects"](self.extra)})
        destination = self.root / "fresh"
        existing = put(destination, b"overlap")
        existing.write_bytes(b"already present")
        objects["update"]("restore", destination, self.root)
        self.assertEqual(b"already present", existing.read_bytes())
        self.assertEqual(b"new", (destination / new.relative_to(self.objects)).read_bytes())
        self.assertFalse((destination / base.relative_to(self.objects)).exists())

    def test_missing_shared_inventory_cannot_duplicate_a_complete_client(self):
        objects["update"]("record", self.objects, self.root)
        put(self.objects, b"first download")
        objects["update"]("stage", self.objects, self.root)
        self.assertFalse(self.extra.exists())

    def test_reject_wrong_names_buckets_and_content(self):
        wrong = put(self.extra, b"corrupt")
        wrong.write_bytes(b"not this hash")
        (wrong.parent / "metadata.json").write_text("{}", encoding="utf-8")
        other = self.extra / "ff"
        other.mkdir(exist_ok=True)
        data = b"wrong bucket"
        name = hashlib.sha1(data).hexdigest()
        self.assertNotEqual("ff", name[:2])
        (other / name).write_bytes(data)
        objects["update"]("restore", self.objects, self.root)
        self.assertFalse(self.objects.exists())

    def test_ignore_linked_sources_and_destination_buckets(self):
        source = put(self.extra, b"valid")
        outside = self.root / "outside"
        outside.mkdir()
        self.objects.mkdir(parents=True)
        try:
            (self.objects / source.name[:2]).symlink_to(outside, target_is_directory=True)
        except OSError:
            self.skipTest("Symbolic links unavailable")
        data = b"linked input"
        file = put(outside, data)
        linked = self.extra / file.name[:2] / file.name
        linked.parent.mkdir(exist_ok=True)
        linked.symlink_to(file)
        objects["update"]("restore", self.objects, self.root)
        self.assertFalse((self.objects / file.name[:2] / file.name).exists())
        self.assertFalse((outside / source.name).exists())
