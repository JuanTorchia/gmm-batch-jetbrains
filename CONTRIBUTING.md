# Contributing

Thanks for helping make Batch and CMD scripts less painful in JetBrains IDEs. Bug reports, false-positive reports with a sample,
quick documentation entries, new inspections and fixes are all welcome.

- Look for [`good first issue`](https://github.com/JuanTorchia/gmm-batch-jetbrains/labels/good%20first%20issue) and
  [`help wanted`](https://github.com/JuanTorchia/gmm-batch-jetbrains/labels/help%20wanted) issues. Comment on one before you start so two people do not work on the same thing.
- For anything larger than a small fix, open an issue or a [discussion](https://github.com/JuanTorchia/gmm-batch-jetbrains/discussions) first to agree on the behaviour.
- Everything in this repository is written in English: code, comments, messages, documentation, issues and pull requests.
- By contributing you agree that your contribution is licensed under the [MIT License](LICENSE) and you follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Development setup

You need:

- **JDK 21** (the build uses a Java 21 toolchain).
- **Python 3** on `PATH` as `python3`: the tests download the real-world corpus with `scripts/fetch-corpus.py`.
- Git, and optionally IntelliJ IDEA (Community is enough) to work on the code. Open the folder as a Gradle project.

No secrets or accounts are needed to build, test or verify the plugin. Publishing happens only in the release workflow.

| Task | What it does |
|---|---|
| `./gradlew runIde` | Starts a sandbox IntelliJ IDEA with the plugin installed and the [`examples/`](examples) folder open. |
| `./gradlew test` | Unit and fixture tests, the [`examples/`](examples) check and the real-world corpus test (downloads the corpus on first run). |
| `./gradlew test --tests '*BatchInspectionsTest*'` | Runs one test class; add a method name for a single test: `--tests '*BatchInspectionsTest.testCleanScriptHasNoProblems'`. |
| `./gradlew buildPlugin` | Builds the installable ZIP in `build/distributions/`. Install it with **Settings › Plugins › ⚙ › Install Plugin from Disk**. |
| `./gradlew verifyPlugin` | Runs the JetBrains Plugin Verifier against the IDEs listed in `build.gradle.kts` (downloads several GB). |
| `./gradlew fetchCorpus` | Only downloads and checks the corpus into `.cache/batch-corpus`. |

CI runs the equivalent of:

```sh
./gradlew build buildPlugin verifyPlugin --no-daemon
```

The Plugin Verifier downloads every IDE it checks. To reuse IDEs you already have extracted, pass them explicitly:

```sh
./gradlew verifyPlugin -PverifierLocalIdes=/path/to/idea-2026.1,/path/to/pycharm-2026.3
```

You can skip `verifyPlugin` locally; CI runs it on every pull request.

## Project layout

```text
src/main/kotlin/net/gmmhub/batch/
  lang/         BatchLanguage.kt   language, file type, token and element types
                BatchLexer.kt      lexer that follows cmd.exe rules (restartable, error tolerant)
                BatchParser.kt     parser that builds the PSI tree (blocks, if/else, for, set, labels, redirections)
                BatchCommands.kt   reference data: quick documentation entries, dynamic variables, batch wrappers
  psi/          BatchPsi.kt        PSI classes: labels, variables, command names, references and rename
  editor/       BatchEditor.kt     parser definition, highlighting, colour page, commenter, folding, find usages, rename
                BatchInsight.kt    quick documentation, completion and Structure view
  inspections/  BatchInspections.kt  PSI-based inspections and the BatchInspection base class
                BatchFileInspections.kt  whole-file checks (line endings, encoding)
                BatchFixes.kt      shared quick fixes
  run/          BatchRun.kt        run configuration, console encoding, gutter Run button
  tools/        BatchTools.kt      settings page, Blinter integration, expanded-line intention, live template context, New › Batch Script
src/main/resources/
  META-INF/plugin.xml              extension registrations (every inspection is declared here)
  inspectionDescriptions/          one HTML description per inspection, named after its shortName
  intentionDescriptions/, liveTemplates/, fileTemplates/, icons/
src/test/kotlin/net/gmmhub/batch/
  BatchLanguageTest.kt             lexer, parser, navigation, rename, completion, quick documentation
  BatchInspectionsTest.kt          every inspection and quick fix
  BatchExamplesTest.kt             findings of examples/ must equal examples/expected.txt
  BatchCorpusTest.kt               real-world corpus: zero parse errors, lexer restarts, reviewed findings
examples/                          scripts shown in the README, with their expected findings
test/corpus/                       sources.json (pinned corpus) and expected-findings.txt (reviewed findings)
docs/RESEARCH.md                   background research and the feature set
scripts/                           corpus download and the dependency security gate used in CI
```

## Tests you must keep green

**Unit and fixture tests.** Every behaviour change needs a test. Inspection tests use the helpers in `BatchInspectionsTest`:
`assertProblem(script, fragment)`, `assertClean(script)` and `applyFix(script, fixName)`.

**Examples.** The scripts in [`examples/`](examples) appear in the README. Their findings must match [`examples/expected.txt`](examples/expected.txt).
When a change is intended, regenerate the file and check the diff:

```sh
BATCH_UPDATE_EXAMPLES=1 ./gradlew test --tests '*BatchExamplesTest*'
```

**Real-world corpus.** [`test/corpus/sources.json`](test/corpus/sources.json) pins 255 scripts from 34 open-source projects by commit and SHA-256.
The corpus test asserts that every script parses without errors, that the lexer gives the same tokens when it restarts mid-file,
and that the inspection findings match [`test/corpus/expected-findings.txt`](test/corpus/expected-findings.txt). That list is reviewed by hand:
every line is either a real problem in that script or a documented decision. When your change adds or removes findings, regenerate the list,
then review **each** added or removed line in the diff:

```sh
BATCH_UPDATE_CORPUS_FINDINGS=1 ./gradlew test --tests '*BatchCorpusTest*'
```

Explain in the pull request why the new findings are correct. A new finding on correct code is a false positive: fix the inspection instead of accepting it.

Corpus files are added only from permissively licensed repositories (MIT, Apache-2.0, BSD and similar), pinned by commit, with their license recorded in `sources.json`.

**Plugin Verifier.** `verifyPlugin` must report no compatibility problems and no use of internal or removed APIs.

## Adding an inspection, step by step

Example: an inspection that reports `if errorlevel 0`, which is always true.

1. **Write the failing tests** in `src/test/kotlin/net/gmmhub/batch/BatchInspectionsTest.kt`: at least one `assertProblem`,
   one `assertClean` for the correct form, `assertClean` for the patterns real scripts use that look similar, and `applyFix` for the quick fix if there is one.
2. **Implement the inspection** in `src/main/kotlin/net/gmmhub/batch/inspections/BatchInspections.kt` (or `BatchFileInspections.kt` for whole-file checks).
   Extend `BatchInspection` and override `check(element, file, holder)`; it is called for every PSI element, so return early when the element is not the one you inspect.
   Write the message so it says what `cmd.exe` will actually do, as the existing messages do.

   ```kotlin
   class BatchErrorlevelZeroInspection : BatchInspection() {
       override fun check(element: PsiElement, file: BatchFile, holder: ProblemsHolder) {
           if (element.node.elementType != E.CONDITION) return
           // ...
           holder.registerProblem(element, "'if errorlevel 0' is always true: it means 'exit code 0 or higher'", MyFix())
       }
   }
   ```

3. **Add a quick fix** when the right change is unambiguous. Reuse the fixes in `BatchFixes.kt` (`ReplaceTextFix`, `InsertSetupLineFix`, ...) or add a `LocalQuickFix`.
4. **Register it** in `src/main/resources/META-INF/plugin.xml` with a `localInspection` entry: `language="GmmBatch"`, a unique `shortName` starting with `Batch`,
   `groupName="Batch/CMD"`, a `displayName`, a `level` (`ERROR` only for scripts that cannot work, `WEAK WARNING` for style or likely mistakes) and `enabledByDefault`.
5. **Describe it** in `src/main/resources/inspectionDescriptions/<shortName>.html`: one or two sentences on why it matters and a short example. The file name must match the `shortName`.
6. **Add it to `BatchInspectionsTest.ALL`** so the examples and corpus tests run it.
7. **Run the corpus test**, regenerate `expected-findings.txt` and review every new line as described above.
8. **Document it**: add a row to the inspections table in the [README](README.md) and a line under
   [Next release](CHANGELOG.md#next-release) in the changelog.

## Adding a quick documentation entry, step by step

Quick documentation (`Ctrl+Q`) comes from the `Doc` entries in `src/main/kotlin/net/gmmhub/batch/lang/BatchCommands.kt`.

1. Pick the list:
   - `INTERNAL` for commands built into `cmd.exe` (`set`, `pushd`, `mklink`...). Names in this list are also **highlighted as built-in commands**.
   - `EXTERNAL` for programs that ship with Windows (`robocopy`, `setx`, `icacls`...).
2. Add an entry:

   ```kotlin
   Doc("setx", "setx VAR value [/m]",
       "Stores a variable permanently for future sessions; the current session does not see it.",
       listOf(
           "PATH" to "<code>setx PATH \"%PATH%;C:\\tools\"</code> truncates values longer than 1024 characters and copies the system PATH into the user PATH.",
           "/m" to "Writes the machine-wide variable; needs an elevated prompt.",
       )),
   ```

   - `syntax` is shown in a monospace block; separate forms with `<br/>`.
   - `summary` is one or two sentences; `details` are optional titled sections for the traps people actually hit.
   - The text is HTML: escape `&`, `<` and `>` as `&amp;`, `&lt;` and `&gt;`, and use `<code>` for commands. In Kotlin strings escape `"` and `\`.
   - Write the text yourself. Do not copy Microsoft's documentation; each entry already links to it.
   - `page` is the Microsoft Learn slug under `windows-server/administration/windows-commands/`. It defaults to the command name; set it when the page has a different name, and check that the link opens.
3. Add a test in `BatchLanguageTest.kt` next to `testQuickDocumentationForFor` that puts the caret on the command and checks a fragment of the generated documentation.
4. Run `./gradlew test`. Adding a name to `INTERNAL` changes highlighting, so the corpus test catches any surprise there.

## Commits and pull requests

- Branch from `main`. One topic per pull request; keep unrelated refactoring out.
- Commit messages are in English, in the imperative mood, with a short subject (about 72 characters at most): `Add quick documentation for setx`, `Fix false positive on set /p from a file`.
  Add a body when the reason is not obvious.
- Fill in the pull request template. Link the issue (`Fixes #12`). List new or removed corpus findings and why they are right.
- CI must be green: build, tests (examples and corpus), Plugin Verifier, dependency security scan and CodeQL. Pull requests from forks run the same checks;
  they need no secrets, and a maintainer approves the first run of a new contributor.
- Update the README, the inspection description and [Next release](CHANGELOG.md#next-release) when user-facing behaviour changes.
- Do not include secrets, internal hostnames or private paths in samples, tests or issues.

## Releases

Releases are cut by the maintainer under the [release policy](RELEASE_POLICY.md):

1. Move the [Next release](CHANGELOG.md#next-release) entries under the new version and update `<change-notes>` in `plugin.xml`.
2. Merge to `main` with green CI.
3. Review the build, tests, corpus, Plugin Verifier and security evidence for the exact candidate commit.
4. Publish a GitHub Release with a tag `vX.Y.Z`. The
   [JetBrains Marketplace Release](.github/workflows/jetbrains-marketplace-release.yml) workflow builds that tag with
   `-PpluginVersion=X.Y.Z`, reruns the tests and Plugin Verifier, publishes it to the Marketplace and attaches the
   resulting ZIP to the release.
5. JetBrains reviews each new version before it appears on the [Marketplace](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-).

Versions follow [Semantic Versioning](https://semver.org/): new inspections and features bump the minor version, fixes the patch version.
