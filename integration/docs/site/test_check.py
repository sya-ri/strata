"""Exercise the publication layout using small local trees instead of a full Dokka build."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from check import assemble, check


class WebsiteTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.site = Path(temporary.name) / "website"
        self.dokka = Path(temporary.name) / "dokka/html"
        self.site.mkdir()
        (self.site / "index.html").write_text(
            '<a href="/guide.html#step">Start</a><a href="https://strata.s7a.dev/api/">API</a>'
            '<a href="/demos/counter/">Counter</a><img src="/logo.svg">')
        (self.site / "guide.html").write_text('<h2 id="step">Step</h2>')
        (self.site / "logo.svg").touch()
        (self.dokka / "demos/counter").mkdir(parents=True)
        (self.dokka / "index.html").write_text('<a href="https://strata.s7a.dev/guide.html#step">Guide</a>')
        (self.dokka / "demos/index.html").write_text('<a href="/">Guides</a>')
        (self.dokka / "demos/counter/index.html").write_text('<a href="/api/">API</a>')

    def test_moves_only_current_demos(self):
        archive = Path("older/1.0.0/demos")
        (self.dokka / archive).mkdir(parents=True)
        (self.dokka / archive / "index.html").write_text("released")
        check(self.site, full=False)
        assemble(self.site, self.dokka)
        check(self.site, full=True)
        self.assertTrue((self.site / "demos/counter/index.html").is_file())
        self.assertFalse((self.site / "api/demos").exists())
        self.assertEqual("released", (self.site / "api" / archive / "index.html").read_text())

    def test_reports_missing_anchors_assets_and_orphaned_pages(self):
        (self.site / "guide.html").write_text("<h2>Step</h2>")
        (self.site / "logo.svg").unlink()
        (self.site / "unused.html").touch()
        with self.assertRaises(ValueError) as error:
            check(self.site, full=False)
        for target in ("guide.html#step", "logo.svg", "unused.html"):
            self.assertIn(target, str(error.exception))

    def test_checks_both_directions_after_assembly(self):
        (self.dokka / "index.html").write_text('<a href="https://strata.s7a.dev/guide.html#missing">Guide</a>')
        (self.dokka / "demos/counter/index.html").unlink()
        assemble(self.site, self.dokka)
        with self.assertRaises(ValueError) as error:
            check(self.site, full=True)
        self.assertIn("guide.html#missing", str(error.exception))
        self.assertIn("/demos/counter/", str(error.exception))

    def test_refuses_to_replace_an_existing_section(self):
        (self.site / "demos").mkdir()
        with self.assertRaisesRegex(ValueError, "Reserved"):
            assemble(self.site, self.dokka)
        self.assertTrue((self.dokka / "index.html").is_file())
