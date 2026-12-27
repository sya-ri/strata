import { readdirSync, readFileSync, statSync } from "node:fs"
import { fileURLToPath } from "node:url"
import { defineConfig } from "vitepress"

const root = new URL("../../../../", import.meta.url)
const repository = "https://github.com/sya-ri/strata"
const sources = `${repository}/blob/master/`
const docs = fileURLToPath(new URL("docs/", root))
const icon = "data:image/svg+xml," + encodeURIComponent(readFileSync(new URL("icon.svg", root), "utf8"))
const notes = readdirSync(new URL("docs/releases/", root))
    .filter(file => /^v\d+\.\d+\.\d+\.md$/.test(file))
    .sort((a, b) => b.localeCompare(a, "en", { numeric: true }))
    .map(file => ({ text: file.slice(1, -3), link: "/releases/" + file.slice(0, -3) }))

const start = [
    { text: "Overview", link: "/" },
    { text: "First interface", link: "/tutorials/first-interface" },
    { text: "Installation", link: "/guides/installation" },
    { text: "Complete screens", link: "/examples/screens" },
]
const guides = [
    { text: "Getting started", items: start },
    { text: "Build an interface", items: [
        { text: "Screens and state", link: "/guides/screens-and-state" },
        { text: "Component catalog", link: "/reference/components" },
        { text: "Screen design", link: "/guides/screen-design" },
        { text: "Layout", link: "/guides/layout" },
        { text: "Modifiers and input", link: "/guides/modifiers" },
        { text: "Scrolling", link: "/guides/scrolling" },
        { text: "Player list walkthrough", link: "/readme-demo/" },
        { text: "Text and editing", link: "/guides/text" },
        { text: "Fonts", link: "/guides/fonts" },
        { text: "Canvas", link: "/guides/canvas" },
        { text: "Tiled images", link: "/guides/tiled-images" },
        { text: "World displays", link: "/guides/world-displays" },
        { text: "How screens update", link: "/explanation/how-screens-update" },
    ] },
    { text: "Hosts and tools", items: [
        { text: "Fabric server", link: "/guides/fabric-server" },
        { text: "Paper and Folia", link: "/guides/paper" },
        { text: "Velocity", link: "/guides/velocity" },
        { text: "Browser", link: "/guides/web" },
        { text: "Headless tests", link: "/guides/headless" },
        { text: "Authoring checks", link: "/guides/authoring-checks" },
    ] },
    { text: "Reference", items: [
        { text: "Compatibility", link: "/reference/compatibility" },
        { text: "Layout and measurement", link: "/reference/layout" },
        { text: "Element and Node SPI", link: "/reference/element-spi" },
        { text: "Modifier SPI", link: "/reference/modifier-spi" },
        { text: "State sources", link: "/reference/state-sources" },
        { text: "Platform events", link: "/reference/platform-events" },
        { text: "Browser contracts", link: "/reference/web" },
        { text: "Declaration projection", link: "/reference/declaration-projection" },
        { text: "Remote protocol", link: "/reference/remote-protocol" },
        { text: "Deprecations", link: "/deprecations" },
    ] },
]
const developer = [
    { text: "Development", items: [
        { text: "Architecture", link: "/development/architecture" },
        { text: "Build and test", link: "/development/build" },
        { text: "CI", link: "/development/ci" },
        { text: "Documentation", link: "/development/documentation" },
        { text: "Skill evaluation", link: "/development/skill-forward-evaluation" },
        { text: "Release procedure", link: "/development/release" },
    ] },
    { text: "Runtime", items: [
        { text: "UI sessions", link: "/development/ui-sessions" },
        { text: "Rendering", link: "/development/rendering" },
        { text: "Font verification", link: "/development/font-verification" },
        { text: "Minecraft versions", link: "/development/minecraft-versions" },
        { text: "Shared sources", link: "/development/minecraft-shared-sources" },
    ] },
    { text: "Performance", items: [
        { text: "Performance testkit", link: "/development/performance-testkit" },
        { text: "Measurement boundaries", link: "/development/render-monitoring" },
        { text: "Caches and benchmarks", link: "/development/performance" },
    ] },
]

