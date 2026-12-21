# Batch & CMD Script Support (GMM) for JetBrains IDEs

[![JetBrains Plugin](https://img.shields.io/jetbrains/plugin/v/37277?logo=jetbrains)](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-)
[![Downloads](https://img.shields.io/jetbrains/plugin/d/37277)](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-)
[![Rating](https://img.shields.io/jetbrains/plugin/r/rating/37277)](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-/reviews)
[![GitHub stars](https://img.shields.io/github/stars/JuanTorchia/gmm-batch-jetbrains?style=social)](https://github.com/JuanTorchia/gmm-batch-jetbrains)
[![Build](https://github.com/JuanTorchia/gmm-batch-jetbrains/actions/workflows/build.yml/badge.svg)](https://github.com/JuanTorchia/gmm-batch-jetbrains/actions/workflows/build.yml)
[![CodeQL](https://github.com/JuanTorchia/gmm-batch-jetbrains/actions/workflows/codeql.yml/badge.svg)](https://github.com/JuanTorchia/gmm-batch-jetbrains/actions/workflows/codeql.yml)
[![License](https://img.shields.io/github/license/JuanTorchia/gmm-batch-jetbrains)](LICENSE)

**Catch the `cmd.exe` traps before they bite:** delayed expansion, missing `call`, `goto` to a label that does not exist, `set /p` command injection and more, with quick fixes, in every JetBrains IDE.

Windows Batch (`.bat`) and CMD (`.cmd`) language support for IntelliJ IDEA, PyCharm, WebStorm, Rider, CLion, GoLand, PhpStorm and every other JetBrains IDE. Free and open source (MIT): every feature is included, with no paid tier.

The two most downloaded Batch plugins on the Marketplace (4.3 million downloads together) stopped receiving updates in 2015 and 2021. This plugin starts from what users asked them for, and from what changed in Windows since then: Windows Terminal, UTF-8 everywhere, the removal of WMIC and the *BatBadBut* command-injection class.

![Inspections in a batch script](screenshots/01-inspections.png)

## Install

- **From the IDE**: open **Settings › Plugins › Marketplace**, search for **Batch & CMD Script Support (GMM)** and click **Install**.
- **From the web**: [JetBrains Marketplace, plugin 37277](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-) (use **Install to IDE**).
- **From disk**: download the ZIP from [GitHub Releases](https://github.com/JuanTorchia/gmm-batch-jetbrains/releases) and use **Settings › Plugins › ⚙ › Install Plugin from Disk**.

Open source on GitHub. If it helps you, a [star](https://github.com/JuanTorchia/gmm-batch-jetbrains) helps others find it. Questions and bugs: [issues](https://github.com/JuanTorchia/gmm-batch-jetbrains/issues) or **Help › Batch & CMD Script Support: Star on GitHub / Report Issue** in the IDE.

More about the product: [GMM Hub product page](https://gmmhub.net/products/batch-cmd-jetbrains?utm_source=github&utm_medium=readme&utm_campaign=batch-jetbrains).

## Release quality and cadence

Completed changes accumulate on `main` and under [Next release](CHANGELOG.md#next-release). Stable releases are
limited to at most one per week, scheduled for Monday. Only a CVE remediation or a critical crash fix may bypass
that schedule. This project does not currently have a JetBrains Marketplace EAP channel configured.

Every release candidate must have green [Build](https://github.com/JuanTorchia/gmm-batch-jetbrains/actions/workflows/build.yml)
and [CodeQL](https://github.com/JuanTorchia/gmm-batch-jetbrains/actions/workflows/codeql.yml) checks for its exact commit.
The Build check covers the Gradle build, unit and fixture tests, examples, the pinned real-world corpus, plugin
assembly, Plugin Verifier, and the resolved-dependency security gate. See the [release policy](RELEASE_POLICY.md)
for the full gates and supported commands, and [dependency health](DEPENDENCY_HEALTH.md) for the security scan's
scope and limits.

The current public release is [v0.2.0](https://github.com/JuanTorchia/gmm-batch-jetbrains/releases/tag/v0.2.0),
which is available on the [JetBrains Marketplace](https://plugins.jetbrains.com/plugin/37277-batch--cmd-script-support-gmm-).
Contributions follow [CONTRIBUTING.md](CONTRIBUTING.md); suspected vulnerabilities use the private process in
[SECURITY.md](SECURITY.md).

## Compatibility

| | |
|---|---|
| IDEs | Every JetBrains IDE: IntelliJ IDEA, PyCharm, WebStorm, Rider, CLion, GoLand, PhpStorm, RubyMine, DataGrip and the others built on the IntelliJ Platform |
| IDE versions | Build **261 (2026.1) or newer**; each release is checked with the JetBrains Plugin Verifier against IntelliJ IDEA 2026.1, 2026.2 and 2026.3 and PyCharm 2026.3 |
| Operating systems | Editing, navigation and inspections on Windows, macOS and Linux; running scripts needs Windows |
| File types | `.bat` and `.cmd` |

## Features

### A parser that reads scripts the way cmd.exe does

Keywords are only keywords where a command starts, `)` only closes a block that is open, variables are recognised inside quotes and `set /a`, and a lone `:` while you type never breaks the rest of the file. Every script in a corpus of 255 real-world files from 34 open-source projects (Apache Tomcat, Kafka, Hadoop, Spark, Solr, NiFi, Gradle, Maven, Node.js, .NET, Flutter, CPython, conda, vcpkg, Windows Terminal and more) parses without a single error, and CI keeps it that way.

Highlighting covers keywords, internal and external commands, labels, `%VAR%`, `!VAR!`, `%~dp0`, `%%i`, `%VAR:~0,4%`, escapes, redirections and options, with its own page under **Settings › Editor › Color Scheme › Batch/CMD**.

### Navigation and refactoring

- **Labels**: go to definition (`Ctrl+B`), find usages (`Alt+F7`) and rename (`Shift+F6`); `:eof` is understood.
- **Variables**: definitions from `set`, `set /a` and `set /p`; usages in `%VAR%`, `!VAR!`, `%VAR:~1%`, `if defined VAR` and `set /a` expressions. Names are case-insensitive, and rename changes every `set` of the variable together.
- `call tools\build.cmd` and `"%~dp0setup.bat"` open the referenced script.
- Structure view and folding of labels and blocks; `Ctrl+/` comments with `rem`.

![Quick documentation](screenshots/02-documentation.png)

### Quick documentation and completion

`Ctrl+Q` on a command, keyword, option, `%~` modifier or dynamic variable explains it: `for /f` options, `if errorlevel`, `set /a` operators, `set /p`, `setlocal EnableDelayedExpansion`, `robocopy` exit codes and more, with a link to Microsoft Learn. Completion offers commands at the start of a command, labels after `goto`/`call`, and variables after `%` or `!`.

### Inspections that catch the classic cmd.exe traps

| Inspection | Example | Quick fix |
|---|---|---|
| Label does not exist | `goto :deploy` with no `:deploy` | Create the label |
| Unused / duplicate label | two `:retry` labels | Remove the label |
| `!VAR!` without delayed expansion | `echo !COUNT!` | Add `setlocal EnableDelayedExpansion` |
| `%VAR%` read in the block that sets it | `( set V=1 & echo %V% )` | Use `!V!` |
| `%ERRORLEVEL%` read after a command in the same block | `build.exe \|\| exit /b %ERRORLEVEL%` | Use `!ERRORLEVEL!` |
| Single `%` loop variable | `for %i in (*) do …` | Use `%%i` |
| Spaces around `=` | `set NAME = value` | Remove the spaces |
| `::` that breaks a block | `::` as the last line before `)` | Replace with `rem` |
| Batch file started without `call` | `npm ci` then more lines | Add `call` |
| Unquoted comparison | `if %MODE%==release` | Quote both sides |
| User input expanded unsafely | `set /p NAME=` then `echo %NAME%` | Use `!NAME!` |
| Deprecated tools | `wmic`, `cacls`, VBScript via `cscript` | Replace `cacls` with `icacls` |
| Variable that looks like a typo | `%OUPUT_DIR%` when `OUTPUT_DIR` is set | Change the name |
| LF line endings | labels in an LF file | Convert to CRLF |
| Encoding pitfalls | UTF-8 text without `chcp 65001`, BOM | Add `chcp 65001 >nul`, remove the BOM |

The checks avoid false positives on the patterns real scripts use: `set "PATH=%PATH%;…"` in `if`/`else` branches, `endlocal & set "VAR=%VAR%"`, `set /p VAR=<file`, helper scripts that inherit delayed expansion from their caller, `goto %target%` dispatch, and `::` comments in the middle of a block. Every finding on the real-world corpus is reviewed and pinned in [`test/corpus/expected-findings.txt`](test/corpus/expected-findings.txt); among them are genuine bugs in Apache NiFi, Apache Solr, sbt, conda and the Maven Wrapper (for example `%ERRORLEVEL%` read inside the block that just ran the command).

![Labels in the Structure view](screenshots/03-structure.png)

### Running scripts

- Run button in the gutter and in the editor context menu, and a **Batch Script** run configuration with arguments, working directory and environment variables.
- Output is decoded in the console code page (or UTF-8 after `chcp 65001`), so non-English text is readable: the garbled output of older plugins came from decoding with the JVM default charset.
- **Emulate terminal in output console** (on by default) answers `set /p` and `pause`, shows colours and sends `Ctrl+C`. Stop ends the whole process tree.
- On macOS and Linux the run configuration explains that it needs Windows instead of failing.

### Extras

- **Show the line as cmd.exe expands it** (`Alt+Enter`): the current line with `%~dp0`, `%0` and variables set earlier in the script substituted, and escapes removed.
- **Blinter** findings in the editor when [Blinter](https://github.com/BatchLang/Blinter) is installed and on PATH (or configured under **Settings › Languages & Frameworks › Batch/CMD**). Blinter is AGPL-3.0 and is not bundled.
- Live templates: `header`, `forf`, `forfile`, `forin`, `forr`, `forl`, `iferr`, `ifexist`, `sub`, `args`, `elevate`, `choice`, `input`, `utf8`.
- **File › New › Batch Script** creates a `.cmd` or `.bat` file with CRLF line endings.

## Examples

[`examples/`](examples) holds the scripts used in this README. CI checks that each one produces exactly the findings listed in [`examples/expected.txt`](examples/expected.txt):

- [`build.cmd`](examples/build.cmd) — a clean script with subroutines, `for /f` and delayed expansion: no findings.
- [`delayed-expansion.cmd`](examples/delayed-expansion.cmd) — `%COUNT%` inside the loop that changes it, `!COUNT!` without delayed expansion.
- [`labels.cmd`](examples/labels.cmd) — missing, duplicate and unused labels.
- [`missing-call.cmd`](examples/missing-call.cmd) — `npm ci` without `call`.
- [`input-injection.cmd`](examples/input-injection.cmd) — `set /p` input expanded with `%NAME%`.
- [`classic-mistakes.cmd`](examples/classic-mistakes.cmd) — `set X = y`, `%i`, unquoted `if`, `::` before `)`, `wmic`.

## FAQ

### Another Batch plugin is installed. Which one is used?

Each plugin registers `.bat` and `.cmd`. The IDE asks once which file type to keep; choose **Batch/CMD** or change it later in **Settings › Editor › File Types**. Uninstall the others to avoid the question.

### Why is `!VAR!` in a helper script not reported?

A script without `setlocal` shares its caller's environment, including delayed expansion, so the plugin cannot know whether `!VAR!` expands. Add `setlocal` to a script that should control it.

### Why native code instead of a language server?

A native lexer and parser run in every JetBrains IDE without Node.js or another runtime, and give the platform features a language server cannot provide consistently: rename with preview, find usages, structure view, folding and inspections with quick fixes. The research behind the feature set is in [`docs/RESEARCH.md`](docs/RESEARCH.md).

## Contributing

Contributions are welcome, from a false-positive report to a new inspection.

- Start with an issue labelled [`good first issue`](https://github.com/JuanTorchia/gmm-batch-jetbrains/labels/good%20first%20issue) or [`help wanted`](https://github.com/JuanTorchia/gmm-batch-jetbrains/labels/help%20wanted).
- [CONTRIBUTING.md](CONTRIBUTING.md) explains the setup (JDK 21, `./gradlew runIde`, tests, the real-world corpus, the Plugin Verifier), the project layout and how to add an inspection or a quick documentation entry step by step.
- Questions and ideas go to [Discussions](https://github.com/JuanTorchia/gmm-batch-jetbrains/discussions); see [SUPPORT.md](SUPPORT.md) for where to report what.
- Report vulnerabilities privately as described in [SECURITY.md](SECURITY.md).
- Everyone taking part follows the [Code of Conduct](CODE_OF_CONDUCT.md).

```sh
./gradlew test buildPlugin verifyPlugin --no-daemon
```

## License

[MIT](LICENSE). Part of [GMM Hub](https://gmmhub.net).
