# Release policy

This policy describes how changes reach the stable JetBrains Marketplace listing. It records the evidence that
must be reviewed for a candidate. A merge, successful workflow or changelog entry is not a release.

## Cadence

- Completed changes accumulate on `main` and in [Next release](CHANGELOG.md#next-release).
- Stable releases are limited to at most one per week, scheduled for Monday.
- A skipped Monday does not move the regular stable release to another day or create an extra slot.
- Only a CVE remediation or a critical crash fix may bypass the Monday schedule. The GitHub Release notes must name
  the exception and the evidence reviewed.

The project does not have a JetBrains Marketplace EAP channel configured. No EAP availability or observation
window is implied by this policy. If an EAP channel is added, it will be announced publicly with opt-in instructions
and promotion rules.

## Candidate evidence

Before publishing, select an exact commit already merged to `main` and review every gate for that commit:

1. The [Build workflow](.github/workflows/build.yml) is green. It runs the Gradle build, unit and fixture tests,
   [documented examples](examples), the [pinned real-world corpus](test/corpus), and plugin assembly.
2. [Plugin Verifier](.github/workflows/build.yml) is green for the IDE matrix in
   [build.gradle.kts](build.gradle.kts).
3. The resolved-dependency inventory, plugin ZIP inventory, scanner contract tests and OSV query in the
   [Build workflow](.github/workflows/build.yml) are green. Review the retained artifacts with the scope and limits
   in [dependency health](DEPENDENCY_HEALTH.md).
4. [CodeQL](.github/workflows/codeql.yml) is green for the candidate commit.
5. [Next release](CHANGELOG.md#next-release) accurately describes the candidate. Published history remains visible
   in [GitHub Releases](https://github.com/JuanTorchia/gmm-batch-jetbrains/releases), including
   [v0.2.0](https://github.com/JuanTorchia/gmm-batch-jetbrains/releases/tag/v0.2.0), and the public installation
   state remains visible on the [JetBrains Marketplace](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-).

If a required result is missing, stale, cancelled or red, do not publish. Rerun the relevant workflow or select a
new candidate and review its evidence. A passing check is evidence for the commit it tested, not for later changes.

## Supported commands

Use JDK 21 and Python 3, as configured and documented for the project. From the repository root, run:

```bash
./gradlew build buildPlugin verifyPlugin --no-daemon
./gradlew --init-script scripts/security/inventory.init.gradle securityInventory --no-daemon
python3 scripts/security/inventory_package.py
python3 -m unittest discover -s scripts/security -p 'test_*.py'
python3 scripts/security/scan_osv.py
```

The Gradle `build` task includes `test`; `test` downloads the pinned corpus, checks its hashes, and runs the unit,
fixture, example and corpus suites. Plugin Verifier downloads several IDEs and can require substantial disk space.
To reuse extracted IDEs, use the supported `verifierLocalIdes` property documented in
[CONTRIBUTING](CONTRIBUTING.md#development-setup).

Local commands support investigation, but the linked GitHub Actions results are the evidence for the exact
candidate commit. Contributors should follow [CONTRIBUTING](CONTRIBUTING.md). Vulnerabilities must be reported
through the private process in [SECURITY](SECURITY.md).

## Publication boundary

After reviewing the evidence, update the plugin change notes and create the intended GitHub Release with its
version tag. The [JetBrains Marketplace Release workflow](.github/workflows/jetbrains-marketplace-release.yml)
checks out that tag, reruns the build, tests and Plugin Verifier, publishes it, and attaches the resulting ZIP to
the GitHub Release.

Pull requests must not change `pluginVersion` merely to prepare a candidate. A policy or documentation change does
not create a tag, GitHub Release or Marketplace publication.