// Keep source links usable on GitHub. Only reader pages belong to the VitePress router.
function siteLink(href, page) {
    const included = page === "releases/index.md" || page === "deprecations.md"
    const url = new URL(href, included ? sources : sources + "docs/" + page)
    if (!url.href.startsWith(sources)) return href
    const file = url.href.slice(sources.length).split("#")[0]
    if (file === "CHANGELOG.md") return "/releases/" + url.hash
    if (file === "DEPRECATION.md") return "/deprecations.md" + url.hash
    if (file.startsWith("docs/") && file.endsWith(".md") && !file.startsWith("docs/publication/")) {
        return file.slice(4).replace(/README\.md$/, "") + url.hash
    }
    if (/\.(gif|png)$/.test(file)) {
        return "https://raw.githubusercontent.com/sya-ri/strata/master/" + file
    }
    if (statSync(new URL(file, root), { throwIfNoEntry: false })?.isDirectory()) {
        return url.href.replace("/blob/master/", "/tree/master/")
    }
    return url.href
}

export default defineConfig({
    title: "Strata",
    description: "Write Kotlin interfaces for Minecraft clients, servers and browsers.",
    lang: "en-US",
    srcDir: docs,
    srcExclude: ["publication/**"],
    // The Markdown source lives outside the npm project.
    vite: {
        resolve: {
            alias: {
                "vue/server-renderer": fileURLToPath(import.meta.resolve("vue/server-renderer")),
                vue: fileURLToPath(import.meta.resolve("vue/dist/vue.runtime.esm-bundler.js")),
            },
        },
    },
    outDir: fileURLToPath(new URL("build/website/", root)),
    rewrites: { "README.md": "index.md", "readme-demo/README.md": "readme-demo/index.md" },
    head: [["link", { rel: "icon", href: icon, type: "image/svg+xml" }]],
    themeConfig: {
        logo: icon,
        search: { provider: "local" },
        nav: [
            { text: "Guides", link: "/guides/installation" },
            { text: "Components", link: "/reference/components" },
            // Both directories are separate applications outside the VitePress router.
            { text: "API", link: "/api/", target: "_self" },
            { text: "Demos", link: "/demos/", target: "_self" },
            { text: "Releases", link: "/releases/", activeMatch: "^/releases/" },
            { text: "Development", link: "/development/architecture", activeMatch: "^/development/" },
        ],
        socialLinks: [{ icon: "github", link: repository }],
        sidebar: {
            "/releases/": [
                { text: "Changelog", link: "/releases/" },
                { text: "Deprecations", link: "/deprecations" },
                { text: "Release notes", items: notes },
            ],
            "/development/": developer,
            "/": guides,
        },
    },
    transformPageData(page) {
        if (page.relativePath === "index.md") {
            page.frontmatter.aside = false
            page.frontmatter.pageClass = "overview"
            page.title = "Strata documentation"
            page.titleTemplate = false
        }
    },
    markdown: {
        // The same links appear on GitHub, where numbered steps keep their leading digit.
        anchor: {
            slugify: title => title.toLowerCase().replace(/[^\p{L}\p{N}_ -]/gu, "").replace(/ /g, "-"),
        },
        config(md) {
            // Reuse the compiled showcase's permalinks as heading IDs, including multiword names.
            md.core.ruler.before("normalize", "reader-markdown", state => {
                if (["reference/components.md", "examples/screens.md"].includes(state.env.relativePath)) {
                    state.src = state.src.replace(/^<a id="([\w-]+)"><\/a>\s*\n(#{2,6} .+)$/gm, "$2 {#$1}")
                }
                // Show trees and benchmark tables inline without changing generated or released Markdown.
                state.src = state.src.replace(/^<details>\s*<summary>(.+)<\/summary>\s*\n([\s\S]*?)^<\/details>$/gm, "**$1**\n\n$2")
            })
            const render = md.renderer.rules.link_open
            md.renderer.rules.link_open = (tokens, index, options, env, self) => {
                const token = tokens[index]
                const href = token.attrGet("href")
                if (href && !href.startsWith("#")) {
                    token.attrSet("href", siteLink(href, env.relativePath))
                }
                return render(tokens, index, options, env, self)
            }
        },
    },
})
