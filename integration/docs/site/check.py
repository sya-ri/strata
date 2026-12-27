"""Check VitePress output and join it to the separately verified API and demo trees."""
import argparse
from html.parser import HTMLParser
import json
from pathlib import Path
import tomllib
from urllib.parse import unquote, urljoin, urlsplit


ROOT = Path(__file__).resolve().parents[3]
ORIGIN = "https://strata.s7a.dev/"
GENERATED = ("api", "demos")


class Document(HTMLParser):
    """Collect browser link targets and fragment identifiers from rendered HTML."""

    def __init__(self, path):
        super().__init__()
        self.links = set()
        self.ids = set()
        self.feed(path.read_text(encoding="utf-8"))
        self.close()

    def handle_starttag(self, tag, attrs):
        for name, value in attrs:
            if name in ("href", "src") and value:
                self.links.add(value)
            if name == "id" and value:
                self.ids.add(value)


def assemble(site, dokka):
    """Move checked build outputs once, after the archive has staged the original Dokka tree."""
    for directory in (site, dokka, dokka / "demos"):
        if not (directory / "index.html").is_file():
            raise ValueError(f"Missing entry point in {directory}")
    for name in GENERATED:
        if (site / name).exists():
            raise ValueError(f"Reserved documentation path: {name}")
    dokka.rename(site / "api")
    (site / "api/demos").rename(site / "demos")


def check(site, full):
    """Walk the guides, including menu links and assets that Markdown validation cannot see."""
    pages = {path: Document(path) for path in site.rglob("*.html")
             if path.relative_to(site).parts[0] not in GENERATED}
    home = site / "index.html"
    pending = [home]
    if full:
        # The Kotlin checks already cover links within Dokka and within each demo.
        pending += [site / "api/index.html", *(site / "demos").rglob("*.html")]
    seen = set()
    errors = []
    while pending:
        page = pending.pop()
        if page in seen:
            continue
        seen.add(page)
        source = page.relative_to(site).as_posix()
        document = pages.get(page) or Document(page)
        for link in document.links:
            url = urlsplit(urljoin(ORIGIN + source, link))
            if url.hostname != urlsplit(ORIGIN).hostname:
                continue
            path = Path(unquote(url.path).lstrip("/"))
            generated = path.parts[:1] in (("api",), ("demos",))
            if generated and not full:
                continue
            target = site / path
            if target.is_dir():
                target /= "index.html"
            if ".." in path.parts or url.scheme != "https" or not target.is_file():
                errors.append(f"{source} -> {link}")
                continue
            if target in pages:
                pending.append(target)
            if url.fragment and target.suffix == ".html":
                if unquote(url.fragment) not in (pages.get(target) or Document(target)).ids:
                    errors.append(f"{source} -> {link}")
    for path in sorted(pages.keys() - seen - {site / "404.html"}):
        errors.append(f"Unreachable page: {path.relative_to(site)}")
    if errors:
        raise ValueError("\n".join(sorted(errors)))
    print(f"Checked {len(pages.keys() & seen)} reader pages" + (" with API and demos." if full else "."))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--assemble", action="store_true", help="Move the staged API and demos into the site")
    args = parser.parse_args()
    versions = tomllib.loads((ROOT / "gradle/libs.versions.toml").read_text())["versions"]
    package = json.loads(Path(__file__).with_name("package.json").read_text())
    if package["devDependencies"]["vitepress"] != versions["npm-vitepress"]:
        raise ValueError("The VitePress dependency must match gradle/libs.versions.toml")
    website = ROOT / "build/website"
    if args.assemble:
        assemble(website, ROOT / "build/dokka/html")
    check(website, args.assemble)
