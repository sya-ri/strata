"""Keep rendered release history intact without invoking a historical build."""
import importlib.util
from contextlib import chdir
from functools import partial
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("pages", Path(__file__).parents[1] / "pages-archive.py")
pages = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pages)


class PagesArchiveTest(unittest.TestCase):
    def test_stage_uses_the_generated_tree_without_replacing_rendered_inputs(self):
        # Keep Git hooks' checkout and index out of this fixture. Passing the environment explicitly
        # also preserves empty Git config values after other tests restore os.environ on Windows.
        environment = os.environ.copy()
        for name in ("GIT_DIR", "GIT_COMMON_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_OBJECT_DIRECTORY"):
            environment.pop(name, None)
        with (tempfile.TemporaryDirectory() as temporary, chdir(temporary),
              patch.object(subprocess, "run", partial(subprocess.run, env=environment))):
            store, source = Path("build/store"), Path("build/site")
            store.parent.mkdir()
            subprocess.run(["git", "init", "--quiet", "--separate-git-dir=metadata", store], check=True)
            (store / "stale.html").write_text("gone")
            (store / "index.html").write_text("old")
            subprocess.run(["git", "-C", store, "add", "--all"], check=True)
            for site in (store, source):
                archive = site / "older/2.3.4"
                archive.mkdir(parents=True)
                (archive / "source-receipt.json").write_text(json.dumps({"revision": "v2.3.4", "commit": "a" * 40}))
            (source / "index.html").write_text("new")
            (source / "new.html").write_text("added")
            pages.stage(source, store)
            tracked = subprocess.check_output(["git", "-C", store, "ls-files"], text=True).splitlines()
            self.assertEqual(["index.html", "new.html", "older/2.3.4/source-receipt.json"], tracked)
            self.assertEqual(b"new", subprocess.check_output(["git", "-C", store, "show", ":index.html"]))
            self.assertEqual("old", (store / "index.html").read_text())
            self.assertEqual("gone", (store / "stale.html").read_text())
            self.assertEqual("new", (source / "index.html").read_text())

    def test_stage_rejects_an_overlapping_tree_or_lost_release_before_updating_the_index(self):
        with tempfile.TemporaryDirectory() as temporary, chdir(temporary):
            store, source = Path("build/store"), Path("build/site")
            store.mkdir(parents=True)
            (store / ".git").touch()
            (store / "index.html").touch()
            with self.assertRaisesRegex(ValueError, "separate"):
                pages.stage(store, store)
            (store / "older/2.3.4").mkdir(parents=True)
            (store / "older/2.3.4/source-receipt.json").write_text(json.dumps({"commit": "a" * 40}))
            source.mkdir()
            (source / "index.html").touch()
            with self.assertRaisesRegex(ValueError, "2.3.4"):
                pages.stage(source, store)
            (source / "older/2.3.4").mkdir(parents=True)
            (source / "older/2.3.4/source-receipt.json").write_text(json.dumps({"commit": "b" * 40}))
            with self.assertRaisesRegex(ValueError, "2.3.4"):
                pages.stage(source, store)

    def test_legacy_html_gains_native_dokka_template_metadata_only_once(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            (root / "api").mkdir()
            page = root / "api/index.html"
            page.write_text('<html><head></head><body><div class="library-version" id="library-version">2.3.4</div><p>Original API</p></body></html>')
            pages.version_metadata(root, "2.3.4")
            content = page.read_text()
            self.assertIn("ReplaceVersionsCommand", content)
            self.assertIn("../../../styles/multimodule.css", content)
            self.assertIn("<p>Original API</p>", content)
            pages.version_metadata(root, "2.3.4")
            self.assertEqual(content, page.read_text())

    def test_snapshot_preserves_source_and_html_without_recursive_history(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            source = root / "site"
            source.mkdir()
            (source / "index.html").write_text("rendered once")
            (source / "source-receipt.json").write_text(json.dumps({"revision": "v2.3.4", "commit": "a" * 40}))
            (source / "older").mkdir()
            (source / "older/nested.html").write_text("not copied")
            target = root / "store/older/2.3.4"
            pages.snapshot(source, target, "2.3.4")
            self.assertEqual({"version": "2.3.4"}, json.loads((target / "version.json").read_text()))
            self.assertFalse((target / "older").exists())
            (source / "index.html").write_text("later generator")
            pages.snapshot(source, target, "2.3.4")
            self.assertEqual("rendered once", (target / "index.html").read_text())
            (source / "source-receipt.json").write_text(json.dumps({"revision": "v2.3.4", "commit": "b" * 40}))
            with self.assertRaises(ValueError):
                pages.snapshot(source, target, "2.3.4")
            with self.assertRaises(ValueError):
                pages.snapshot(source, root / "wrong", "2.3.5")


if __name__ == "__main__":
    unittest.main()
