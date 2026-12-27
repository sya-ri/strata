# Contributing to Strata

[AGENTS.md](AGENTS.md) lists the repository rules.
To decide where a change belongs, check the [module boundaries](docs/development/architecture.md) and look up the relevant guide or contract in the [documentation index](docs/README.md).

## Development setup

Install the Java toolchains declared in the [version catalog](gradle/libs.versions.toml).
The build disables automatic toolchain downloads.
From the repository root, run the checked-in Gradle wrapper with `./gradlew`, or `.\gradlew.bat` in PowerShell.
See [build and verification](docs/development/build.md) for environment details and target-specific tasks.

## Making a change

- Keep platform code in runtime and integration modules. Use tests that run without Minecraft whenever possible.
- For a new built-in, describe its single responsibility, give two independent uses and explain why existing primitives cannot do the job together.
  Application-specific components are exempt.
- Follow the [adapter process](docs/development/minecraft-versions.md) for version support.
  Use Minecraft evidence tools or authoritative sources for version-sensitive facts.
- Update the relevant guide or reference when a contract changes.
  Use comments to explain contracts and decisions that are hard to infer from the code.
- Edit generated documentation through its source and run the tasks in [documentation maintenance](docs/development/documentation.md).

## Before review

Run the checks for the modules you changed and inspect the [change-scoped CI results](docs/development/ci.md#changes-and-job-selection) on your pull request.
For documentation and public skill changes, check links and compiled examples first.

```shell
./gradlew :integration:docs:checkDocumentationLinks :integration:docs:checkStrataSkill --configure-on-demand
```

For generated content, also run the [checks for the affected output](docs/development/documentation.md#choose-a-check).
For artifact packaging or publication definitions, run `./gradlew publishToMavenLocal` and inspect artifacts and metadata.
Use isolated publication tests for controller-only changes.

The full suite includes fresh loaded-client tests.
Run it on the revision under review.

```shell
./gradlew check koverHtmlReport koverXmlReport -Pkover
```

## Commits and pull requests

Group related changes into commits that pass their checks.
Write commit messages in the English imperative without a prefix.
Do not use `codex` in branch names or pull-request titles.
Describe the resulting behavior, relevant validation, and any remaining limits in the PR.
